# AI CEO ISM - High Priority Intraday Power Roadmap

## Roadmap Name

High Priority Roadmap: Institutional-Style Intraday AI Engine

## Goal

Turn AI CEO ISM from a fixed-list intraday scanner into a powerful agent-based intraday decision engine.

The target is not:

Fixed stock list -> scan -> rank

The target is:

Live full-market activity -> detect where money is moving -> agent validation -> QA rejection -> CEO-ranked intraday opportunities

## Core Principle

The system should not begin by asking "which company is good?"

It should begin by asking:

Where is liquidity, catalyst, volume shock, sector strength, order flow, options confirmation, and controllable risk today?

Only stocks that pass this first intelligence layer should receive full agent analysis.

## Target Flow

CEO Command
-> Dynamic Intraday Universe Builder
-> Liquidity Filter
-> Catalyst Filter
-> Volume Shock Filter
-> Sector Rotation Agent
-> Technical Setup Agent
-> Institutional Flow Agent
-> Options Data Agent
-> Catalyst news/research source inputs
-> Risk Agent
-> Confidence Engine
-> QA Validation
-> CEO Final Ranking
-> DB
-> UI

## Target Agent and Component List

The powerful version should keep existing agents, add new market-selection agents, and upgrade several current agents.

### Keep Existing Agents

1. CEO Agent
2. Market Context Agent
3. Technical Analysis Agent
4. Volume & Liquidity Agent
5. Risk Management Agent
6. Sector Rotation Agent
7. Institutional Flow Agent
8. Options Data Agent
9. QA / Validation Agent
10. Confidence Engine

### Add New Agents and Components

1. Dynamic Universe Agent
2. Catalyst Agent
3. Price Action Agent
4. Backtesting Agent
5. Learning Agent

### Upgrade Existing Agents

- Technical Analysis Agent becomes Advanced Technical Agent.
- Volume & Liquidity Agent consolidates volume shock, liquidity quality, and tradability into one high-weight intraday agent to avoid double-counting.
- Risk Management Agent becomes stricter and feeds stronger downgrade/rejection reasons into QA.
- Sector Rotation Agent uses stronger sector index and sector breadth data.
- Institutional Flow Agent is disabled in the active MVP and should return only after real institutional and derivatives flow data is connected.
- Options Data Agent uses real option chain data.
- Confidence Engine becomes Confidence Engine 2.0 with richer weighted signals and penalties.

### Disabled / Future Optional Agent

Social Sentiment Agent is disabled for the intraday MVP.

Reason: for Indian intraday/Nifty-style liquid stocks, social sentiment is noisy and less reliable than price, volume, liquidity, sector, institutional flow, options, official news, and announcements.

Future use is optional only for small-cap buzz or special event-driven sentiment research. It should not enter final intraday scoring unless a reliable, approved source proves value through backtesting.

Institutional Flow Agent is also disabled for the active intraday MVP. It should not run during scans, should not appear in active flow output, and should not affect final confidence until a fast reliable institutional/derivatives data provider is integrated and backtested.

### Final Target List

1. CEO Agent
2. Dynamic Universe Agent
3. Market Context Agent
4. Volume & Liquidity Agent
5. Catalyst Agent
6. Catalyst news/research source inputs
7. Sector Rotation Agent
8. Advanced Technical Agent
9. Price Action Agent
10. Institutional Flow Agent
11. Options Data Agent
12. Risk Management Agent
13. QA / Validation Agent
14. Confidence Engine
15. Backtesting Agent
16. Learning Agent

First implementation priority:

Dynamic Universe Agent -> Volume & Liquidity Agent -> Catalyst Agent

This fixes the biggest current weakness: fixed stock selection from a hand-maintained list.

## Current Weak Point

Today, when the user asks for top 3 or top 50, the system starts from a fixed liquid-stock order in code.

This is stable and useful for MVP, but it is not powerful enough for institutional-style intraday selection.

Current behavior after official-index upgrade:

