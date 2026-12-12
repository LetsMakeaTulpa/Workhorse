# Fieldwork XORTRON — Personal Edition

A local-first Featherless research chat shell for Workhorse. The default model is `darkc0de/XORTRON-RICO-v3` and the default OpenAI-compatible endpoint is `https://api.featherless.ai/v1`.

## Run locally

```bash
python -m venv .venv
# Windows: .venv\\Scripts\\activate
# macOS/Linux: source .venv/bin/activate
pip install -r requirements.txt
python app.py
```

Open http://127.0.0.1:5050 and enter the Featherless key in Settings. The key is stored in `data/config.json` with owner-only permissions where supported. It is not included in this repository. You can also set `FEATHERLESS_API_KEY` in the process environment.

## Search providers

- Exa: optional `EXA_API_KEY`
- Brave: optional `BRAVE_API_KEY`
- Tavily: optional `TAVILY_API_KEY`
- SearXNG: optional `SEARXNG_URL` (instance must expose JSON search)

The app continues if a provider is not configured and reports each provider's status. Set provider keys as environment variables; don't commit them.

## Included

- Featherless OpenAI-compatible chat streaming and model catalogue.
- Replaceable endpoint, model, and API key.
- SQLite conversation archive; create, load, edit, retry, delete, export.
- Parallel search providers with URL de-duplication and source context in the same conversation.
- Search operator/query forge, engine toggles, reusable research prompts.
- Source ledger and research workspace visualization.
- Local media preview and basic image filters.
- JSON export and same-instance share endpoint.

## Important boundaries

This is a local personal edition, not a public multi-user service. Keep it bound to localhost. Before exposing it on a network, add authentication, CSRF protection, TLS, rate limits, and per-user authorization. Share links are reachable only by clients that can reach this local server.

The Loom graphic in this starter is a workspace motif, not a provenance graph. It must be driven by real source/task events before it is presented as an evidence graph. Onion/Tor research is not silently enabled; a SearXNG instance configured with a permitted onion engine and isolated Tor routing can be added as a separate, explicit connector. No access-control bypass, stealth scraping, or CAPTCHA circumvention is implemented.

## Security

Rotate any API key pasted into chat or committed to source control. The app never embeds a key in its static frontend. Local settings are stored under `data/`; that directory is gitignored.
