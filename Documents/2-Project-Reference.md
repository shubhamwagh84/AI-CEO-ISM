# AI CEO ISM - Project Reference

Date: 2026-06-20

## Project Vision

Build an AI Multi-Agent Intraday Stock Opportunity Scanner for the Indian stock market.

The user can ask:

> CEO, scan all NSE-listed companies and tell me today's top 50 intraday opportunities.

The system should analyze market data, research, news, sentiment, technical indicators, volume, liquidity, and risk. It should return ranked intraday opportunities with BUY, SELL, WATCH, or AVOID recommendations.

This project is an AI-based analysis and education tool. It must not place real trades in version 1.

## Agreed Direction

- Build the full project architecture first using mock/sample data, then replace sources one by one.
- Use real Zerodha Kite Connect market data in the local Intraday MVP.
- Zerodha credentials are temporarily allowed in local `application.properties` for MVP testing only.
- Before production or code sharing, move Zerodha credentials to backend environment variables or a secret manager.
- Do not expose API keys in the frontend.
- Design the data provider layer so mock data and Zerodha can be switched without rewriting the app.
- Use clear disclaimers and avoid guaranteed-profit language.
- Treat recommendations as potential setups, not financial advice.

## Agreed Tech Stack

Frontend:

- React
- TypeScript
- Tailwind CSS
- Chart library later for stock charts

Backend:

- Spring Boot
- Java 17
- REST APIs
- Service-layer architecture for agents and market data providers

Database:

- H2 file database for local MVP
- PostgreSQL later for production

Cache and background jobs:

- Redis later
- Local async scan jobs implemented for MVP
- Production-grade queue/scheduled scan jobs later

AI:

- Agent services and deterministic mock scoring first
- LLM integration later through backend-only configuration
- Current intraday agents use deterministic scoring over live Zerodha market data plus source-backed research/news/social foundations.
- AI provider foundation exists with `app.ai.provider=mock` by default and `app.ai.provider=openai` for OpenAI.
- Provider design is vendor-neutral so Claude, Gemini, or local LLM providers can be added later without rewriting agent logic.

## Recommended Version 1 Scope

Version 1 should prove the full workflow end to end:

1. Dashboard UI
2. Mock NSE stock universe
3. Mock market context
4. Mock/live-ready data provider abstraction
5. Multi-agent analysis pipeline
6. Scoring and ranking engine
7. Top 50 intraday opportunities table
8. Stock detail panel
9. Agent-wise explanation
10. Risk warning and last updated timestamp

Current local MVP status:

- Live Zerodha quotes and 5-minute candles are integrated for market data.
- Async scan jobs are persisted and can resume after page refresh.
- Duplicate active scans are blocked by returning the existing queued/running job.
- Historical scan results are stored locally and shown for the last 7 days.
- Catalyst source intelligence uses configured public news RSS (`public-rss`) plus live market behavior.
- Research/announcement lookup is disabled for active intraday scans to protect speed.
- News source summaries warn when evidence is stale or only suitable as background context.
- Agent source snapshots are saved in scan JSON and normalized into `opportunity_agent_sources`.
- The `/opportunities` View popup and stock detail agent cards can show saved source snapshot links per agent.
- News candidate collector uses the news signal service instead of hardcoded demo stock symbols.
- Candidate news source checks are capped by `app.candidates.news.max-source-checks`.
- Catalyst also caps per-stock public news RSS lookups using `signals.news-max-source-checks` / `app.candidates.news.max-source-checks`; candidates beyond the cap use live market behavior only unless they already carry a news catalyst tag.
- Official announcements, research RSS, and stored announcement DB are retained only as future/background scope, not active scan inputs.
- Scan results include `discoveryAudits` for source collector transparency.
- `/opportunities` shows how many News stocks were checked, promoted, capped, and which source mode was used.
- Historical result modals in `/history` and the dashboard show the same saved Source Discovery Audit for the selected scan.
- Social sentiment no longer uses hardcoded mock promotion. It stays `unavailable` until an approved public/social RSS template is configured.
- Market context now includes advance/decline counts and leading/lagging sector foundation data.
- Provider status now includes production-readiness warnings for local-only settings such as H2, mock provider mode, development auth secret, and local broker credential storage.
- Admin editable settings foundation exists for safe non-secret scanner/source limits in `app_settings`; secrets remain in backend config only.
- AI provider foundation is implemented for CEO command intent, News reasoning, Research reasoning, and QA validation.
- AI is off by default through the mock provider; deterministic fallback remains active when no AI key/provider is configured.
- QA AI validation now reconciles the final opportunity: a BUY/SELL can be downgraded to WATCH, or rejected to AVOID, before ranking/saving.