- Top 3 scans at least 20 stocks.
- Top 50 scans the configured official Nifty universe size and returns the best 50 after full ranking.
- The starting list comes from official Nifty 50/100/200/500 constituent CSV sources.
- Zerodha is used after that for quote-only fast universe scoring, then candle/indicator analysis on the shortlist.
- The order is no longer fixed to a hand-maintained stock list or broad broker alphabetical order.
- Shortlisted full-stock analysis now runs with controlled parallel workers using `app.scan.full-analysis-parallelism`.
- Independent specialist agents run in parallel within each stock; QA waits for those summaries, then Confidence Engine scores, then CEO Ranking sorts all completed opportunities.
- Early News Catalyst Candidate Collector is removed from active Candidate Discovery. Candidate Discovery now creates candidates directly from the Dynamic Universe shortlist, and Catalyst Agent checks capped news only during full specialist analysis.
- Market breadth checks up to 50 liquid symbols for market mood.

High-priority improvement:

The first stock universe should start from a trusted official Nifty index universe, then be selected dynamically from today's live market behavior.

## Phase 1 - Dynamic Intraday Universe Builder

Priority: Highest

Purpose:

Replace fixed first-20/50 selection with an official Nifty index universe plus live ranked intraday activity.

Inputs:

- Official Nifty 50/100/200/500 constituent CSV
- Zerodha live quotes
- Intraday candles for shortlisted full analysis
- Previous close
- Current price
- Volume
- Average volume
- Relative volume
- Intraday high and low
- Price change percent
- Gap up or gap down
- Sector
- F&O eligibility when available

Selection logic:

- Start from the configured official Nifty universe size: 50, 100, 200, or 500.
- Fetch live quote data safely with throttling.
- Calculate quote-only pre-agent scores.
- Promote stocks with strong activity into a full-analysis shortlist.
- Reject low-liquidity and stale-data stocks early.
- Full-analysis shortlist size is `max(user requested count * 2, 25)`, capped at `80`.
- Fetch candles and calculate indicators only after the shortlist is selected.
- Independent specialist agents run in parallel on each shortlisted candidate; QA runs after specialist summaries are available.

Output:

Dynamic candidate shortlist for full agent analysis.

Example:

User asks top 3.

System should not blindly scan first 20 fixed stocks.

It should scan the configured official Nifty universe, find the best active candidates, then run full agents on the strongest subset and return top 3.

## Phase 2 - Liquidity and Tradability Filter

Priority: Very High

Purpose:

Avoid stocks where entry and exit are difficult.

Checks:

- Traded value
- Current volume
- Relative volume
- Bid/ask spread when market depth is available
- F&O availability
- Large-cap or liquid mid-cap classification
- Minimum price and volume thresholds

Rules:

- Reject illiquid stocks before full agent analysis.
- Penalize stocks with weak volume confirmation.
- Prefer names where execution quality is better.

Output:

Liquidity score and tradability verdict:

- Excellent
- Good
- Acceptable
- Weak
- Reject

## Phase 3 - Catalyst Detection Layer

Priority: Very High

Purpose:

Find why the stock may move today.

Sources:

- Corporate announcements
- Results
- Board meetings
- Order wins
- Regulatory updates
- Brokerage upgrades or downgrades
- Sector news
- Market-wide trigger
- Gap up or gap down events

Agents involved:

- Catalyst news source input
- Catalyst research source input
- Catalyst Agent

Rules:

- AI may summarize verified news or filings.
- AI must not invent news, prices, filings, or events.
- Catalyst source and timestamp must be shown in UI.
- Stale news should not increase confidence.

Output:

Catalyst score:

- Strong positive
- Positive
- Neutral
- Negative
- Strong negative
- No catalyst

## Phase 4 - Volume Shock and Price Action Engine

Priority: Very High

Purpose:

Detect unusual participation before full ranking.

Checks:

- Relative volume
- Price movement percent
- Intraday range
- Gap hold or gap failure
- Breakout above opening range
- Breakdown below opening range
- Price versus VWAP
- Price versus previous day high/low
- Candle strength

Output:

Activity score and setup type:

- Volume breakout
- ORB breakout
- VWAP reclaim
- VWAP rejection
- Gap continuation
- Gap fade
- Range expansion
- Avoid overextended move

## Phase 5 - Sector Rotation Intelligence

Priority: High

Purpose:

Trade with the strongest sector flow, not against it.

Checks:

- Strongest sectors of the day
- Weakest sectors of the day
- Stock move versus sector
- Stock move versus NIFTY
- Sector breadth
- Sector-wide buying or selling pressure

Rules:

- If stock is bullish and sector is strong, confidence increases.
- If stock is bullish but sector is weak, QA should be cautious.
- If stock is bearish and sector is weak, SELL confidence can increase.

Output:

Sector alignment score:

- Strong tailwind
- Tailwind
- Neutral
- Headwind
- Strong headwind

