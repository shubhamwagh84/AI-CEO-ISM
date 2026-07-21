# AI CEO ISM — Complete System Reference (Ground Truth)

Date: 2026-07-08

This document is a single end-to-end reference of the project **as the code actually runs today** — every page, every user flow, every API, every agent, every backend subsystem, and every place the real implementation diverges from the older design docs (`1-Idea.txt`, `2-Project-Reference.md`, etc.). Those docs describe the *intended* architecture; this document describes *what is wired up and executing*.

---

## 1. What the product is

AI CEO ISM is a full-stack AI multi-agent **intraday** stock opportunity scanner for the Indian (NSE) market. A user logs in, runs a scan (manually, via natural-language "Ask CEO" command, or via automated triggers), and gets a ranked list of BUY/SELL/WATCH/AVOID intraday setups with entry/target/stop levels, a confidence score, and a full per-agent explanation. It is analysis-only — there is no order placement anywhere in the code.

**Stack**
- Frontend: React + TypeScript + Vite (`frontend/src`), served locally at `http://127.0.0.1:5173`.
- Backend: Spring Boot / Java 17 (`backend/src/main/java/com/aiceo/ism`), at `http://127.0.0.1:8090`.
- Database: H2 file DB (`backend/data/ai-ceo-ism.mv.db`), plain JDBC (no ORM/JPA) via repository classes.
- Market data: Zerodha Kite Connect (live only — no mock fallback in the live code path today).
- AI: Provider-abstracted (`AiProvider`), currently **Claude is the active provider** (`app.ai.provider=claude` is the last-wins property, `application.properties:40`), used only as an optional layer on top of deterministic rule-based scoring.

---

## 2. Frontend — routes, pages, and flows

Routes (`frontend/src/App.tsx`): `/login` is public; everything else sits behind `ProtectedRoute` + the `AppShell` layout (sidebar nav + `<Outlet/>`).

```
/login
/dashboard
/opportunities
/positions
/market
/market-movers
/institutional-deals
/history
/agents
/stocks/:symbol
/settings
```

### 2.1 Auth (`auth/AuthContext.tsx`, `auth/ProtectedRoute.tsx`)

- Token stored in `localStorage` under `ai-ceo-ism-token`; user profile under `ai-ceo-ism-user`.
- On load, if a token exists, calls `GET /api/auth/me` to re-validate; clears storage and logs out on failure.
- `login(identity, passkey)` → `POST /api/auth/login`, stores `{token, user}` directly from the response (no follow-up `/me` call).
- `logout()` clears storage only — no backend call.
- `ProtectedRoute` redirects to `/login` if no token/user; **no route-level role guarding** exists — the only role check anywhere is `user.role === 'ADMIN'` inside `SettingsPage` to show/hide admin sections. Every other authenticated page is visible to `VIEWER` and `ADMIN` alike.
- No token expiry client-side (matches backend — tokens never expire, see §4.1).

### 2.2 `/login` — LoginPage

Mobile/email + 6-digit passkey form. On submit calls `login()`; on failure shows a generic "Invalid mobile/email or 6-digit passkey" message (backend error detail is swallowed). Already-authenticated users hitting `/login` are bounced straight to `/dashboard`. Shows a static dev-login hint (`admin@aiceo.local / 123456`).

### 2.3 `/dashboard` — DashboardPage (CEO Command Center)

Main scan launcher and home summary.

