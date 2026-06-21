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
- News source intelligence can use configured public RSS (`public-rss`).
- Research source intelligence currently provides official NSE/BSE verification links (`official-link`) and supports configured RSS later.
- Research and News source summaries now warn when evidence is stale or only suitable as background context.
- Agent source snapshots are saved in scan JSON and normalized into `opportunity_agent_sources`.
- The `/opportunities` View popup and stock detail agent cards can show saved source snapshot links per agent.
- News/Research candidate collectors now use signal services instead of hardcoded demo stock symbols.
- Candidate source checks are capped by `app.candidates.news.max-source-checks` and `app.candidates.research.max-source-checks`.
- Official verification links are evidence, not automatic candidate promotion. A research candidate needs collected fresh/recent non-neutral signal from an approved/configured source.
- Stored official announcements can now promote research candidates when they are fresh/recent and non-neutral.
- `official_announcements` is the local MVP table for official/company announcement ingestion.
- Scan results include `discoveryAudits` for source collector transparency.
- `/opportunities` shows how many News/Research stocks were checked, promoted, capped, and which source mode was used.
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
- Research Agent
- News Agent
- Social Sentiment Agent
- Technical Analysis Agent
- Volume and Liquidity Agent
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

### Research Agent

Purpose:

- Analyze company-specific official updates.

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
- Store source links and timestamps.
- LLM reasoning may interpret collected official/source snippets, but it must not invent facts or override missing data.

### News Agent

Purpose:

- Analyze latest business, economic, sector, and company news.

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
- LLM reasoning may classify collected snippets as positive/negative/neutral and intraday-relevant/background-only.

### Social Sentiment Agent

Purpose:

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

### Volume and Liquidity Agent

Purpose:

- Confirm whether price movement has real participation.

Data needed:

- Current volume
- Average volume
- Relative volume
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
  "agent": "News Agent",
  "sourceStatus": "mock",
  "sentiment": "Positive",
  "summary": "Sample news signal used for development.",
  "lastUpdated": "2026-06-19T09:30:00+05:30"
}
```

## Suggested Scoring Weights

Version 1 should weight reliable market-data agents more heavily:

```text
Technical Score: 30%
Volume Score: 20%
Market Context Score: 15%
News Score: 10%
Research Score: 10%
Risk Score: 10%
Sentiment Score: 5%
```

QA Agent should not just add score. It should approve, reject, or mark as watch.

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
- Status: partially done.
- Public news RSS is available through `app.signals.news-rss-url-template`.
- Research returns official NSE/BSE verification links and can use `app.signals.research-rss-url-template` when an approved source exists.
- Agent source snapshot persistence is implemented.
- News/Research candidate discovery is service-backed and speed-capped instead of fixed-symbol mock selection.
- Source discovery audit is implemented on scan results and the opportunities page.
- Source discovery audit is also visible in historical scan result modals.
- Official announcement ingestion foundation is implemented with admin manual ingest, configured-feed ingest, recent lookup, and delete APIs.
- Scheduled official announcement ingestion foundation is implemented but disabled by default.
- `signal_ingestion_runs` stores official announcement ingestion audit runs with trigger type, status, checked symbols, ingested count, and error/message.
- Admin can manually trigger and inspect official announcement ingestion through the ingestion run/status APIs.
- `/settings` shows official announcement ingestion status, latest run, recent run audit rows, and a manual Run Now action for admins.
- `/settings` also lets admins manually save an official announcement and load recent announcements for a symbol.
- `/settings` shows read-only source configuration readiness without exposing raw templates or secrets.
- Stock detail Source Intelligence highlights `official-ingested` research items in a dedicated official evidence block with freshness and source link.
- `/opportunities` View popup highlights `official-ingested` agent source snapshots in a dedicated official evidence block.
- Dashboard and History saved-result modals show an `Official evidence` badge for rows whose saved agent source snapshots include `official-ingested`.
- Research Agent and Research Candidate Collector prefer stored `official-ingested` announcements before verification-only links.
- Real automated NSE/BSE filing ingestion is still pending until an approved official feed/source template is configured.
- News/Research signal services suppress irrelevant RSS items and clearly separate fresh/recent evidence from stale background context.
- Social Sentiment Agent and Social Buzz Candidate Collector are backed by an approved-source service and remain unavailable when no approved social RSS template is configured.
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