## Phase 6 - Advanced Technical Agent

Priority: High

Purpose:

Improve technical validation beyond the current basic indicators.

Indicators:

- VWAP
- EMA 9 and EMA 20
- RSI
- Opening Range Breakout
- Supertrend
- MACD
- Support and resistance
- Previous day high and low
- Gap up and gap down
- VWAP retest
- RSI divergence
- Candlestick patterns
- Higher high and lower low structure
- Trend strength score

Output:

Technical setup verdict:

- Strong BUY
- BUY
- WATCH
- SELL
- Strong SELL
- AVOID

## Phase 7 - Institutional Flow Agent

Priority: Future / paused for active MVP

Current status:

- Disabled by default with `app.agents.institutional-flow.enabled=false`.
- Not part of active scan execution.
- Not part of active Confidence Engine scoring.
- Kept as future scope only.

Purpose:

Detect big-money activity.

Checks:

- FII activity
- DII activity
- Bulk deals
- Block deals
- Delivery percent
- Futures open interest change
- Long buildup
- Short buildup
- Short covering
- Long unwinding

Example:

BUY support:

- Price up
- OI up
- Long buildup detected
- Delivery participation strong

Important rule:

This agent must use real or configured verified data only. If data is missing, it must say unavailable and apply no uplift.

## Phase 8 - Options Data Agent

Priority: High

Purpose:

Use options chain intelligence for F&O stocks.

Checks:

- Put Call Ratio
- Max pain
- Call writing
- Put writing
- Open interest change
- Support from put writing
- Resistance from call writing
- Unusual options activity

Rules:

- Apply only to F&O stocks.
- Non-F&O stocks should be marked not applicable.
- Missing options data should not be guessed by AI.

Output:

Options confirmation:

- Bullish support
- Bearish resistance
- Neutral
- Conflict
- Not applicable
- Unavailable

## Phase 9 - Risk and QA Rejection Engine

Priority: Very High

Purpose:

Protect the system from showing risky or low-quality recommendations.

Reject or downgrade if:

- Live price data is stale
- Volume confirmation is weak
- Price is too far from VWAP
- RSI is overextended
- Intraday range is too wide
- Risk-reward is poor
- Liquidity is weak
- Sector conflicts with direction
- Options data conflicts with direction
- Institutional data conflicts with direction
- News is stale or unclear
- Stop loss is too wide

Output:

QA status:

- Approved
- Needs Watch
- Downgraded
- Rejected

## Phase 10 - Confidence Engine 2.0

Priority: High

Purpose:

Make final ranking more scientific.

Inputs:

- Liquidity score
- Activity score
- Technical score
- Volume score
- Risk score
- News score
- Research score
- Catalyst score
- Sector score
- Institutional score
- Options score
- Market context score
- QA score

Output:

- Numeric confidence score
- Confidence band
- Main confidence drivers
- Main confidence penalties
- Reason for rank

Bands:

- Very High
- High
- Medium
- Low
- Avoid

## Phase 11 - Backtesting and Outcome Tracking

Priority: High

Purpose:

Measure if recommendations actually worked.

Track after:

- 5 minutes
- 15 minutes
- 30 minutes
- 1 hour
- End of day

Track:

- Entry price
- Target price
- Stop loss
- Highest price after recommendation
- Lowest price after recommendation
- Profit/loss percent
- Whether BUY/SELL/WATCH was correct
- Agent-wise contribution

Output:

Performance report per scan and per agent.

## Phase 12 - Learning Loop

Priority: Medium-High

Purpose:

Improve future confidence from past outcomes.

Improvements:

- Increase weight of agents that predicted well.
- Reduce weight of weak agents.
- Learn which setups work in bullish, bearish, or volatile markets.
- Learn best time windows for intraday recommendations.
- Learn sector-specific behavior.
- Compare today's setup with past similar setups.

Important rule:

Learning should adjust scoring weights and confidence. It should not invent market data.

## Phase 13 - UI Explainability Upgrade

Priority: Medium-High

Purpose:

Make each recommendation understandable and trustable.

UI should show:

- Final action
- Confidence score
- Confidence band
- Entry price
- Target price
- Stop loss
- Expected holding time
- Why this stock is ranked
- Why QA approved or downgraded
- Agent-wise score
- Agent-wise evidence
- Source links
- Freshness status
- Main risks
- Missing data warnings

## Data Priority

