import os, json, sqlite3, secrets, re, time
from pathlib import Path
from urllib.parse import quote_plus
from flask import Flask, request, jsonify, Response, send_from_directory
import requests

ROOT = Path(__file__).resolve().parent
DATA = Path(os.getenv("FIELDWORK_DATA_DIR", ROOT / "data"))
DATA.mkdir(parents=True, exist_ok=True)
CONFIG = DATA / "config.json"
DB = DATA / "fieldwork.sqlite3"
app = Flask(__name__, static_folder="static")
app.config["MAX_CONTENT_LENGTH"] = 24 * 1024 * 1024
DEFAULT_BASE = "https://api.featherless.ai/v1"
DEFAULT_MODEL = "darkc0de/XORTRON-RICO-v3"

def cfg():
    try: return json.loads(CONFIG.read_text())
    except Exception: return {}
def save_cfg(value):
    current = cfg(); current.update(value)
    CONFIG.write_text(json.dumps(current, indent=2))
    try: CONFIG.chmod(0o600)
    except OSError: pass
    return current
def db():
    c = sqlite3.connect(DB); c.row_factory = sqlite3.Row
    c.execute("""CREATE TABLE IF NOT EXISTS chats(id TEXT PRIMARY KEY,title TEXT,model TEXT,created REAL,updated REAL,archived INTEGER DEFAULT 0, messages TEXT)""")
    c.commit(); return c
def api_headers():
    key = cfg().get("featherless_api_key") or os.getenv("FEATHERLESS_API_KEY")
    if not key: raise RuntimeError("Add your Featherless API key in Settings.")
    return {"Authorization": "Bearer " + key, "Content-Type": "application/json"}
def upstream(path, **kw):
    base = (cfg().get("base_url") or os.getenv("FEATHERLESS_BASE_URL") or DEFAULT_BASE).rstrip("/")
    return requests.request(url=base+path, headers=api_headers(), timeout=kw.pop("timeout", 90), **kw)

@app.get("/")
def home(): return send_from_directory("static", "index.html")
@app.get("/api/config")
def get_config():
    c=cfg()
    return jsonify({"base_url":c.get("base_url",DEFAULT_BASE),"model":c.get("model",DEFAULT_MODEL),"has_key":bool(c.get("featherless_api_key") or os.getenv("FEATHERLESS_API_KEY"))})
@app.post("/api/config")
def put_config():
    d=request.get_json(force=True)
    allowed={k:d[k] for k in ("base_url","model","featherless_api_key") if k in d}
    if "base_url" in allowed and not re.match(r"^https://[A-Za-z0-9.-]+(?::\d+)?/v1/?$",allowed["base_url"]):
        return jsonify(error="Use an HTTPS OpenAI-compatible /v1 endpoint."),400
    if "featherless_api_key" in allowed and not allowed["featherless_api_key"].strip(): allowed.pop("featherless_api_key")
    save_cfg(allowed)
    return jsonify(ok=True,has_key=bool(cfg().get("featherless_api_key") or os.getenv("FEATHERLESS_API_KEY")))
@app.get("/api/models")
def models():
    try:
        r=upstream("/models",method="GET",timeout=30); r.raise_for_status()
        return jsonify(r.json())
    except Exception as e: return jsonify(error=str(e)),502

def search_one(engine,q):
    if engine=="searxng":
        url=cfg().get("searxng_url") or os.getenv("SEARXNG_URL")
        if not url: return {"engine":engine,"status":"not_configured","results":[]}
        r=requests.get(url.rstrip("/")+"/search",params={"q":q,"format":"json"},timeout=25); r.raise_for_status()
        data=r.json().get("results",[])[:8]
        return {"engine":engine,"status":"ok","results":[{"title":x.get("title"),"url":x.get("url"),"snippet":x.get("content","")} for x in data]}
    if engine=="exa":
        key=cfg().get("exa_api_key") or os.getenv("EXA_API_KEY")
        if not key:return {"engine":engine,"status":"not_configured","results":[]}
        r=requests.post("https://api.exa.ai/search",headers={"x-api-key":key,"Content-Type":"application/json"},json={"query":q,"numResults":8,"type":"auto","contents":{"text":{"maxCharacters":1200}}},timeout=30);r.raise_for_status()
        return {"engine":engine,"status":"ok","results":[{"title":x.get("title"),"url":x.get("url"),"snippet":x.get("text","")[:1200]} for x in r.json().get("results",[])]}
    if engine=="brave":
        key=cfg().get("brave_api_key") or os.getenv("BRAVE_API_KEY")
        if not key:return {"engine":engine,"status":"not_configured","results":[]}
        r=requests.get("https://api.search.brave.com/res/v1/web/search",headers={"X-Subscription-Token":key},params={"q":q,"count":8},timeout=30);r.raise_for_status()
        return {"engine":engine,"status":"ok","results":[{"title":x.get("title"),"url":x.get("url"),"snippet":x.get("description","")} for x in r.json().get("web",{}).get("results",[])]}
    if engine=="tavily":
        key=cfg().get("tavily_api_key") or os.getenv("TAVILY_API_KEY")
        if not key:return {"engine":engine,"status":"not_configured","results":[]}
        r=requests.post("https://api.tavily.com/search",json={"api_key":key,"query":q,"max_results":8,"include_answer":False},timeout=30);r.raise_for_status()
        return {"engine":engine,"status":"ok","results":[{"title":x.get("title"),"url":x.get("url"),"snippet":x.get("content","")[:1200]} for x in r.json().get("results",[])]}
    return {"engine":engine,"status":"unsupported","results":[]}