## Authentication and User Onboarding

There will be no public signup flow.

The admin/project owner will create users directly in the database or through a future admin-only user management screen.

Login fields:

- Mobile number or email
- 6-digit numeric passkey

Login rules:

- User must exist in the database.
- User must be active.
- Passkey must match.
- Role should control access to admin pages.

Suggested user fields:

```text
id
name
email
mobile
passkey_hash
role
status
created_at
updated_at
last_login_at
```

Important:

- Even though the passkey is only 6 digits, it should be stored as a hash in the database.
- The plain passkey should never be stored in frontend code.
- Public users should not be allowed to self-register.
- Current development implementation uses in-memory seeded users and BCrypt-hashed passkeys.
- Scanner APIs require a bearer token after login.

Initial roles:

```text
admin
viewer
```

Admin can manage users later. Viewer can use scanner and view analysis.

## UI Pages

### 1. Login Page

Route:

```text
/login
```

Purpose:

- Authenticate existing users only.

UI elements:

- Mobile number or email input
- 6-digit numeric passkey input
- Login button
- Basic error message for invalid login

No signup link should be shown.

### 2. Main Dashboard / CEO Command Center

Route:

```text
/dashboard
```

Purpose:

- Main home page after login.
- Gives the user a high-level view of market context and scan status.

UI elements:

- Ask CEO input box
- Run Intraday Scan button
- Refresh Data button
- Market context card
- Scan status: idle, running, completed, failed
- Last updated timestamp
- Risk disclaimer
- Top opportunity summary counts:
  - BUY
  - SELL
  - WATCH
  - AVOID
- Market bias summary

### 3. Intraday Opportunities Page

Route:

```text
/opportunities
```

Purpose:

- Show ranked top 50 intraday opportunities.

Table columns:

- Rank
- Stock symbol
- Company name
- Action
- Current price
- Entry level
- Target 1
- Target 2
- Stop-loss
- Risk level
- Confidence
- QA status
- Last updated

Filters:

- Action
- Risk level
- Sector
- Confidence range
- Symbol/company search

Clicking a stock should open the stock detail page or side panel.

### 4. Stock Detail / Analysis Page

Route:

```text
/stocks/:symbol
```

Purpose:

- Explain why a stock received a recommendation.

UI sections:

- Stock header: symbol, company name, action, confidence
- Price chart
- Entry, target, and stop-loss summary
- Technical analysis summary
- Volume/liquidity summary
- News summary
- Research summary
- Social sentiment summary
- Risk management summary
- QA validation
- Final CEO recommendation
- Source status: mock, live, stale, unavailable

### 5. Market Context Page

Route:

```text
/market
```

Purpose:

- Show overall market condition and trading environment.

UI sections:

- Nifty trend
- Bank Nifty trend
- India VIX
- Sector rotation
- Market breadth
- Advance/decline ratio
- Preferred side: Buy, Sell, Both, Avoid
- Risk environment: Low, Medium, High

### 6. Scan History Page

Route:

```text
/history
```

Purpose:

- Show past scans for review and audit.