Most important data sources to add or strengthen:

1. Live quotes
2. Intraday candles
3. Traded value
4. Market depth
5. Sector index data
6. Options chain
7. Futures OI
8. Bulk and block deals
9. Delivery percentage
10. FII/DII activity
11. Corporate announcements
12. Reliable news
13. Historical intraday outcomes

## Provider Strategy

Do not lock the system to one broker.

Target provider design:

- Zerodha provider
- Dhan provider
- Upstox provider
- Future paid data provider

Recommended approach:

- Keep Zerodha working.
- Add Dhan as second provider because it can support stronger options, market feed, market depth, and data APIs.
- Keep provider interface clean so switching is easy.
- Use broker APIs for account/order/data where useful.
- Use paid market data later for higher reliability and speed.

## High Priority Build Order

1. Dynamic Intraday Universe Builder
2. Liquidity and tradability scoring
3. Volume shock and price action scoring
4. Sector rotation scoring upgrade
5. Advanced Technical Agent indicators
6. QA rejection and downgrade rules upgrade
7. Confidence Engine 2.0
8. Real Options Data integration
9. Real Institutional Flow integration
10. Backtesting tracker
11. Learning loop
12. UI explainability upgrade
13. Multi-provider market data support

## Success Definition

The project becomes stronger when:

- It no longer depends on a fixed first-20/50 stock list.
- It identifies active stocks from live market behavior.
- Every recommendation has real evidence.
- AI explains evidence but does not invent facts.
- QA rejects weak trades.
- Confidence score is based on multiple independent signals.
- Past recommendation performance is tracked.
- The system learns from outcomes over time.

## Final Vision

AI CEO ISM should become an intraday decision engine that behaves like a disciplined trading desk:

Find where money is moving today.
Validate the move from multiple independent angles.
Reject weak setups.
Rank only the strongest opportunities.
Explain every decision clearly.
Learn from every result.

## Implementation Notes

### 2026-06-23 - Dynamic Universe Foundation Started

Implemented the first foundation of the Dynamic Universe Agent.

Current behavior after this update:

- The scanner can load a broader live pool before candidate discovery.
- It scores stocks using live intraday snapshot data:
  - relative volume
  - price move versus previous close
  - intraday range
  - price versus VWAP
  - EMA 9 versus EMA 20
  - current candle volume
- It selects the highest-activity names for full agent analysis.
- It falls back to official index order if live scoring is disabled or unavailable.
- The latest scan orchestration now includes Dynamic Universe Agent.
- The Agents page can show Dynamic Universe Agent status from the latest scan orchestration.

New configuration:

```properties
app.dynamic-universe.enabled=true
app.dynamic-universe.pool-size=100
```

Next implementation target:

Volume & Liquidity Agent should remain the single scored component for volume shock, liquidity quality, and tradability to avoid double-counting the same participation signal.

### 2026-06-23 - Liquidity and Volume Shock Foundation Added

Implemented the next high-priority split after Dynamic Universe.

Current behavior after this update:

- Liquidity scoring was added to judge whether a stock is tradable enough for intraday execution.
- It checks:
  - current volume
  - average volume
  - relative volume
  - current price
  - weak liquidity warnings
- Volume shock scoring was added to judge unusual participation separately from normal activity.
- It checks:
  - relative volume
  - price move versus previous close
  - intraday range
  - current volume
  - overextension warnings
- Confidence Engine now gives direct weight to:
  - consolidated Volume & Liquidity Agent
- Agents page can show the consolidated agent after scans are persisted.

Reason:

Liquidity answers "can we trade this cleanly?"

Volume shock answers "is unusual participation happening right now?"

These are different internal questions, but they now produce one external scored agent so final confidence does not double-count the same participation signal.

### 2026-06-23 - Catalyst Agent Foundation Added

Implemented the first Catalyst Agent foundation.

Current behavior after this update:

- Catalyst Agent now creates a separate reason-for-move signal.
- It combines:
  - candidate discovery sources
  - candidate reasons
  - news source input
  - research source input
  - relative volume
  - price move versus previous close
  - opening gap versus previous close
- It does not invent news, filings, prices, or events.
- If no verified news/research source is attached, it clearly says the catalyst is mainly live market behavior.
- Confidence Engine now includes Catalyst Agent as a weighted input.
- Agents page can show Catalyst Agent after scans are persisted.

Reason:

Dynamic Universe tells us where activity is happening.