@app.post("/api/search")
def search():
    d=request.get_json(force=True); q=(d.get("query") or "").strip()
    if not q:return jsonify(error="A search query is required."),400
    engines=d.get("engines") or ["exa","searxng"]
    from concurrent.futures import ThreadPoolExecutor
    with ThreadPoolExecutor(max_workers=min(5,len(engines))) as pool:
        rows=list(pool.map(lambda e: safe_search(e,q),engines))
    seen=set(); merged=[]
    for row in rows:
        for x in row["results"]:
            u=x.get("url")
            if u and u not in seen: seen.add(u); merged.append({**x,"engine":row["engine"]})
    return jsonify(query=q,engine_status=[{"engine":x["engine"],"status":x["status"],"results":len(x["results"])} for x in rows],results=merged[:30])
def safe_search(e,q):
    try:return search_one(e,q)
    except Exception as ex:return {"engine":e,"status":"error","detail":str(ex)[:240],"results":[]}

@app.post("/api/chat")
def chat():
    d=request.get_json(force=True); msgs=d.get("messages") or []
    model=d.get("model") or cfg().get("model") or DEFAULT_MODEL
    if not msgs:return jsonify(error="Messages are required."),400
    try:r=upstream("/chat/completions",method="POST",json={"model":model,"messages":msgs,"temperature":d.get("temperature",0.7),"stream":True},stream=True,timeout=180)
    except Exception as e:return jsonify(error=str(e)),502
    if r.status_code>=400:return jsonify(error=r.text[:1200]),r.status_code
    def generate():
        try:
            for line in r.iter_lines(decode_unicode=True):
                if line: yield line+"\n\n"
        finally:r.close()
    return Response(generate(),mimetype="text/event-stream",headers={"Cache-Control":"no-cache","X-Accel-Buffering":"no"})

@app.get("/api/chats")
def chats():
    c=db(); rows=c.execute("SELECT id,title,model,created,updated,archived FROM chats ORDER BY updated DESC").fetchall();c.close()
    return jsonify([dict(x) for x in rows])
@app.post("/api/chats")
def create_chat():
    d=request.get_json(force=True); ident=secrets.token_urlsafe(12); now=time.time()
    c=db();c.execute("INSERT INTO chats VALUES(?,?,?,?,?,?,?)",(ident,d.get("title") or "New investigation",d.get("model") or DEFAULT_MODEL,now,now,0,"[]"));c.commit();c.close()
    return jsonify(id=ident)
@app.get("/api/chats/<ident>")
def get_chat(ident):
    c=db();x=c.execute("SELECT * FROM chats WHERE id=?",(ident,)).fetchone();c.close()
    if not x:return jsonify(error="Not found"),404
    out=dict(x);out["messages"]=json.loads(out["messages"]);return jsonify(out)
@app.put("/api/chats/<ident>")
def update_chat(ident):
    d=request.get_json(force=True);c=db()
    c.execute("UPDATE chats SET title=COALESCE(?,title),model=COALESCE(?,model),messages=COALESCE(?,messages),archived=COALESCE(?,archived),updated=? WHERE id=?",
      (d.get("title"),d.get("model"),json.dumps(d["messages"]) if "messages" in d else None,d.get("archived"),time.time(),ident))
    c.commit();ok=c.total_changes;c.close();return jsonify(ok=bool(ok))
@app.delete("/api/chats/<ident>")
def delete_chat(ident):
    c=db();c.execute("DELETE FROM chats WHERE id=?",(ident,));c.commit();c.close();return jsonify(ok=True)
@app.get("/api/share/<ident>")
def share(ident):
    x=get_chat(ident)
    if isinstance(x,tuple):return x
    data=x.get_json();return jsonify(title=data["title"],model=data["model"],messages=data["messages"])

if __name__=="__main__":
    app.run(host=os.getenv("HOST","127.0.0.1"),port=int(os.getenv("PORT","5050")),debug=False)
