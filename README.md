# Fieldwork — Research Intelligence Workstation (Android)

Native Android (Kotlin + Jetpack Compose + Material 3) rewrite and expansion of **Fieldwork** (`LetsMakeaTulpa/Workhorse`).

## Core Capabilities

- **24 Keyless + 8 Keyed Search & OSINT Engines**: Direct concurrent on-device sweeps across DuckDuckGo, Brave, Wikipedia, arXiv, OpenAlex, Crossref, Europe PMC, **PubMed**, **Semantic Scholar**, **DOAJ**, GitHub, Hacker News, Stack Exchange, **Reddit**, **Mastodon**, **Lobsters**, Lemmy, Wikidata, Open Library, Internet Archive, Wayback Machine, GDELT, Ahmia, crt.sh, plus keyed Google CSE, Exa, Tavily, Firecrawl, SearXNG, Shodan, urlscan.io, and grep.app with key rotation.
- **Hybrid AI Routing (Firebase AI Logic + BYOK)**: Zero-config `gemini-4-hydrogen` (`ThinkingLevel.LOW`) with automatic failover to `gemini-3.5-flash-lite` (`ThinkingLevel.MINIMAL`) via Firebase AI Logic and App Check, alongside BYOK OpenAI-compatible SSE streaming (`FEATHERLESS_API_KEY`, `DEEPSEEK_API_KEY`, `MISTRAL_API_KEY`, `OPENROUTER_API_KEY`, `CUSTOM_LLM_URL` / `CUSTOM_LLM_API_KEY`) for uncensored/open-weights endpoints.
- **Prompt-Injection Firewall**: Sanitizes invisible Unicode, hidden HTML tags, and injection directives across extracted web pages, classifying sources (`CLEAN` / `SUSPECT` / `QUARANTINED`) and isolating context inside `<untrusted_source>` delimiters.
- **Multi-Pass Iterative Deep Research Loop**: 2–3 pass refinement sweeps closing uncovered lanes and corroborating primary claims.
- **Claim Ledger, Grounding & Fallacy Audit**: Verifies `[n]` citations against fetched source text and flags numeric divergence, overstated `established` verdicts, single-source sweeps, stale-on-recency extrapolations, and correlation-to-causation leaps.
- **Expanded OSINT Dork Playbooks**: 7 built-in operator playbook lanes, custom saved dork templates, and live `[search_web]` / `[search_dorks]` tool execution.
- **Firebase Cloud Sync & Zero-Trust Rules**: Google Sign-In via Jetpack Credential Manager (`GetSignInWithGoogleOption`) and user-isolated Firestore persistence (`threads`, `messages`, `sources`, `findings`, `activity_logs`, `search_runs`, `engine_keys`).
