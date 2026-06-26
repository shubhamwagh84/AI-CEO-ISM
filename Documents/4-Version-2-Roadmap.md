# AI CEO ISM - Version 2 Roadmap

Date: 2026-06-22

## Version 2 Goal

Version 2 will make the current intraday engine smarter, more accurate, more explainable, and more measurable without disturbing the stable Version 1 flow.

Version 1 remains stable:

```text
CEO -> Candidate Discovery -> Specialist Agents -> QA -> Ranking -> DB -> UI
```

Version 2 improves each layer step by step while keeping the product intraday-first.

## Version 1 Baseline

Current practical components:

```text
1 CEO layer
6 Candidate Discovery collectors
8 Specialist Intraday Agents
```

Current specialist agents:

```text
Market Context Agent
Technical Analysis Agent
Volume and Liquidity Agent
Risk Management Agent
Research Agent
News Agent
Social Sentiment Agent
QA / Validation Agent
```

Current strengths:

- Zerodha live quotes and candles for local MVP market data.
- Broad Candidate Discovery Layer.
- Source-backed research/news/official-announcement foundation.
- AI-assisted CEO command parsing, News reasoning, Research reasoning, and QA validation.
- Saved scan history, agent explanations, source snapshots, and Source Discovery Audit.
- Settings foundation for safe non-secret values.

Current limits to improve:

- Technical analysis is still basic.
- Confidence scoring is still simple.
- Social source remains unavailable unless an approved source is configured.
- Options, institutional flow, market depth, and backtesting are not implemented.
- Production hardening is partial.

## Version 2 Final Architecture

Target Version 2 flow:

```text
CEO Command Interpreter
-> Market Context
-> Stock Universe
-> Candidate Discovery
-> Specialist Agents
-> Institutional Flow Agent
-> Sector Rotation Agent
-> Options Data Agent
-> Confidence Engine
-> QA Validation
-> CEO Ranking
-> Backtesting Tracker
-> Learning Loop
-> DB
-> UI
```

## Version 2 New Components

```text
Institutional Flow Agent
Sector Rotation Agent
Options Data Agent
Confidence Engine
Backtesting Engine
Learning Loop
Prompt Versioning System
Advanced UI Explainability
Production Operations Layer
```

Target practical component count:

```text
1 CEO Layer
6 Candidate Collectors
11 Specialist Agents
1 Confidence Engine
1 Backtesting Engine
1 Learning Loop
1 Production Operations Layer
```

Total target: 22 working components.

## Phase 1 - Stability, Measurement, and Confidence

Goal:

- Make recommendations more consistent, measurable, and safer before adding heavy new data sources.

Deliverables:

- Confidence Engine.
- Stronger QA rules.
- Backtesting tracker.
- Agent performance tracking.
- Better scan outcome storage.

Confidence Engine inputs:

```text
Technical score
Volume score
Risk score
News score
Research score
Sector score
Institutional score
Options score
QA score
Market context score
Source freshness score
Missing-data penalty
```

Confidence output:

```text
Very High
High
Medium
Low
Avoid
```

Backtesting tracking windows:

```text
5 minutes
15 minutes
30 minutes
1 hour
End of day
```

Backtesting fields:

```text
Entry price
Target price
Stop loss
Highest price after recommendation
Lowest price after recommendation
Whether BUY / SELL / WATCH was correct
Profit/loss percentage
Agent-wise contribution
QA decision impact
```

QA V2 rules:

- Reject trade if live price data is stale.
- Reject trade if volume confirmation is weak.
- Downgrade BUY to WATCH if market risk is high.
- Downgrade SELL to WATCH if sector is strong.
- Avoid overextended RSI stocks.
- Avoid very wide intraday ranges.
- Avoid low-liquidity stocks.
- Add confidence penalty for missing data.
- Add source freshness penalty for stale news/research evidence.

Success criteria:

- Every opportunity has a final confidence band and transparent score breakdown.
- Every recommendation can be evaluated after the scan.
- Backtesting can show which agent helped or hurt the recommendation.

## Phase 2 - Advanced Technical Analysis

Goal:

- Make Technical Analysis Agent more powerful for intraday setups.

New indicators:

```text
Opening Range Breakout, ORB
Supertrend
MACD
Support and resistance
Previous day high/low breakout
Gap up/gap down analysis
VWAP retest
RSI divergence
Candlestick patterns
Market structure: higher high / lower low
Trend strength score
```

Implementation notes:

- Keep calculations deterministic and auditable.
- Store indicator snapshots per scan for future backtesting.
- Do not let AI invent indicator values.

Success criteria:

- Technical Agent can explain not only VWAP/EMA/RSI, but also setup type, breakout quality, trend strength, and invalidation level.

## Phase 3 - Sector Rotation Agent

Goal:

- Add a dedicated sector analysis agent.

Checks:

```text
Strongest sectors of the day
Weakest sectors of the day
Sector index trend
Stock performance vs sector
Stock performance vs Nifty
Sector-wide buying or selling pressure
```

Decision impact:

- Strong sector increases BUY confidence.
- Weak sector reduces BUY confidence.
- Strong sector can downgrade SELL to WATCH.
- Weak sector can support SELL confidence.

Success criteria:

- Each opportunity explains whether sector alignment supports or conflicts with the trade idea.

## Phase 4 - Better Live Data Sources

Goal:

- Reduce dependency on weak or delayed public data.

Sources to add or improve:

```text
Paid market data feed
Broker-grade Zerodha/Kite data handling
NSE/BSE announcements
Corporate filings
Live news feed
Sector index movement
Options chain data
Market depth data
Bulk deal and block deal data
FII/DII activity data
Approved social/public sentiment source
```