Volume & Liquidity tells us whether it is tradable and whether unusual participation is present.

Volume Shock tells us whether unusual participation is active.

Catalyst Agent tells us why the move may be happening and whether the reason is source-backed or only market-derived.

### 2026-06-23 - Sector Rotation Agent Scoring Upgraded

Improved Sector Rotation Agent from a simple leader/laggard check into a stronger directional scoring signal.

Current behavior after this update:

- Sector matching now works when market context contains movement text such as `IT +2.4%`.
- Sector Rotation Agent now extracts sector move percentage from leader/laggard text.
- It produces clearer signals:
  - Strong Tailwind
  - Tailwind
  - Sector Watch
  - Headwind
  - Strong Headwind
  - Neutral
- It adds market breadth evidence:
  - advances
  - declines
  - unchanged
- It warns when:
  - BUY setup conflicts with a weak sector
  - SELL setup conflicts with a strong sector
  - sector is leading but the stock is not participating
  - sector is weak but the stock has not broken down
- QA now treats sector headwind as a conflict signal.

Reason:

Sector strength should help the CEO avoid trading against the day’s broader money flow.

### 2026-06-23 - Advanced Technical Agent Foundation Added

Upgraded the existing Technical Analysis Agent while keeping the same agent name for UI and history compatibility.

Current behavior after this update:

- Technical Analysis Agent now evaluates:
  - price versus VWAP
  - distance from VWAP
  - EMA9 versus EMA20
  - EMA spread
  - current price versus EMA9
  - RSI state
  - price move versus previous close
  - opening gap
  - intraday range
- It now produces clearer technical signals:
  - Strong BUY Setup
  - BUY Setup
  - Strong SELL Setup
  - SELL Setup
  - Watch Setup
  - Overextended
  - Mixed Technicals
- It warns when:
  - RSI is overextended
  - price is too far from VWAP
  - intraday range is wide
  - BUY price is below EMA9
  - SELL price is above EMA9
- This is the safe first foundation before adding indicators that require deeper candle history such as ORB, MACD, Supertrend, support/resistance, and candlestick patterns.

Reason:

The system should not treat all BUY or SELL outputs equally. Technical quality must explain whether the setup is clean, mixed, or already overextended.

### 2026-06-23 - QA Rejection and Downgrade Rules Upgraded

Improved QA / Validation Agent so it now uses the stronger specialist-agent outputs.

Current behavior after this update:

- QA now checks:
  - Volume & Liquidity Agent
  - Catalyst Agent
  - Sector Rotation Agent
  - Technical Analysis Agent
  - Institutional Flow Agent
  - Options Data Agent
  - live market data status
  - VWAP distance
  - intraday range
  - RSI overextension
  - base technical, volume, and risk scores
- QA can now reject when:
  - live data is missing
  - risk score is too low
  - liquidity is weak or rejected
  - catalyst is negative
  - intraday range is extremely wide
  - RSI is severely overextended
  - base action is AVOID
- QA can now downgrade BUY/SELL to WATCH when:
  - no volume shock confirms the move
  - technicals are mixed
  - technical setup is overextended
  - sector headwind exists
  - catalyst is unclear and volume is not strong enough
  - price is far from VWAP
  - intraday range is wide
- AI QA can still explain the result, but deterministic guardrails remain stricter and cannot be overridden upward.

Reason:

QA should protect the user from weak trades, not only summarize agent outputs. Strong specialist agents are useful only if QA uses their warnings before final ranking.

### 2026-06-23 - Confidence Engine 2.0 Foundation Added

Improved Confidence Engine from simple weighted sorting into a clearer scoring explanation layer.

Current behavior after this update:

- Confidence Engine now calculates and shows:
  - weighted agent score
  - blended base score
  - QA adjustment
  - missing-data penalty
  - weak-signal penalty
  - QA cap reason
  - top confidence drivers
  - top confidence penalties
  - per-agent weighted contributions
- It applies extra penalties for weak specialist signals:
  - weak or rejected Volume & Liquidity signal
  - mixed or overextended technicals
  - sector headwind/conflict
  - negative or unclear catalyst
- QA status still controls final caps:
  - Rejected caps confidence at 44
  - Needs Watch caps confidence at 68
  - Approved has no QA cap
- UI can already show the richer evidence because Confidence Engine output is stored as normal agent evidence.

Reason:

The user should understand not only the final confidence number, but also what increased it, what reduced it, and why QA capped it.