UI sections:

- Scan date/time
- Number of stocks scanned
- Top recommendation
- Market bias
- Scan status
- Data source used: mock/live
- Link to old results

### 7. Agent Monitor Page

Route:

```text
/agents
```

Purpose:

- Admin/advanced page to inspect all agent outputs and health.

UI sections:

- Agent name
- Status
- Last run time
- Source status
- Error message if any
- Average score
- Latest output summary

Agents shown:

- CEO Agent
- Market Context Agent
- Catalyst source inputs for research/news evidence
- Technical Analysis Agent
- Volume & Liquidity Agent
- Risk Management Agent
- QA / Validation Agent

### 8. User Management Page

Route:

```text
/users
```

Purpose:

- Admin-only page for manually managing user access.

Admin actions:

- Create user
- Enter mobile/email
- Generate or set 6-digit passkey
- Set role: admin/viewer
- Activate/deactivate user
- Reset passkey

No public signup flow should be added.

### 9. Settings Page

Route:

```text
/settings
```

Purpose:

- Configure scanner and data-provider behavior.

Settings:

- Data provider: mock/Zerodha
- Zerodha status: connected/not connected
- Official announcement ingestion status and manual run action
- Manual official announcement entry for admin-created company catalysts
- Read-only source configuration readiness for news, research, official announcements, source caps, freshness, and ingestion symbols
- Editable app settings for safe non-secret values such as default/max result limit, announcement freshness hours, social source cap, and market breadth symbol cap
- Production readiness warnings from the market data provider status API
- AI provider status showing provider, model, availability, and enabled AI-assisted agents without exposing API keys
- Scan universe: Nifty 50, Nifty 500, All NSE
- Scoring weights
- Risk rules
- Market hours config
- Disclaimer text

### 10. Zerodha Setup Page - Future

Route:

```text
/settings/zerodha
```

Purpose:

- Configure Zerodha Kite Connect later.

UI elements:

- Connect Zerodha button
- Token status
- Last authenticated time
- Data provider health
- Reconnect button

## Initial UI Build Scope

Start with:

```text
/login
/dashboard
/opportunities
/stocks/:symbol
/settings
/market
/history
/agents
```

Add later:

```text
/users
/settings/zerodha
```

## Zerodha Integration

The user has a Zerodha account. Zerodha Kite Connect is integrated for the local Intraday MVP.

Current local properties:

```env
app.market-data-provider=zerodha
kite.api-key=
kite.api-secret=
kite.redirect-url=http://localhost:8090/api/auth/zerodha/callback
```

Do not expose the API key, API secret, request token, or access token in frontend code. Local `application.properties` is acceptable only for MVP testing on the developer machine. Before production, code sharing, or deployment, move broker credentials to backend environment variables or a secret manager.

Provider design:

```text
MarketDataProvider
  MockMarketDataProvider
  ZerodhaMarketDataProvider
```

Provider behavior:

```text
app.market-data-provider=mock     -> mock-only local testing
app.market-data-provider=zerodha  -> live Zerodha first, mock fallback where allowed
```

## Candidate Discovery Layer

Agreed on 2026-06-19:

Do not use one hard first-level filter that only depends on technical and volume signals.

Reason:

A company may look weak technically, but fresh positive news, a new order, an exchange announcement, a result update, or a sector catalyst may make it important for today's intraday watchlist. If the stock is eliminated too early, later agents cannot bring it back.

Instead of a strict first-level filter, use a broad candidate discovery layer.

Candidate pools:

```text
Technical / Volume Candidate Pool
News Catalyst Candidate Pool
Research / Corporate Announcement Candidate Pool
Sector Momentum Candidate Pool
Unusual Activity Candidate Pool
Social Buzz Candidate Pool, low trust and caution-weighted
```

Merged candidate flow:

```text
All NSE stocks
  -> Technical / Volume Candidate Collector
  -> News Catalyst Candidate Collector
  -> Research / Announcement Candidate Collector
  -> Sector Momentum Candidate Collector
  -> Unusual Activity Collector
  -> Social Buzz Collector

Merge + deduplicate candidates

Run agent scoring on merged candidates

Run QA validation

CEO ranks final top N
```

Important rule:

```text
A stock eliminated from one candidate pool is not eliminated from the full system.
```

Example:

```text
ABC fails Technical / Volume Candidate Pool
ABC passes News Catalyst Candidate Pool
ABC enters merged candidates
Agents analyze ABC
Final action may become WATCH
```

Candidate object should keep source context:

```json
{
  "symbol": "ABC",
  "candidateSources": ["NEWS_CATALYST"],
  "candidateReasons": [
    "Positive order announcement before technical confirmation"
  ]
}
```

Final output example:

```text
Action: WATCH
Reason: Positive news catalyst, but technical confirmation is pending. Watch above Rs X.
QA Status: Needs confirmation
```

Layer principle:

```text
Candidate Discovery Layer = broad and inclusive
Agent Scoring Layer = analytical and comparative
QA Validation Layer = strict and safety-focused
CEO Ranking Layer = final top N selection
```

Avoid naming this a "first-level filter" in the final architecture because filter sounds too destructive. Prefer:

```text
Candidate Discovery Layer
```

## Agent Data Dependencies

### CEO Agent

Purpose:

- Main controller.
- Accepts user request.
- Uses AI command interpretation when `app.ai.provider=openai` and an API key is configured.
- Combines all agent outputs.
- Ranks stocks.
- Produces final BUY, SELL, WATCH, or AVOID decision.

External data needed:

- No direct external data.
- Uses outputs from all other agents.

### Market Context Agent

Purpose:

- Understand overall market direction and risk environment.

Data needed:

- Nifty trend
- Bank Nifty trend
- India VIX
- Sector indices
- Market breadth
- Advance/decline ratio
- FII/DII data if available

Possible sources later:

- Zerodha market/index data
- NSE/BSE public data
- Paid market data provider if needed

### Research / Announcement Source Input

Status:

- Disabled for the active intraday MVP.
- Retained as future/background scope only.
- Catalyst does not call research RSS, official announcement RSS, or stored official announcement DB during live scans.

Future purpose:

Data needed:

- Company announcements
- Corporate actions
- Quarterly results
- New orders
- Management updates
- Bulk/block deals
- Sector-specific updates

Possible public sources later:

- NSE corporate announcements
- BSE filings
- Company investor relations pages
- Official press releases

Important:

- The AI cannot know today's research updates unless fresh data is collected.
- Do not store or score official announcement evidence during the active intraday scan.
- If this returns later, collect in a background job and let scans read only fresh same-day evidence.
- LLM reasoning may interpret collected official/source snippets in a future version, but it must not invent facts or override missing data.

### News Source Input

Purpose:

- Feed latest business, economic, sector, and company news into the Catalyst Agent.

Data needed:

- News headlines
- Source name
- Published timestamp
- Article URL
- Short summary

Possible sources later:

- RSS feeds where allowed
- News APIs
- Publisher pages where terms allow
- Official company/government/RBI press releases

Important:

- Do not copy full articles.
- Store headline, link, timestamp, and short summary only.
- LLM reasoning may classify collected snippets for Catalyst as positive/negative/neutral and intraday-relevant/background-only.

Catalyst direction rule:

- Positive source evidence supports BUY setups and conflicts with SELL setups.
- Negative source evidence supports SELL setups and conflicts with BUY setups.
- Negative news is not automatically bad; it becomes useful when the technical action is SELL.
- Conflicting source evidence should reduce Catalyst confidence and allow QA to downgrade.

### Social Sentiment Agent

Status:

- Disabled for the active intraday MVP.
- Kept only as future optional scope for small-cap buzz or special event-driven sentiment research.