Carry-over from Version 1 roadmap:

- Runtime provider switching in Settings.
- Scan universe setting: Nifty 50, Nifty 500, All NSE.
- Better provider rate-limit governance.
- Better official/news source templates if approved paid feeds are selected.
- Social sentiment source configuration.

Success criteria:

- Live source status clearly shows `live`, `stale`, or `unavailable`.
- No agent claims live facts without source links and timestamps.
- Paid/news sources are backend-only and never expose secrets to frontend.

## Phase 5 - Institutional Flow Agent

Goal:

- Detect big-money or institutional activity.

Checks:

```text
Delivery percentage
Bulk deals
Block deals
FII/DII trend
Futures open interest
Long buildup
Short buildup
Short covering
Long unwinding
```

Success criteria:

- The agent explains whether large traders or institutions appear to support the move.
- Institutional score becomes an input to the Confidence Engine.

## Phase 6 - Options Data Agent

Goal:

- Add options intelligence for F&O stocks.

Checks:

```text
Option chain
Put Call Ratio, PCR
Max pain
Call writing
Put writing
Open interest change
Support and resistance from options data
Unusual options activity
```

Success criteria:

- F&O opportunities include options-derived support/resistance and sentiment.
- Non-F&O stocks show clear `unavailable` or `not applicable` status.

## Phase 7 - Better AI Agents

Goal:

- Improve AI reasoning without making calculations unreliable.

Deliverables:

```text
Better prompts
Prompt versioning
Agent-specific prompt templates
Prompt/version audit persistence
AI confidence calibration
AI explanation quality improvement
AI memory from previous scans
AI comparison with past similar setups
AI-based news/research summarization
AI-assisted final CEO narrative after ranking
Claude/Gemini provider implementations later
AI retry/backoff rules
Per-scan AI cost controls
```

Important rule:

```text
AI explains and reasons over evidence.
AI does not invent prices, news, filings, indicators, or source facts.
```

Success criteria:

- Every AI output stores provider, model, prompt version, input summary, output summary, and status.
- AI output can be disabled without breaking deterministic scan behavior.

## Phase 8 - Learning Loop

Goal:

- Use historical outcomes to improve future recommendations.

Improvements:

```text
Adjust scoring weights automatically
Reduce weight of weak agents
Increase weight of strong agents
Learn which indicators work best in different market conditions
Learn which sectors respond better to news
Learn best time window for intraday recommendations
Compare current setup with past similar setups
```

Guardrails:

- Start with recommendations only, not automatic live trading.
- Show what changed and why.
- Keep manual override and rollback for scoring weights.

Success criteria:

- System reports agent accuracy and outcome contribution over time.
- Future confidence improves based on measured historical performance.

## Phase 9 - Better UI and Explainability

Goal:

- Help the user understand why a stock is selected and why it ranks where it ranks.

UI improvements:

```text
Final action: BUY / SELL / WATCH / AVOID
Confidence band and numeric score
Agent-wise score
Confidence contribution by agent
Reason for recommendation
Risk warning
Source links
Freshness status
Entry price
Target price
Stop loss
Expected holding time
Why this stock is ranked in top N
Why QA approved, downgraded, or rejected it
Backtest outcome after scan
Similar historical setups
```

Success criteria:

- User can open any opportunity and understand the full evidence path from candidate discovery to final CEO ranking.

## Phase 10 - Production Hardening

Goal:

- Make Version 2 reliable beyond local development.

Carry-over from current roadmap:

```text
PostgreSQL production database
Redis caching
Production-grade background queue
Rate limiting
Error logging
Health checks
Stronger role-based access
Deployment config
Backup/export options
Improved passkey security rules
Zerodha token security
Job cancellation and retry controls
Secret manager or environment-only production config
Monitoring and alerting
```

Success criteria:

- Long scans are queued, cancellable, retryable, and observable.
- API limits are respected.
- Failures are visible and recoverable.
- Secrets are not stored in frontend, git, or unsafe local config.

## Version 2 Priority Order

### Priority 1 - Stability and Accuracy

- Confidence Engine.
- Better QA rules.
- Backtesting tracker.
- Sector Rotation Agent.

### Priority 2 - Advanced Market Intelligence

- Advanced Technical Analysis.
- Institutional Flow Agent.
- Options Data Agent.
- Market depth.
- Better live feeds.

### Priority 3 - AI Improvement

- Better prompts.
- Prompt versioning.
- AI confidence calibration.
- AI memory from past scans.
- AI-assisted final CEO narrative.

### Priority 4 - Learning System

- Historical outcome tracking.
- Weight adjustment.
- Agent performance scoring.
- Auto-improvement from past scans.

### Priority 5 - Production Operations

- PostgreSQL.
- Redis/background queue.
- Rate limiting.
- Monitoring.
- Deployment and backup.

## Out of Scope for Version 2

- Automatic real-money trading.
- Public signup flow.
- Mixing intraday, long-term, and future-trend scoring into one model.
- Letting AI create facts without collected source data.

## Future Mode Reservation

Version 2 remains intraday-first.

Future modes should be separate pipelines:

```text
INTRADAY
LONG_TERM
FUTURE_TREND
```

Reserved fields remain:

```text
scanType
horizon
agentPipeline
resultType
evaluationType
```

## Version 2 Summary

Version 2 should not rebuild the full system.

It should strengthen the existing stable intraday engine step by step:

- Better data.
- Better technical indicators.
- Institutional activity.
- Sector strength.
- Options intelligence.
- Stronger confidence scoring.
- Backtesting.
- Learning loop.
- Better explainability.
- Production reliability.

This will make AI CEO ISM stronger, safer, and more useful for intraday stock opportunity discovery.