### 2026-06-23 - Backtesting Tracker Foundation Added

Implemented the first backtesting foundation.

Current behavior after this update:

- Every saved scan now creates pending backtest tracker rows for each opportunity.
- The tracker stores the original recommendation snapshot:
  - scan id
  - symbol
  - action
  - recommendation rank
  - recommended time
  - entry price
  - target 1
  - target 2
  - stop loss
  - recommendation price
  - confidence
  - QA status
- It creates pending checkpoints for:
  - 5 minutes
  - 15 minutes
  - 30 minutes
  - 1 hour
  - end of day
- It stores placeholders for:
  - highest price
  - lowest price
  - max favorable move
  - max adverse move
  - final outcome
- Added API endpoints:
  - `GET /api/backtests`
  - `GET /api/backtests/scan/{scanId}`

What is intentionally not done yet:

- The scheduled updater that fills checkpoint prices is not implemented yet.
- This avoids making fake outcomes. Backtest rows stay pending until real market prices update them.

Reason:

The system now has a durable place to measure whether recommendations worked. This is required before the Learning Agent can adjust scoring weights from real outcomes.

### 2026-06-23 - Backtest Checkpoint Updater Added

Implemented the first real backtest updater.

Current behavior after this update:

- A scheduled updater checks due pending backtest rows every 60 seconds by default.
- It updates checkpoints only when their time window is due:
  - 5 minutes
  - 15 minutes
  - 30 minutes
  - 1 hour
  - end of day after 3:30 PM
- It uses `MarketDataProvider.intradaySnapshot(symbol)` for real market price data.
- It updates:
  - checkpoint status
  - checkpoint price
  - checkpoint return percent
  - checked time
  - highest price
  - lowest price
  - max favorable percent
  - max adverse percent
  - outcome
- It keeps rows pending if live market data is unavailable.
- It stores the last update error in `last_error` instead of inventing an outcome.
- Added manual updater endpoint:
  - `POST /api/backtests/update-due`
- Added a startup schema guard so existing databases receive the new `last_error` column safely.

Important:

This is still measurement-only. It does not place trades, modify recommendations, or learn weights yet.

Reason:

Backtesting must be based on real later prices. If live prices are unavailable, the system should preserve pending status instead of pretending the recommendation succeeded or failed.

### 2026-06-24 - Open Position Monitoring Added

Added a post-entry monitoring layer so a user can open a BUY or SELL position from an opportunity and keep tracking it after entry.

Current behavior:

- The Opportunities page can hand a selected stock into an Open Position flow.
- The app stores the executed side, entry price, targets, and stop-loss as a tracked position.
- A scheduler rechecks active positions every few minutes.
- The review engine uses live snapshot data plus market context, liquidity, volume shock, technical, and risk signals.
- The Open Positions page shows the latest suggestion:
  - HOLD
  - BOOK PROFIT
  - TRAIL STOP
  - EXIT
  - CUT LOSS
- Once the user closes the position, the periodic review stops.

Reason:

This turns the app into a trade companion, not only a discovery tool. Users can manage a live intraday position after entering it from the AI recommendation.

### 2026-06-27 - Open Position Review Optimization

Improved `/positions` review speed while keeping candle-based technical review.

Current behavior after this update:

- `Refresh` still only reloads saved DB rows.
- `Check now` and scheduled review still perform live Zerodha-backed review.
- Open position review prepares all open position symbols in one batch before reviewing.
- Market context is fetched once per review batch instead of once per position.
- Each position still runs candle-based stock review for technical, volume, liquidity, and risk evidence.
- Position reviews run with controlled workers using `app.positions.review-parallelism`, default `3`.
- This is faster for multiple open positions while remaining conservative with Zerodha rate limits.

### 2026-06-27 - Manual Position Entry Added

Added manual position creation from the `/positions` page.

Current behavior after this update:

- User can click `Add Position` from `/positions`.
- User can search by company name or stock symbol.
- Search uses the local Zerodha instrument master and returns exact NSE/BSE tradingsymbols.
- User selects BUY or SELL, entry price, quantity, and optional targets/stop-loss.
- If targets or stop-loss are blank, backend creates simple defaults from the entry price.
- Manual positions do not need a scan id.
- Once added, the position joins the same scheduled review and `Check now` flow as opportunity-created positions.

Reason:

Users may already hold an intraday stock outside the latest CEO scan. This lets the app monitor that stock with the same live review engine.