Reason:

- For Indian intraday/Nifty-style liquid stocks, social sentiment is noisy and weaker than price, volume, liquidity, sector, institutional flow, options, official news, and announcements.

Future purpose only:

- Understand public chatter and hype/noise around a stock.

Data needed:

- Public mentions
- Sentiment score
- Mention volume
- Hype level
- Manipulation/noise caution flag

Possible sources later:

- Reddit API
- X/Twitter API
- Public forums where allowed
- Telegram only with proper access/permission

Important:

- Social sentiment is noisy.
- Keep its scoring weight low in version 1.

### Institutional Flow Agent

Status:

- Disabled for the active intraday MVP.
- The agent class is kept behind `app.agents.institutional-flow.enabled=false`.
- It should not run during normal scans, should not appear as an active specialist result, and should not affect CEO ranking or Confidence Engine scoring.

Reason:

- Institutional data is powerful only when sourced from reliable, fast, licensed/live feeds.
- Without that feed, the agent adds scan time and often returns incomplete context.
- Intraday speed is more important than slow or weak institutional confirmation.

Future purpose only:

- Re-enable after connecting a reliable source for FII/DII, delivery percentage, bulk/block deals, futures OI, and buildup/unwinding data.
- When re-enabled, validate it with backtesting before giving it scoring weight.

### Technical Analysis Agent

Purpose:

- Analyze intraday chart setup.

Data needed:

- Current price
- OHLC data
- 1-min/5-min/15-min candles
- Previous day high/low
- Volume

Calculations:

- VWAP
- EMA 9
- EMA 20
- RSI
- MACD
- Supertrend
- Support/resistance
- Opening range breakout
- Candlestick pattern

Possible source later:

- Zerodha Kite market data and historical candles

### Volume & Liquidity Agent

Purpose:

- Confirm whether price movement has real participation and whether the stock is tradable enough for intraday execution.
- Consolidates volume shock, liquidity quality, and tradability into one score so the system does not double-count the same volume signal.

Data needed:

- Current volume
- Average volume
- Relative volume
- Volume shock / unusual participation
- Tradability verdict
- Bid/ask spread if available
- Market depth if available
- Delivery percentage if available
- Option chain/open interest if included later

Possible sources later:

- Zerodha quotes/depth/candles
- Dedicated data provider if richer depth/OI is needed

### Risk Management Agent

Purpose:

- Validate risk-reward and trade safety.

Data needed:

- Entry price
- Stop-loss
- Targets
- Volatility
- Liquidity score
- Confidence score
- News risk

Rules:

- Avoid poor risk-reward setups.
- Avoid low-liquidity stocks.
- Every BUY/SELL must have stop-loss.
- Prefer at least 1:2 risk-reward.

External data needed:

- Mostly no separate source.
- Uses technical, volume, and news outputs.

### QA / Validation Agent

Purpose:

- Final safety and consistency check.

Checks:

- Conflicting signals
- Missing stop-loss
- Stale data
- Negative news against buy signal
- Weak market context
- Poor risk-reward
- Low confidence

External data needed:

- No separate source.
- Uses all agent outputs, timestamps, and source status.
- Rule-based QA remains mandatory. LLM QA is a second-pass consistency checker, not the only validation layer.
- QA AI output can gate the final CEO recommendation: `Needs Watch` downgrades BUY/SELL to WATCH and caps confidence, while `Rejected` turns the setup into AVOID.

## AI Provider Architecture

Current provider contract:

```text
AiProvider
  MockAiProvider
  OpenAiProvider
```

Configuration:

```properties
app.ai.provider=mock
app.ai.openai.api-key=
app.ai.openai.model=gpt-4o-mini
app.ai.ceo.enabled=true
app.ai.news.enabled=true
app.ai.research.enabled=true
app.ai.qa.enabled=true
```

Important rules:

- API keys stay backend-only.
- `mock` provider is the safe default and uses deterministic scanner behavior.
- `openai` provider enables AI command interpretation and AI-assisted News, Research, and QA reasoning.
- Technical, volume, risk math, and market breadth remain deterministic calculations.
- Future providers such as Claude, Gemini, or local LLMs should implement the same `AiProvider` contract.
- AI outputs must be structured JSON and must use only data already collected by the app.

## Source Status Rule

Every agent output should include a source status:

```text
mock
live
stale
unavailable
```

This prevents the app from pretending it used live data when it did not.

Example:

```json
{
  "agent": "Catalyst Agent",
  "sourceStatus": "mock",
  "sentiment": "Positive",
  "summary": "Sample news signal used for development.",
  "lastUpdated": "2026-06-19T09:30:00+05:30"
}
```

## Suggested Scoring Weights

Version 1 weights reliable intraday market-data agents most heavily. The old fixed-score universe validation layer was removed because official Nifty universe and Dynamic Universe are selection/audit inputs, not per-stock weighted agents.

```text
Technical Analysis Agent: 37%
Volume & Liquidity Agent: 35%
Risk Management Agent: 15%
Sector Rotation Agent: 6%
Catalyst Agent: 5%
Market Context Agent: 2%
```

News and Research feed the Catalyst Agent instead of being counted separately. Social Sentiment is disabled for the intraday MVP.

QA Agent should not just add score. It should approve, reject, or mark as watch.

## Scan Universe Source

Intraday scans start from official Nifty index constituent lists, not public top-gainer/loser pages and not broad alphabetical broker instruments.

Config:

```properties
app.scan.stock-universe-limit=200
app.scan.index-universe.enabled=true
app.scan.index-universe.nifty50-url=https://archives.nseindia.com/content/indices/ind_nifty50list.csv
app.scan.index-universe.nifty100-url=https://archives.nseindia.com/content/indices/ind_nifty100list.csv
app.scan.index-universe.nifty200-url=https://archives.nseindia.com/content/indices/ind_nifty200list.csv
app.scan.index-universe.nifty500-url=https://archives.nseindia.com/content/indices/ind_nifty500list.csv
```

Rule:

- 50 or below uses Nifty 50.
- 51 to 100 uses Nifty 100.
- 101 to 200 uses Nifty 200.
- Above 200 uses Nifty 500.

After official symbols are loaded, the app maps them to Zerodha NSE instruments when the local instrument cache is available, fetches fresh Zerodha quote data, quote-scores intraday activity across the configured universe, and sends only the strongest shortlist into full candle-based agent analysis.

Candidate Discovery in the active intraday MVP is intentionally simple:

- It does not run an early News Catalyst Candidate Collector.
- It does not call public news RSS before full analysis.
- It wraps the Dynamic Universe shortlist into `SCAN_UNIVERSE` candidates.
- Catalyst Agent checks capped news evidence later during full specialist analysis.
- This keeps the scan order speed-first: market/universe first, source intelligence later.

Dynamic Universe fast filter uses quote-only data:

- last price
- previous close
- day open/high/low
- day volume
- quote timestamp
- quote instrument token when available

It does not call historical candle APIs for the full configured universe. Candle/indicator data starts after the shortlist is selected.

Official Nifty CSV cache:

- The app caches only the requested official index list, such as Nifty 200.
- The cache stores parsed CSV rows and the ready `Stock` universe: symbol, company name, sector/industry, exchange.
- Cache key is index plus current India market date.
- The cache is valid only for the same day.
- Next day, or backend restart, the list is fetched again when requested.
- Live Zerodha quotes, candles, indicators, Dynamic Universe scores, QA, and Confidence scores are not cached for new scans.

Full agent analysis shortlist rule:

```text
shortlist size = max(user requested count * 2, 25)
max shortlist size = 80
```

