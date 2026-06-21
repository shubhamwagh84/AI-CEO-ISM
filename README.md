# AI CEO ISM

AI CEO ISM is a full-stack AI multi-agent intraday stock opportunity scanner for the Indian stock market.

The current MVP focuses on intraday analysis only. It uses Zerodha Kite for market data, OpenAI-compatible AI reasoning for selected agents, and a local H2 database for development persistence.

## Stack

- Frontend: React, TypeScript, Vite
- Backend: Spring Boot, Java 17
- Database: H2 file database for local development
- Market data: Zerodha Kite
- AI provider: OpenAI by default, with provider abstraction for future Claude/Gemini support
- Trading: disabled; analysis only

## Local URLs

When dev servers are running:

```text
Frontend: http://127.0.0.1:5173
Backend:  http://127.0.0.1:8090
Health:   http://127.0.0.1:8090/api/health
```

Use `127.0.0.1` if `localhost` behaves inconsistently on Windows.

## Required Local Configuration

Do not commit real API keys. The tracked `application.properties` reads sensitive values from environment variables:

```powershell
setx OPENAI_API_KEY "your-openai-key"
setx OPENAI_MODEL "gpt-4o-mini"
setx KITE_API_KEY "your-kite-api-key"
setx KITE_API_SECRET "your-kite-api-secret"
setx APP_AUTH_TOKEN_SECRET "replace-with-a-long-local-secret"
```

Restart the terminal after using `setx`.

For Zerodha developer portal setup:

```text
Redirect URL: http://localhost:8090/api/auth/zerodha/callback
Postback URL: leave blank for this MVP unless Zerodha requires one for your app type
```

## Run Backend

```powershell
cd backend
mvn.cmd spring-boot:run
```

## Run Frontend

```powershell
cd frontend
npm.cmd install
npm.cmd run dev
```

## Verify Builds

Backend:

```powershell
cd backend
mvn.cmd test
```

Frontend:

```powershell
cd frontend
npm.cmd run build
```

## Pages

```text
/login
/dashboard
/opportunities
/market
/agents
/history
/stocks/:symbol
/settings
```

## Development Login

Seeded users are stored in the local H2 database:

```text
Admin ID:     admin
Admin email:  admin@aiceo.local
Admin pass:   123456

Viewer ID:    viewer
Viewer email: viewer@aiceo.local
Viewer pass:  654321
```

Scanner APIs require a bearer token from `POST /api/auth/login`.

The browser keeps the token in `localStorage`, so the user stays logged in until clicking Logout.

## Local Database

The backend uses a local H2 file database:

```text
backend/data/ai-ceo-ism.mv.db
```

This directory is ignored by git.

Key persisted data includes:

- seeded users and passkey hashes
- latest scan result
- scan history summaries
- full historical scan result JSON for View results
- normalized scan opportunities
- normalized per-stock agent summaries
- encrypted Zerodha session token
- AI agent run audit records

## Main APIs

```text
GET  /api/health
POST /api/auth/login
GET  /api/auth/me
GET  /api/auth/zerodha/login
GET  /api/auth/zerodha/callback
POST /api/auth/zerodha/clear-session
GET  /api/agents/summary
GET  /api/ai/status
GET  /api/ai/runs
GET  /api/providers/market-data/status
GET  /api/providers/market-data/zerodha/quote?symbol=RELIANCE&exchange=NSE
GET  /api/providers/market-data/zerodha/candles?symbol=RELIANCE&exchange=NSE&interval=5m
GET  /api/providers/market-data/zerodha/instruments/status?exchange=NSE
GET  /api/providers/market-data/zerodha/instruments/sync?exchange=NSE
GET  /api/admin/users
POST /api/admin/users
POST /api/admin/users/:userId/status
POST /api/admin/users/:userId/passkey
GET  /api/stocks/list
GET  /api/stocks/history/summary
GET  /api/stocks/:symbol/history
GET  /api/stocks/:symbol/candles?interval=5m
GET  /api/market/context
POST /api/scan/intraday
GET  /api/scan/results
GET  /api/scan/history
GET  /api/scan/history/:scanId
GET  /api/scan/jobs/active
POST /api/scan/jobs/:jobId/cancel
GET  /api/stocks/:symbol/analysis
POST /api/ceo/ask
GET  /api/research/:symbol
GET  /api/news/:symbol
GET  /api/sentiment/:symbol
GET  /api/risk/:symbol
GET  /api/readiness
```

## Scanner Behavior

- Results are generated only when the user runs a scan or asks CEO.
- Natural commands like `top 10`, `top 100`, or `top 500` are parsed by the backend.
- Current max result limit is 500.
- Latest scan and scan history persist after backend restart.
- Scan history lists only the last 7 days.
- Zerodha login/callback exchanges a real request token and stores the access token encrypted in the backend database.
- Zerodha NSE instrument master can be synced locally from Settings and is used for quote and historical candle lookup.
- Market context, technical, volume, risk, news, research, social sentiment, and QA agents contribute to each opportunity.
- AI calls are budgeted and audited so provider usage can be reviewed.
- If required live data is unavailable, the scan fails clearly instead of silently returning mock opportunities.

## Important Note

This is an AI-based market analysis tool for educational and informational purposes only. It does not guarantee profit and is not financial advice. Users must make their own trading decisions.