- **Scan controls**: Nifty universe size select (50/100/200/500), top-N input, custom-symbols input (overrides/disables the 8 source checkboxes when set), and 8 source toggles (Nifty, Bulk Deal, Block Deal, F&O, Top Gainers, Top Losers, Volume Shockers, Top by Volume).
- **On mount**: loads latest scan (`GET /api/scan/results`), scan history (`GET /api/scan/history`), stock history summary (`GET /api/stocks/history/summary`), and checks for an in-flight job (`GET /api/scan/jobs/active`) to resume polling.
- **On Search**: `POST /api/scan/intraday/jobs` → polls `GET /api/scan/jobs/:jobId` every 1.5s until `completed`/`failed`.
- Displays: CEO summary, collapsible agent-workflow steps, market-bias/risk/side/scanned-count metric cards, BUY/SELL/WATCH/AVOID pill counts, top-5 opportunities (links to `/opportunities` and `/stocks/:symbol`), a "recurring opportunities" (stock memory) grid, and the last 8 history entries with a "View results" modal (full historical scan, reusable across pages — see §2.10).
- Zerodha-related scan errors surface Login/Settings shortcut buttons (`ScanErrorActions`, keyed off the error text containing "zerodha"/"kite").

### 2.4 `/opportunities` — OpportunitiesPage

Full sortable/filterable table of the latest scan.

- Loads latest scan + active job on mount; "Refresh" starts a new async job (`command: 'CEO, refresh today intraday opportunities'`).
- Filter bar: ALL/BUY/SELL/WATCH/AVOID, plus "View Scan Universe" (opens `ScanUniverseAuditPanel` modal — the funnel of fetched → mapped → analyzed → not-selected → skipped → ranked stocks).
- Table columns: Rank, Stock, Action, Price, Entry, Target1/2, Stop, R:R, Risk, Confidence, QA, Sources, Last Updated — all sortable, with inline "Executed Price"/"Qty" and a "Take Position" button per row (BUY or SELL depending on action) that calls `POST /api/positions/open`.
- Eye icon opens `OpportunityDetailModal`: full confidence analysis (`DecisionConfidencePanel`), price levels, CEO summary, candidate-discovery info, collapsible per-agent result cards (evidence/warnings/source snapshots), and a "Take position" panel that also calls `POST /api/positions/open`, then navigates to `/positions` on success.
- Collapsible "Source discovery audit" panel (`DiscoveryAuditPanel`, news/research collectors only).

### 2.5 `/positions` — PositionsPage

Manage open/closed trade positions.