Example: if the scan universe is 200 and the user asks for top 5, the system quote-scores the Nifty 200 universe, selects 25 high-activity candidates, runs candle-based full agents on those 25, and returns the final top 5.

Parallel execution:

- Full stock analysis now uses controlled parallel workers.
- Config: `app.scan.full-analysis-parallelism=4`.
- Runtime setting key: `scanner.full-analysis-parallelism`.
- Each worker builds one shortlisted stock opportunity at a time.
- Worker count is capped to protect broker API limits.
- Independent specialist agents still run in parallel inside each shortlisted candidate.
- QA / Validation Agent runs after those specialist summaries are available.
- Confidence Engine runs after QA.
- CEO Ranking runs after all analyzed stocks return.
- Zerodha prepared quote cache is shared across scan workers so workers can reuse the bulk quote fetch instead of forcing extra per-symbol quote calls.

If the official index CSV cannot be loaded, the scan should fail clearly instead of silently falling back to a broad Zerodha stock list. Broad Zerodha fallback is allowed only when `app.scan.index-universe.enabled=false` / `scanner.index-universe.enabled=false` is intentionally configured.

## Recommendation Language

Use:

- Potential intraday opportunity
- Higher probability setup
- Suggested entry level
- Suggested watch level
- Risk level
- Confidence score

Avoid:

- Guaranteed profit
- Sure shot
- Risk-free
- Must buy
- Must sell

## Open Position Monitoring

Active behavior:

- `/positions` tracks trades the user opened from an opportunity.
- `/positions` also supports manually adding a position by searching Zerodha instruments with company name or symbol.
- Manual positions store a nullable scan id because they do not originate from a scan result.
- Manual position search uses the local Zerodha instrument master and returns exact `exchange:symbol` values for NSE/BSE equities.
- If the user leaves target or stop-loss blank, backend defaults are created from the entry price.
- `Refresh` only reloads saved DB rows and does not run agents.
- `Check now` forces a live review of all open positions.
- Scheduled review runs every `app.positions.review-fixed-delay-ms`, default 4 minutes.

Optimized review flow:

- Position reviews prepare all open position symbols in one batch so Zerodha quote data can be reused.
- Market context is fetched once per review batch, not once per position.
- Each position still gets candle-based stock review for VWAP, EMA, RSI, volume, risk, and technical signals.
- Reviews run with controlled parallel workers.
- Config: `app.positions.review-parallelism=3`.
- Runtime setting key: `positions.review-parallelism`.
- The worker count is capped to protect Zerodha API limits.

Position suggestions:

```text
HOLD
BOOK_PROFIT
TRAIL_STOP
EXIT
CUT_LOSS
```

## Required Disclaimer

This is an AI-based market analysis tool for educational and informational purposes only. It does not guarantee profit and is not financial advice. Users must make their own trading decisions.

## Initial API Plan

```text
GET  /api/stocks/list
GET  /api/market/context
POST /api/scan/intraday
POST /api/scan/intraday/jobs
GET  /api/scan/jobs/:jobId
GET  /api/scan/jobs/active
GET  /api/scan/results
GET  /api/scan/history
GET  /api/scan/history/:scanId
DELETE /api/scan/history/:scanId   admin only, removes a saved scan result
GET  /api/stocks/:symbol/analysis
POST /api/ceo/ask
GET  /api/news/:symbol
GET  /api/research/:symbol
GET  /api/research/announcements/:symbol
POST /api/research/announcements
POST /api/research/announcements/:symbol/ingest-configured-feed
POST /api/research/announcements/ingestion/run
GET  /api/research/announcements/ingestion/status
DELETE /api/research/announcements/:announcementId
GET  /api/signals/configuration
GET  /api/sentiment/:symbol
GET  /api/risk/:symbol
GET  /api/ai/status
GET  /api/admin/settings
PUT  /api/admin/settings/:key
```

Zerodha/provider APIs:

```text
GET /api/auth/zerodha/login
GET /api/auth/zerodha/callback
GET /api/providers/market-data/status
GET /api/providers/market-data/zerodha/quote
GET /api/providers/market-data/zerodha/candles
GET /api/providers/market-data/zerodha/instruments/sync
GET /api/providers/market-data/zerodha/instruments/status
```

## Implementation Stages

### Stage 1 - Mock MVP

- Build frontend dashboard.
- Build backend APIs.
- Create mock data provider.
- Create agent prompt files.
- Create scoring engine.
- Return top 50 ranked mock opportunities.

### Stage 2 - Zerodha Market Data

- Add Kite Connect auth flow.
- Fetch instruments.
- Fetch live quotes and candles.
- Replace mock market data with live provider.
- Keep mock fallback.
- Status: mostly done for local MVP.
- Provider is config-driven through `app.market-data-provider`.
- Large top N scans use async jobs and active-job reuse to avoid duplicate Zerodha-heavy scans.

### Stage 3 - Public Research and News

- Add NSE/BSE announcement collectors.
- Add allowed RSS/news API integrations.
- Add source links and timestamps.
- Add stale-data warnings.
- Status: news-only active for intraday scans; research/announcement lookup is future scope.
- Public news RSS is available through `app.signals.news-rss-url-template`.
- Catalyst public news lookup is capped for scan speed; OpenAI news reasoning runs only when collected news items exist.
- Agent source snapshot persistence is implemented.
- News candidate discovery is service-backed and speed-capped instead of fixed-symbol mock selection.
- Source discovery audit is implemented on scan results and the opportunities page.
- Source discovery audit is also visible in historical scan result modals.
- Official announcement ingestion/admin DB foundation exists in code but is not used by active intraday Catalyst scans.
- Official announcement RSS templates and ingestion symbols are blank by default.
- `/settings` shows read-only source configuration readiness without exposing raw templates or secrets.
- News signal service suppresses irrelevant RSS items and clearly separates fresh/recent evidence from stale background context.
- Social Sentiment Agent and Social Buzz Candidate Collector are disabled for the active intraday MVP and retained only as future optional scope.
- Market Context includes advance/decline/unchanged counts plus leading and lagging sector lists, using live Zerodha quote sampling when the live provider is available.
- Settings includes an admin-only editable settings foundation stored in `app_settings` for non-secret scanner/source limits.
- Provider status includes production-readiness warnings without exposing actual API keys, secrets, or access tokens.

### Stage 4 - Production Hardening

- Authentication
- Database persistence
- Redis cache
- Production-grade background scan queue
- Rate limiting
- Audit logs
- Better error handling
- Deployment setup
- Move broker/API secrets out of local properties
- Job cancellation/retry controls

## Key Product Principle

The AI agents are the brain, but data sources are the eyes.

No agent should claim live facts unless fresh data was actually collected and timestamped.

## Future Scanner Modes Decision

Agreed on 2026-06-19:

The actual build should stay focused on the Intraday MVP first.

However, the architecture should reserve space for future scanner modes:

```text
scanType
horizon
agentPipeline
resultType
evaluationType
```

Planned future scan types:

```text
INTRADAY
LONG_TERM
FUTURE_TREND
```

Example horizons:

```text
TODAY
1Y
2Y
5Y
```

Important architectural rule:

- One app and one CEO interface are fine.
- Intraday, long-term, and future-trend logic must use separate agent pipelines.
- They should not share one common scoring model blindly.
- Intraday signals should not pollute long-term recommendations.
- Long-term fundamentals should not wrongly drive same-day trading recommendations.

Recommended future structure:

```text
CEO Agent
  -> Intraday Pipeline
  -> Long-Term Pipeline
  -> Future Trend Pipeline
```

Current implementation priority:

```text
Intraday MVP only
```

Future implementation should add scan mode fields without rewriting the current intraday system.
