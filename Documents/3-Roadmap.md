# AI CEO ISM - Roadmap

Date: 2026-06-20

## MVP Milestone

A logged-in user can run an intraday scan and see top N AI-ranked opportunities with agent-wise explanations.

The current MVP uses live Zerodha quotes/candles for market data. Research/news/official-announcement intelligence has an approved-source foundation, while social intelligence remains unavailable until an approved public source is configured. AI provider integration has started with CEO, News, Research, and QA as the first AI-assisted agents.

## Phase 0 - Product Freeze

Status: Mostly Done

Goal:

- Finalize the product direction before coding.

Deliverables:

- Project idea documented
- Product reference documented
- Page list agreed
- Agent list agreed
- API list agreed
- Mock-first foundation agreed
- Zerodha live-market integration added after foundation
- No public signup flow agreed
- Admin-created users only

## Phase 1 - Foundation Setup

Status: Done

Goal:

- Create the basic project skeleton.

Deliverables:

- Frontend app
- Backend app
- Shared types/contracts if needed
- Environment config
- Basic folder structure
- Basic database schema
- Auth structure
- Mock data provider structure

Success criteria:

- Frontend and backend can run locally.
- Backend exposes a simple health API.
- Frontend can call backend successfully.

## Phase 2 - Authentication

Status: Done

Goal:

- Build login without public signup.

Deliverables:

- User table
- Mobile/email + 6-digit passkey login
- Hashed passkey storage
- Session or JWT auth
- Role support: admin, viewer
- Protected frontend routes

Pages:

- /login

Success criteria:

- Existing DB user can log in.
- Inactive or invalid users cannot log in.
- Protected pages are blocked without login.

Current implementation note:

- Uses in-memory seeded users for development.
- Scanner APIs require a bearer token.
- PostgreSQL-backed users will replace the in-memory store later.

## Phase 3 - Mock Scanner MVP

Status: Done

Goal:

- Build the core intraday scanner using mock data.

Deliverables:

- Mock NSE stock universe
- Mock price/candle/volume data
- Mock market context
- POST /api/scan/intraday
- GET /api/scan/results
- Top 50 ranking engine
- BUY/SELL/WATCH/AVOID logic
- Risk disclaimer
- Natural command limit parsing for top N requests
- Broad Candidate Discovery Layer
- Mock market data provider with intraday snapshots
- Risk-reward and position-size fields
- Backend integration tests for auth, empty scan, scan limits, and candidate merging

Pages:

- /dashboard
- /opportunities

Success criteria:

- User can click Run Intraday Scan.
- Backend returns ranked top 50 opportunities.
- Dashboard and opportunities table update with results.
- User can ask for top 10, top 20, top 100, or top 500 and receive the requested limit up to the current maximum.
- First-time users see an empty state until a scan is run.
- Candidate discovery can merge multiple candidate sources for the same stock.

## Phase 4 - Agent Engine

Status: AI-assisted foundation started

Goal:

- Implement the multi-agent analysis layer.

Deliverables:

- CEO Agent
- Market Context Agent
- Technical Analysis Agent
- Volume & Liquidity Agent
- Risk Management Agent
- QA / Validation Agent
- News and Research source inputs feed Catalyst instead of acting as standalone agents
- Social Sentiment Agent removed from the active intraday flow and retained only as future optional scope
- Agent scoring model
- Agent-wise explanation output
- Agent Monitor page
- Agent summary API

Success criteria:

- Every recommendation includes:
  - Action
  - Confidence
  - Risk level
  - Reason
  - Agent-wise summary
  - QA status
  - Source status

Current implementation note:

- Mock intraday agents are implemented and persisted per opportunity.
- `/agents` shows CEO and agent health from stored scan output.
- `GET /api/agents/summary` returns the latest status, source status, average score, latest signal, warnings, and related stock count.
- AI provider foundation now supports CEO command interpretation, News reasoning, Research reasoning, and QA second-pass validation.
- Technical, Volume, Risk math, and Market breadth remain deterministic.
- Default provider is `mock`; OpenAI can be enabled through backend-only config.

## Phase 5 - Stock Detail Experience

Status: Mostly Done for Intraday MVP

Goal:

- Build the detailed explanation page for each stock.

Deliverables:

- /stocks/:symbol
- Price chart
- Entry, target, and stop-loss panel
- Technical analysis section
- Volume/liquidity section
- News summary section
- Research summary section
- Social sentiment section
- Risk management section
- QA validation section
- Final CEO recommendation section
- Source status indicators
- Historical intelligence section

Success criteria:

- User can open a stock from the opportunities table.
- Detail page explains why the recommendation was made.

Current implementation note:

- `/stocks/:symbol` exists with current analysis, historical intelligence, source intelligence, and a candle chart.
- `GET /api/stocks/:symbol/candles?interval=5m` tries live Zerodha candles first and falls back to mock candles if unavailable.
- Technical indicators in live scans use Zerodha candle-derived values.
- Research, news, and social source intelligence are still mock/foundation data.

## Phase 6 - Settings and Admin Basics

Status: Mostly Done for Intraday MVP

Goal:

- Add basic configuration screens.

Deliverables:

- /settings
- Data provider setting: mock now, zerodha later
- Scan universe setting: Nifty 50, Nifty 500, All NSE
- Risk rule settings
- Scoring weight settings
- Disclaimer text setting

Optional later:

- /users admin-only user management

Success criteria:

- Admin can view scanner settings.
- Settings structure is ready for future live provider configuration.

Current implementation note:

- `/settings` exists.
- Admin user management is implemented inside Settings.
- Settings shows official announcement ingestion status, recent ingestion runs, and an admin-only manual Run Now action.
- Settings includes an admin-only manual official announcement form and recent-announcement preview by symbol.
- Settings includes a read-only Source Configuration panel for RSS readiness, freshness window, source caps, ingestion enabled state, and configured symbol list.
- Settings includes an admin-only editable settings foundation backed by `app_settings` for safe non-secret scanner/source limits.
- Settings shows production-readiness warnings from provider status without exposing secrets.
- Settings shows safe AI provider status, model, availability, and enabled AI-assisted agents without exposing API keys.
- Scanner settings are still not fully runtime-wired; provider switching, scoring weights, and risk-rule editing remain future scope.

Future scope decision:

- Do not implement secret editing, broker credential editing, scoring-weight editing, or risk-rule editing in the current Intraday MVP.
- Keep scan universe, full runtime setting application, scoring weights, disclaimer editing, and provider switching as future scope.
- Current priority is to keep the scanner workflow fixed and stable before adding admin-level tuning controls.

## Phase 7 - Database Persistence

Status: Done for local MVP

Goal:

- Store important data for audit, history, and repeat viewing.

Deliverables:

- Users
- Scan runs
- Scan results
- Agent outputs
- Market context snapshots
- Audit timestamps
- Stock memory summary
- Historical scan result retrieval

Future pages:

- /history
- /agents

Success criteria:

- Scan result can be retrieved after page refresh.
- Historical scan runs can be stored and queried.

Current implementation note:

- H2 local persistence stores users, scan runs, scan opportunities, full scan JSON, and normalized agent outputs.
- H2 local persistence stores async scan jobs in `scan_jobs`.
- `GET /api/scan/history/:scanId`, `GET /api/stocks/:symbol/history`, and `GET /api/stocks/history/summary` are implemented.
- Admin-only `DELETE /api/scan/history/:scanId` is implemented for removing test or polluted saved scan results.
- `/history` shows scan history from the last 7 days only.
- Async scan jobs survive page refresh and can hydrate completed results from saved scan runs.
- Queued/running jobs are marked failed on backend restart so stale jobs do not remain active forever.

## Implemented Supporting Pages

- `/market` shows read-only intraday market context from `GET /api/market/context`.
- Market index context uses live Zerodha quotes where available.
- Market breadth now includes advance/decline/unchanged counts and leading/lagging sector foundation data.

## Phase 8 - Zerodha Integration

Status: Mostly Done for local MVP

Goal:

- Add real Zerodha market data after the mock MVP foundation is stable.

Deliverables:

- Zerodha Kite Connect auth flow
- API key/secret environment config
- Access token flow
- Instrument list sync
- Live quotes
- Historical candles
- Provider switch:
  - mock
  - zerodha
- Fallback if Zerodha fails
- Provider status API
- Dynamic scan universe for top N requests
- Large-scan UX expectation

Future APIs:

- GET /api/auth/zerodha/login
- GET /api/auth/zerodha/callback

Success criteria:

- Backend can fetch real Zerodha market data.
- Mock fallback remains available.

Current implementation note:

- `app.market-data-provider=zerodha` can activate the live provider locally.
- `POST /api/scan/intraday/jobs` starts an async scan job.
- `GET /api/scan/jobs/:jobId` returns queued/running/completed job progress and the final scan result.
- `GET /api/scan/jobs/active` returns the current queued/running job, if any.
- Starting another scan while one is queued/running returns the existing active job instead of launching duplicate live scans.
- `GET /api/providers/market-data/status` reports active provider, active status, Zerodha readiness, mock fallback, message, and last health check.
- `GET /api/auth/zerodha/login` returns a safe Zerodha login URL only when backend config is present.
- `GET /api/auth/zerodha/callback` exchanges `request_token` with Kite Connect and stores the access token encrypted in `broker_sessions`.
- `GET /api/providers/market-data/zerodha/quote?symbol=RELIANCE&exchange=NSE` fetches a live Zerodha quote using the stored token.
- `GET /api/providers/market-data/zerodha/candles?symbol=RELIANCE&exchange=NSE&interval=5m` fetches live Zerodha historical candles using the quote instrument token.
- `GET /api/stocks/:symbol/candles?interval=5m` now tries live Zerodha candles first and falls back to mock candles if unavailable.
- `GET /api/providers/market-data/zerodha/instruments/sync?exchange=NSE` syncs the NSE instrument master into `zerodha_instruments`.
- `GET /api/providers/market-data/zerodha/instruments/status?exchange=NSE` reports local instrument-master readiness and row count.
- Historical candle lookup now prefers the local instrument token and uses quote timestamp for the request window.
- Live scan supports user-requested top N commands such as top 10, top 50, top 100, and top 500, subject to configured universe and provider limits.
- Live market context can sample liquid-stock quotes for market breadth and sector leadership/lagging summaries.
- Dashboard shows rough live-scan time expectations before and during a scan.
- Settings displays provider status and a disabled/enabled Zerodha Login action without exposing API keys.
- Settings includes Zerodha quote, candle, and instrument sync actions for `NSE:RELIANCE` / `NSE`.
- Backend config placeholders exist for `kite.api-key`, `kite.api-secret`, `kite.redirect-url`, and `kite.api-base-url`.
- Provider selection is currently config-driven. Editable provider switching in Settings remains future scope.
- Real Zerodha keys are currently allowed in local `application.properties` for the MVP, but must move to environment variables or a secret manager before production or code sharing.

## Phase 9 - Public Research and News Sources

Status: Done for local Intraday MVP live-source foundation

Goal:

- Add fresh public/official external data for research and news agents.

Deliverables:

- NSE/BSE announcements collector
- News source integration
- Source links
- Published timestamps
- Stale-data warnings
- Improved Catalyst research source input
- Improved Catalyst news source input
- Mock research/news source contract APIs

Future optional:

- Social Sentiment Agent using approved APIs/public sources only if backtesting proves value for small-cap buzz or event-driven sentiment.

Success criteria:

- Research and news agents clearly show source links and freshness.
- App does not claim live facts without collected source data.

Current implementation note:

- `GET /api/news/:symbol` now tries a configured public RSS search feed and returns `public-rss` source items when available.
- `GET /api/research/:symbol` now returns official NSE/BSE verification links and can include configured research RSS items later.
- Source items include title, source name, URL, published time, source status, freshness, and summary.
- Stock detail page displays research and news source intelligence separately from agent scoring.
- Catalyst News Source Input can use public RSS source evidence when a stock enters through the news catalyst candidate path.
- Catalyst Research Source Input can use official verification-link evidence when a stock enters through the research/announcement candidate path.
- Agent source evidence is now included in saved scan JSON through `agentSummaries[].sourceItems`.
- Structured source evidence is also persisted in `opportunity_agent_sources` for future audit/query workflows.
- News Catalyst Candidate Collector no longer uses fixed demo symbols; it checks a capped number of scan-universe stocks through `NewsSignalService`.
- Research Announcement Candidate Collector no longer uses fixed demo symbols; it checks a capped number of scan-universe stocks through `ResearchSignalService`.
- Candidate source checks are capped by `app.candidates.news.max-source-checks` and `app.candidates.research.max-source-checks` to protect scan speed.
- News/Research candidate promotion requires collected fresh/recent non-neutral source signal. Official verification links alone do not promote every stock into the research candidate pool.
- Scan results now include `discoveryAudits` so the UI can show how many stocks each source collector checked, how many were promoted, whether checks were capped, and which source mode was used.
- `/opportunities` displays a Source Discovery Audit panel above the opportunities table for News and Research collectors.
- Historical scan result modals in `/history` and the dashboard also display the saved Source Discovery Audit.
- `official_announcements` stores ingested official/company announcements with symbol, title, source URL, published time, category, freshness, and ingest time.
- Admin-only announcement APIs exist for manual ingest, configured-feed ingest, and delete.
- Scheduled official announcement ingestion foundation is implemented but disabled by default through `app.signals.announcements-ingestion.enabled=false`.
- `signal_ingestion_runs` stores ingestion audit history for manual and scheduled official announcement jobs.
- Admin-only `POST /api/research/announcements/ingestion/run` and `GET /api/research/announcements/ingestion/status` are implemented.
- Admin-only `GET /api/signals/configuration` returns safe read-only source readiness without exposing raw templates or secrets.
- Stock detail Research sources highlight `official-ingested` items as official evidence with freshness and source link.
- `/opportunities` View popup highlights `official-ingested` source snapshots inside agent results.
- Dashboard and History saved-result modals show an `Official evidence` badge when saved agent source snapshots include `official-ingested`.
- Research signals prefer stored `official-ingested` announcements before configured RSS and verification links.
- Research candidate promotion can now happen from fresh stored official announcements.
- Official NSE RSS templates are configured by default for announcements, financial results, board meetings, and corporate actions.
- Official announcement ingestion supports global official feeds and filters each item by configured symbol and resolved company name before saving it as `official-ingested` evidence.
- Official announcement ingestion settings are runtime-editable from Settings through `app_settings`: enabled flag, delay, configured symbols, primary feed, and extra feed templates.
- Manual Run Now uses the current database settings, so admins can adjust symbols/templates without restarting the backend.
- Approved paid news feeds remain future scope if richer, licensed, low-latency coverage is required.
- News/Research RSS services relevance-filter items by symbol and warn clearly when evidence is stale/background-only.
- Social sentiment is disabled for the active intraday MVP because it is a weak/noisy signal for Indian liquid intraday trading.
- Social Sentiment Agent and Social Buzz Candidate Collector are retained only as future optional scope and are not active in the current scan flow.
- News and Research agents can use AI reasoning over collected snippets when the AI provider is available.