- **Auto-refresh every 10 seconds** (`GET /api/positions?status=`) independent of user action, so P/L and suggestions stay live.
- OPEN/ALL/CLOSED filter tabs. "Refresh" (manual), "Check now" (`POST /api/positions/review-due`, forces immediate live re-review of all open positions), "Add Position" (opens `AddPositionModal`).
- `AddPositionModal`: search stocks (`GET /api/stocks/search`) → select → optional live-quote fetch (`GET /api/providers/market-data/zerodha/quote`, auto-fills entry price) → BUY/SELL toggle → entry/qty → `POST /api/positions/open` (client validates entry price drift ≤2% vs. live quote before submitting, mirroring the backend's own 2% check).
- Row actions: Eye (detail modal with evidence/warnings), X (`POST /api/positions/:id/close`).
- Suggestion column shows the backend-computed action: `HOLD`, `BOOK_PROFIT`, `TRAIL_STOP`, `EXIT`, `CUT_LOSS` (see §4.7).

### 2.6 `/market` — MarketPage

Read-only market-context snapshot: bias headline, breadth, Nifty/Bank Nifty %, India VIX, advance/decline, leading/lagging sectors, risk environment, source status. Loads on mount, manual Refresh only — `GET /api/market/context`. No writes.

### 2.7 `/market-movers` — MarketMoversPage

Groww-sourced Top Gainers / Top Losers / Volume Shockers / Top by Volume tables (`GET /api/market-movers`, `?refresh=true` for a forced re-scrape), each row linking a Zerodha-matched symbol to `/stocks/:symbol`.

**Notable client-only automation**: a "Rank Tracker" that the user can Start/Stop. While running, it polls every 3 minutes, diffs each symbol's rank against the previous snapshot, and if a symbol's rank improves by ≥3 positions (or is newly listed) it **automatically starts a background intraday scan** (`POST /api/scan/intraday/jobs` with `symbols` set to the matched movers) and polls it to completion. This state (running flag, next-run time, rank history, latest moves) is persisted in `localStorage` across reloads. This is entirely a frontend behavior — the backend has no concept of a "rank tracker."

Per-row Take Position button in the "Latest moves" modal opens a position directly (side inferred from category/change direction).

### 2.8 `/institutional-deals` — InstitutionalDealsPage

Manual JSON paste-in tool (mainly for admins, though the page itself doesn't gate on role) to seed institutional data the agents consume:

- Deal-type upload (BULK_DEAL / BLOCK_DEAL / FNO_STOCK): paste raw JSON → `POST /api/institutional-deals/latest` → replaces all stored rows for that type; shows a symbol-CSV output panel with a Copy button.
- FII/DII flow upload: paste raw JSON → `POST /api/institutional-deals/flow/latest` → full replace; shows a table of stored Category/Date/Buy/Sell/Net rows.
- Every upload **fully replaces** prior data for that type (not additive).

### 2.9 `/history` — HistoryPage

Last 7 days of saved scans (`GET /api/scan/history`), with client-side search (command/bias/risk/provider substring match, no server round-trip) and metric tiles (scan count, BUY/SELL/WATCH/AVOID split — computed client-side from the loaded list). "View results" reopens the full historical scan (`GET /api/scan/history/:scanId`) in the same modal used by Dashboard.

### 2.10 `/agents` — AgentsPage

Mostly a static/reference page describing the pipeline and agent roster (hardcoded arrays in the component — universe sources, 10 "active agent" cards, a "reserved agents" list marked Inactive/Legacy), plus two live sections: `GET /api/agents/summary` (per-agent monitor: avg score, latest signal/summary, warning counts, sourced from the persisted `opportunity_agents` table) and `GET /api/scan/verification/latest` (sanity-check panel: opportunity count, CEO-summary presence, per-row agent-summary count, live-source ratio, warnings).

**Important accuracy note**: the static "active agents" list on this page includes agents that are not actually wired into the live pipeline (see §5 for what's real vs. dead code), and `GET /api/agents/summary`'s hardcoded name list omits the Institutional Flow Agent even though it runs in every scan — so this page's live data table under-reports by one agent.

### 2.11 `/stocks/:symbol` — StockDetailPage

Read-only deep-dive: hero (action/confidence/last-updated), price-level metrics, CEO recommendation card, `DecisionConfidencePanel`, a hand-rolled SVG candlestick chart (`GET /api/stocks/:symbol/candles`), historical appearances (`GET /api/stocks/:symbol/history`), candidate-discovery info, news/research source panels (`GET /api/news/:symbol`, `GET /api/research/:symbol`), and one `AgentAnalysisCard` per specialist agent (signal, score, evidence, warnings, source snapshot). Gated only on `GET /api/stocks/:symbol/analysis` resolving; every other fetch fails silently into its own "unavailable" placeholder — there's no page-level error state.

### 2.12 `/settings` — SettingsPage

The largest page — an operational control panel, several sections admin-only (`user?.role === 'ADMIN'`):

- AI provider status (`GET /api/ai/status`) + recent AI runs (admin-only, `GET /api/ai/runs/recent`).
- Market-data provider status (`GET /api/providers/market-data/status`) + Zerodha instrument status, with action buttons: Zerodha Login (opens Kite OAuth in a new tab), Test Quote, Test Candles, Sync Instruments, Clear Session (admin-only) — all gated on whether a live Zerodha session exists.
- Production readiness panel (`GET /api/readiness`).
- Scan modes list (`GET /api/scan/modes` — intraday active, long-term/future-trend marked reserved).
- Live scan test suite (admin-only, `POST /api/scan/live-test`) — runs real back-to-back scans at given limits for smoke-testing.
- Editable app settings (admin-only, `GET/PUT /api/admin/settings`), grouped by key prefix (Options Intelligence, Institutional Flow, Official Announcements, Public Signals, Zerodha, AI Controls, Market Context, Scanner).
- Source configuration readiness (admin-only, `GET /api/signals/configuration` — shows what's configured without exposing secrets/templates).
- Official announcement ingestion controls + manual announcement entry (admin-only).
- User management (admin-only): create user, activate/deactivate, reset passkey (`/api/admin/users*`).

### 2.13 Shared components

`AppShell` (sidebar nav + logout), `StatusPill` (the one shared badge primitive, used everywhere), `MetricCard` (label/value/detail tile), `DecisionConfidencePanel` (renders Confidence Engine + QA agent summaries with a confidence band and per-agent contribution breakdown), `DiscoveryAuditPanel` (news/research collector audit), `ScanUniverseAuditPanel` (universe funnel), `ScanErrorActions` (Zerodha-specific error shortcuts).

---

## 3. Backend — the intraday scan pipeline (ground truth)

Entry points, all converging on `ScanService.runIntradayScan`:
- `POST /api/scan/intraday` — synchronous (`ScanController`)
- `POST /api/scan/intraday/jobs` — async job (`ScanController` → `ScanJobService`)
- `POST /api/ceo/ask` — natural-language command (`CeoController`)

**Pipeline steps** (`ScanService.java`):

1. **CEO command interpretation** — `CeoCommandInterpreter.interpret`. Tries an AI call (`AiReasoningService.interpretCommand`, returns structured JSON: scanType/limit/riskPreference) when Claude is enabled/available/within budget; otherwise falls back to a deterministic regex parser (`top N`, or first bare number, else the configured default limit). **`scanType` is hard-forced to `"INTRADAY"` regardless of what the AI returns** — long-term/future-trend intents are not actually actionable yet.
2. **Market context load** — `MarketService.context()`.
3. **Universe assembly** — either a custom symbol list (resolved against Zerodha instruments), or `buildMergedUniverse`, which unions up to 8 opt-in sources (Nifty index list, Bulk Deals, Block Deals, F&O stocks, Top Gainers, Top Losers, Volume Shockers, Top-by-Volume — Nifty + Bulk/Block default on, the rest default off), deduplicated by uppercased symbol.
4. **Dynamic Universe scoring/shortlist** — `DynamicIntradayUniverseService` scores every pooled stock with a live quote-only snapshot (price-volume confirmation, trend, relative volume, VWAP distance, liquidity, range penalty) computed **separately for BUY and SELL**, then does a balanced BUY/SELL selection so the shortlist isn't one-sided. Shortlist size = `max(requestedLimit * 2, 25)`, capped at 80.
5. **Candidate wrapping** — `CandidateDiscoveryService` just wraps each shortlisted stock into a `Candidate` tagged `SCAN_UNIVERSE` or `CUSTOM_SYMBOL`. **There is no further filtering/scoring here** (see §5 — the multi-collector candidate-pool design from the older reference doc is not implemented in the live path).
6. **Parallel per-stock agent analysis** — `ExecutorService` with `full-analysis-parallelism` workers (default 4, capped 8). Each stock: fetch live intraday snapshot → deterministic `IntradayDecisionService.decide` (action/sub-scores/entry/target/stop) → run specialist agents in parallel → run QA agent last with access to their outputs → reconcile QA verdict into final action/confidence → run the Confidence Engine for the final 0–100 score. Stocks whose live data can't be fetched are recorded as "skipped," not silently dropped.
7. **CEO Ranking** — `CeoRankingService.rankAll`: deterministic sort by confidence desc → QA priority (Approved<Watch<Rejected) → risk (Low<Medium<High) → symbol. Only the top N are kept as `opportunities`; a full audit trail (fetched/mapped/analyzed/not-selected/skipped/ranked) is retained for the universe-audit view.
8. **CEO summary** — AI-generated narrative (`AiReasoningService.summarizeScan`) with a deterministic fallback (`CeoSummaryService`, counts + top-3 evidence strings) when AI is off/unavailable.
9. **Persistence** — `ScanPersistenceService` writes `scan_runs`, `scan_opportunities`, `opportunity_agents`, `opportunity_agent_sources`, and creates pending backtest trackers for each opportunity.

### 3.1 Async scan jobs

- `POST /api/scan/intraday/jobs` — if an active (`queued`/`running`) job already exists, **returns that same job instead of starting a new one** (global single-flight dedup, no per-user isolation).
- `GET /api/scan/jobs/active`, `GET /api/scan/jobs/:jobId` — poll for `queued → running → completed|failed`, with progress percent/message.
- **No cancellation endpoint exists.** Jobs left `queued`/`running` after a backend restart are marked failed on startup (`markInterruptedJobsFailed`).
- `GET /api/scan/modes` — INTRADAY active, LONG_TERM/FUTURE_TREND reserved. `POST /api/scan/long-term` and `/api/scan/future-trend` are hard-coded HTTP 501 stubs — no logic exists behind them.
- `GET /api/scan/verification/latest`, `POST /api/scan/live-test` (admin, runs real scans at multiple limits for smoke-testing).

### 3.2 "Ask CEO"

`POST /api/ceo/ask` builds a scan request from the free-text message, runs it through the same interpreter/pipeline as above, and returns a templated answer plus the full `ScanResult` — the "answer" text itself is not LLM-generated; the narrative lives in `ScanResult.ceoSummary`.

---

## 4. Backend — agent inventory

All agents implement `IntradayAgent` and run inside `IntradayAgentEngine`. **Only Spring `@Component`-annotated classes are actually wired in.**

| Agent | Wired? | Confidence weight | Notes |
|---|---|---|---|
| Market Context Agent | Yes | 2 | Fixed score of 7; signal = market bias from `MarketService.context()`. |
| Technical Analysis Agent | Yes | **37** | VWAP/EMA9/EMA20/RSI from the live snapshot; dominant weight. |
| Volume & Liquidity Agent | Yes | **35** | Consolidates volume shock + liquidity + tradability into one score. |
| Risk Management Agent | Yes | 15 | From `IntradayDecisionService.riskScore()` + OHLC range. |
| Sector Rotation Agent | Yes | 6 | Stock's sector vs. market context's leading/lagging sectors. |
| Catalyst Agent | Yes | 5 | Google News RSS only, speed-capped at 8 source checks per scan; research/announcement lookup explicitly disabled for live scans. |
| Institutional Flow Agent | Conditional (`app.agents.institutional-flow.enabled`, default **true**) | 8 (skipped, not zeroed, if no evidence) | Runs by default but has no configured live data source out of the box — operates in "no evidence" mode. |
| Options Data Agent | Yes | 4 | Live Zerodha mini option-chain; skipped when N/A. |
| QA / Validation Agent | Yes (runs last, after all others) | Not weighted directly — caps confidence and can force WATCH/AVOID | Deterministic guardrails + optional AI QA validation, takes the **stricter** of the two verdicts. |
| Confidence Engine | Yes (not a Spring `IntradayAgent` — appended as a final aggregation step) | n/a (the aggregator) | Weighted sum of all agent scores + QA adjustment + missing-data/weak-signal penalties → final 0–100 score and band. |

**Dead code — classes that exist but are never instantiated (no `@Component`):**
- `VolumeShockAgent` — logic fully absorbed into `VolumeLiquidityAgent`.
- `LiquidityFilterAgent` — logic duplicated inside `VolumeLiquidityAgent`.
- `SocialSentimentAgent` — never runs at all, despite a live `SocialSignalService` existing and the Confidence Engine's warning text still referencing "social sentiment is disabled" as if it were a deliberately-toggled agent rather than simply unwired.

**CEO Agent** and **Dynamic Universe** are pipeline steps, not `IntradayAgent` beans — they only surface via `ScanOrchestrationStep` records and (partially) `AgentMonitorService`.

**`GET /api/agents/summary`** is keyed off a hardcoded 9-entry name list that **omits the Institutional Flow Agent**, so its live output never appears there even though it runs every scan.

### 4.1 Candidate discovery — design vs. reality

The four multi-source collector classes (`TechnicalVolumeCandidateCollector`, `SectorMomentumCandidateCollector`, `UnusualActivityCandidateCollector`, `SocialBuzzCandidateCollector`) and the `CandidateSource` values they'd produce (`TECHNICAL_VOLUME`, `NEWS_CATALYST`, `RESEARCH_ANNOUNCEMENT`, `SECTOR_MOMENTUM`, `UNUSUAL_ACTIVITY`, `SOCIAL_BUZZ`) **exist in code but are never invoked** by the live pipeline — confirmed by repo-wide reference search. The actual live path only ever produces `SCAN_UNIVERSE`/`CUSTOM_SYMBOL` candidates (merged universe → Dynamic Universe score → 1:1 wrap). Several agents still branch on the unused `CandidateSource` values, so those branches are effectively dead in production traffic. `Candidate.merge()` is also unused. This is the single biggest divergence from `2-Project-Reference.md`'s "Candidate Discovery Layer" design.

---

## 5. Backend — auth

- **Login**: `POST /api/auth/login` `{identity, passkey}` → looks up `app_users` by email/mobile/alias (case-insensitive), requires `status=ACTIVE`, verifies passkey with BCrypt.
- **Token**: not JWT — custom `"v1." + userId` payload, HMAC-SHA256 signed with `app.auth-token-secret`, base64url-encoded. **No expiry** — valid until the secret rotates or the user is deactivated.
- **Enforcement**: a global `AuthInterceptor` validates the token on every request except `/api/auth/login`, the Zerodha login/callback, and `/api/health`. Admin-only endpoints call `AuthService.requireAdmin()` explicitly inside each controller method — there is no middleware-level role gate, so every admin-protected endpoint must remember to call it itself.
- **Seeded users**: `admin@aiceo.local` / passkey `123456` (ADMIN), `viewer@aiceo.local` / passkey `654321` (VIEWER), created idempotently on startup.
- **Admin user management**: `GET/POST /api/admin/users`, `POST /api/admin/users/:id/status`, `POST /api/admin/users/:id/passkey`.

---

## 6. Backend — Zerodha / market data

- **OAuth**: `GET /api/auth/zerodha/login` builds the Kite Connect login URL; `GET /api/auth/zerodha/callback` exchanges `request_token` for an access token (SHA-256 checksum of `apiKey+requestToken+apiSecret`), strips secrets from the stored raw response, and persists the token **AES/GCM-encrypted** (key derived from `app.auth-token-secret`) in `broker_sessions`.
- **Instrument sync**: `GET /api/providers/market-data/zerodha/instruments/{status|sync}` — fetches/replaces the local `zerodha_instruments` table from Kite's CSV instrument dump per exchange.
- **Quote/candle test endpoints**: `GET /api/providers/market-data/zerodha/quote`, `/candles`.
- **Provider switch**: `DelegatingMarketDataProvider` is the `@Primary` bean. With `app.market-data-provider=zerodha` (current default) and `app.market-data.allow-test-data-provider=false` (current default), **the synthetic/test-data provider path is unreachable** — scans and position reviews fail hard if Zerodha isn't authenticated. There is effectively no mock fallback in the live system today, despite the original design calling for one.
- **Market context**: computed from live NSE `NIFTY 50` / `NIFTY BANK` quotes — bias (Bullish/Bearish/Neutral) from index change thresholds, risk environment (High if either index moved ≥1%, else Medium), breadth/leading-lagging sectors sampled from up to 50 liquid stocks.
- Live snapshots are cached 30s per exchange:symbol.

---

## 7. Backend — other subsystems

**Market Movers** (`/api/market-movers`): scrapes Groww.in (Top Gainers/Losers/Volume Shockers/Top by Volume) via Jsoup, matches company names to NSE symbols against the local Zerodha instrument table, backfills missing volume from live Zerodha quotes, persists to `market_movers_latest` as a refresh-failure fallback.

**Positions** (`/api/positions`): open from a scan opportunity (entry price required, no live-quote check) or manually (live-quote fetched, ≥2% price-drift rejected). Scheduled review every 10s (`app.positions.review-fixed-delay-ms`, overridden from the 50s code default), up to 100 due positions per cycle, parallel workers (default 3, capped 8). Review runs 4 deterministic agents (Market Context, Volume & Liquidity, Technical, Risk) and produces one of `HOLD` / `BOOK_PROFIT` / `TRAIL_STOP` / `EXIT` / `CUT_LOSS`. Manual `Check now` forces an immediate review; `Refresh` only re-reads the DB.

**Institutional Deals** (`/api/institutional-deals`): admin pastes raw JSON for `BULK_DEAL`/`BLOCK_DEAL`/`FNO_STOCK` or FII/DII flow; each upload **fully replaces** the prior stored rows for that type (not additive).

**Signals**:
- News (`/api/news/:symbol`) — active by default, Google News RSS, keyword sentiment, freshness tagging.
- Research (`/api/research/:symbol`) — degrades to hardcoded "go check NSE/BSE manually" links when no announcement data/RSS feed is configured (both blank by default).
- Social (`/api/sentiment/:symbol`) — entirely dependent on an admin-configured RSS template that is blank by default; returns "unavailable" otherwise.
- Official announcements — manual entry and on-demand ingestion work; **scheduled** ingestion is disabled by default (`signals.announcements-ingestion.enabled=false`), and its RSS template/symbols are blank out of the box.
- `/api/risk/:symbol` is a hardcoded stub — not wired to any live source.

**AI Provider** (`ai/`): `AiProvider` implementations are `DeterministicAiProvider` (default/off), `OpenAiProvider` (real, configured but currently inactive), `ClaudeAiProvider` (real, **currently active** per `app.ai.provider=claude`), `GeminiAiProvider` (stub, always unavailable). `AiReasoningService` is the sole caller, used for exactly three things: CEO command interpretation, Catalyst/news reasoning, and QA validation (plus final CEO-summary narrative) — every other agent is purely deterministic rule-based scoring; AI is a layered optional adjustment, never the primary signal. Calls are budget-capped (12 calls / 5 symbols per scan by default) and fully audited in `ai_agent_runs` (`GET /api/ai/runs/*`).

**Settings** (`/api/admin/settings`): admin-editable runtime key/value store (`app_settings` table) covering scanner limits/parallelism, universe URLs, Zerodha throttling, position review parallelism, market breadth sampling, AI budgets, and all the signals/institutional/options RSS templates and manual evidence maps — these override the `application.properties` defaults live, without a redeploy.

**Backtest** (`/api/backtests`): not a historical replay — a forward-looking outcome tracker. Every scan opportunity gets 5 checkpoints (5m/15m/30m/1h/EOD@15:30), and a scheduled job (60s default) fetches live snapshots to classify each as `target2_hit` / `target1_hit` / `stop_loss_hit` / `open`.

---

## 8. Database — key tables (`schema.sql`)

| Table | Purpose |
|---|---|
| `app_users` | Users, bcrypt passkey hashes, role, status |
| `scan_runs` | One row per completed scan (full JSON + summary columns) |
| `scan_jobs` | Async scan job state |
| `scan_opportunities` | Ranked opportunities per scan |
| `opportunity_backtests` | Forward-looking outcome tracker per opportunity |
| `open_positions` | User's open/closed positions + live review state |
| `opportunity_agents` | Per-agent analysis per symbol per scan |
| `opportunity_agent_sources` | Source evidence items backing an agent's analysis |
| `official_announcements` | Ingested/manual corporate announcements |
| `signal_ingestion_runs` | Announcement-ingestion job audit log |
| `broker_sessions` | Encrypted Zerodha access token + profile |
| `zerodha_instruments` | Synced Kite instrument master |
| `app_settings` | Runtime-editable admin settings |
| `ai_agent_runs` | Audit log of every AI provider call |
| `institutional_deals_latest` | Latest uploaded bulk/block/F&O deals |
| `institutional_flow_latest` | Latest FII/DII flow upload |
| `institutional_derivative_flow_latest` | Latest futures/OI derivative-flow snapshot |
| `options_chain_snapshot_latest` | Latest options-chain snapshot per symbol |
| `market_movers_latest` | Latest scraped Groww mover rows (refresh fallback) |

---

## 9. Key config defaults worth remembering

```
server.port=8090
app.market-data-provider=zerodha        # no mock fallback reachable in live path
app.market-data.allow-test-data-provider=false
app.scan.stock-universe-limit=200
app.scan.full-analysis-parallelism=4
app.dynamic-universe.enabled=true / pool-size=200
app.positions.review-parallelism=3
app.positions.review-fixed-delay-ms=10000   # overrides 50000 code default
app.ai.provider=claude                       # last-wins; openai config present but inactive
app.ai.claude.model=claude-sonnet-5
app.ai.ceo.enabled=true / news.enabled=true / research.enabled=false / qa.enabled=true
app.agents.institutional-flow.enabled=true   # but no live data source configured
app.signals.news-rss-url-template=<Google News RSS>   # active
app.signals.research/social/announcements-rss-url-template=<blank>  # disabled
app.signals.announcements-ingestion.enabled=false
spring.datasource.url=jdbc:h2:file:./data/ai-ceo-ism;AUTO_SERVER=TRUE
```

`GET /api/readiness` cross-checks these at runtime and flags production-mode off, missing provider keys, H2 usage, weak/dev auth secret, and local-property-secrets allowed.

---

## 10. Biggest gaps between the original design docs and current reality

1. **Candidate Discovery Layer** (multi-pool: technical/volume, news catalyst, research, sector momentum, unusual activity, social buzz) described in `2-Project-Reference.md` is **not implemented** — only a single merged-universe + Dynamic-Universe-score + 1:1-wrap path runs live.
2. **Social Sentiment Agent** is not just "disabled by config" — the class isn't wired into Spring at all; it cannot be turned on without adding `@Component` and re-testing.
3. **Volume Shock Agent** and **Liquidity Filter Agent** are dead code, fully superseded by `VolumeLiquidityAgent`.
4. **Institutional Flow Agent** is enabled by default but has no configured live data source, so it always runs in "no evidence" mode unless an admin fills in the manual/automated settings.
5. **Long-term / Future-trend scan modes** are pure HTTP 501 stubs — no fundamentals/valuation pipeline exists yet, despite being called out as an architectural placeholder in the reference doc.
6. **No mock/test-data fallback is reachable** in the live provider path today — the app fails hard on Zerodha auth/data issues rather than degrading to synthetic data, which is closer to "production-strict" than the original "mock-first, then replace" MVP plan.
7. **Research signal** effectively degrades to static NSE/BSE manual-check links out of the box — real announcement ingestion exists in code but is off by default.
8. **`/api/agents/summary`** under-reports the live agent roster by one (Institutional Flow Agent missing from its hardcoded name list).
9. Auth tokens **never expire** — there's no session timeout mechanism anywhere in the stack.
10. Admin authorization is enforced **per-endpoint** (`requireAdmin()` calls), not via a central role-based middleware — a new admin endpoint that forgets this call would be silently open to any authenticated user.