## Phase 10 - Production Hardening

Status: Partially Done

Goal:

- Make the app reliable and safer for regular use.

Deliverables:

- Redis caching
- Production-grade background queue
- Rate limiting
- Error logging
- Health checks
- Stronger role-based access
- Deployment config
- Backup/export options
- Improved passkey security rules
- Zerodha token security
- Job cancellation and retry controls

Success criteria:

- App can run reliably beyond local development.
- Failures are visible and recoverable.

Current implementation note:

- Local async scan jobs are implemented with a single backend worker and DB-backed job status.
- Duplicate active scan protection is implemented to avoid parallel Zerodha-heavy scans.
- Provider status now reports production-readiness warnings for local-only settings such as H2, development auth secret, mock provider mode, inactive Zerodha session, and local broker credential storage.
- AI provider status endpoint exists at `GET /api/ai/status`.
- Production-grade queueing, retries, cancellation, and rate-limit governance are still pending.

## Phase 11 - AI Agent Upgrade

Status: Started

Goal:

- Upgrade selected deterministic agents into provider-neutral AI-assisted agents without weakening math/rule safety.

Implemented:

- `AiProvider` abstraction with `MockAiProvider` and `OpenAiProvider`.
- Backend-only OpenAI config placeholders.
- Safe AI status API and Settings status card.
- CEO AI command intent parser with deterministic fallback.
- News AI reasoning over collected source snippets.
- Research AI reasoning over collected official/source snippets.
- QA AI second-pass validation over deterministic action, scores, and market context.
- QA AI reconciliation now gates final opportunities before ranking: `Needs Watch` can downgrade BUY/SELL to WATCH, and `Rejected` can convert the setup to AVOID.

Still pending:

- Live OpenAI smoke test after the API key is added.
- Claude/Gemini provider implementations later.
- Prompt/version audit persistence.
- Cost controls, per-scan AI call caps, and retry/backoff rules.
- AI-assisted final CEO narrative after ranking.

## Recommended Build Order

```text
1. Create project structure
2. Build authentication
3. Build dashboard with mock scan
4. Build agent engine
5. Build opportunities table and stock detail page
6. Add database persistence
7. Add settings
8. Add Zerodha integration - mostly done for local MVP
9. Add public research/news sources
10. Harden for production
```

## Roadmap Principle

Build the full product workflow with mock data first. Then replace mock sources with live data providers one by one. Zerodha market data is now live for the local MVP; research/news/official announcements and breadth have approved-source foundations; social and production operations remain the next replacement areas.

## Future Mode Reservation

The build remains Intraday-first for now.

When extending the architecture, reserve fields for:

```text
scanType
horizon
agentPipeline
resultType
evaluationType
```

Future modes should use separate pipelines:

```text
INTRADAY
LONG_TERM
FUTURE_TREND
```

Do not mix intraday, long-term, and future-trend scoring into one shared model.

## Intraday Candidate Discovery Principle

Before agent scoring, the intraday scanner should use a broad Candidate Discovery Layer.

Do not rely on one hard technical/volume filter.

Candidate pools should include:

```text
Technical / Volume
News Catalyst
Research / Corporate Announcement
Sector Momentum
Unusual Activity
Social Buzz, caution-weighted
```

Then:

```text
Merge + deduplicate candidates
Run agents
Run QA validation
CEO ranks top N
```

Important rule:

```text
A stock rejected by one candidate pool can still enter through another pool.
```

Example:

```text
Weak technical stock + fresh positive news
-> enters via News Catalyst pool
-> may become WATCH instead of being missed completely
```

This should be implemented before making candidate selection strict.
