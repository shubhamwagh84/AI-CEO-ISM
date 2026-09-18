# Intraday System Workflow And Scoring

This document explains the current intraday algorithm as implemented in the project after the direction-aware BUY/SELL upgrade.

It is written for study and future improvement. It is not financial advice and it does not guarantee profit.

---

## 1. Current Goal

The system is focused on intraday stock opportunity discovery.

User chooses a scan setup, then the backend:

1. Builds the stock universe.
2. Fetches live Zerodha market data.
3. Shortlists active stocks using direction-aware BUY/SELL pressure.
4. Runs specialist agents.
5. Runs QA validation.
6. Calculates final confidence.
7. Ranks results.
8. Stores the scan.
9. Shows results in the UI.

High-level flow:

```text
UI Scan Request / CEO Command
-> Market Context
-> Universe Build
-> Direction-Aware Dynamic Universe
-> Candidate Discovery
-> Full Agent Analysis
-> QA Validation
-> Confidence Engine
-> CEO Ranking
-> DB
-> Opportunities UI
```

Main improvement:

The system now calculates BUY pressure and SELL pressure separately. A falling stock is no longer automatically treated only as risk. If downside movement is clean, it can become a SELL opportunity.

---

## 2. Scan Request

The scan can come from the UI or command text.

The request can include:

- scan universe: Nifty 50, 100, 200, or 500
- top result count: top 5, top 10, top 50, etc.
- custom symbols: RELIANCE,TCS,INFY
- include Nifty universe
- include latest bulk deal symbols
- include latest block deal symbols

If custom symbols are entered:

- the backend resolves only those symbols
- Dynamic Universe shortlist is skipped
- those symbols go directly to full agent analysis

If no custom symbols are entered:

- the backend builds a merged universe from selected sources
- duplicates are removed
- Dynamic Universe chooses the strongest candidates for full analysis

Example:

```text
Scan universe: Nifty 500
Include bulk deals: yes
Include block deals: yes
Top results: 50
```

Backend universe:

```text
Nifty 500 + latest bulk deal symbols + latest block deal symbols
```

Then symbols are deduped before quote/candle analysis.

---

## 3. CEO Command Interpreter

Role:

Convert user text into scan intent.

Examples:

```text
give me top 5 intraday stocks today -> result limit 5
give me top 50 intraday stocks today -> result limit 50
```

The interpreter does not pick stocks. It only normalizes the command and extracts the requested result count.

---

## 4. Market Context

Role:

Understand the broad market once per scan.

It checks:

- Nifty movement
- Bank Nifty movement
- market bias
- risk environment
- preferred side
- market breadth
- leading sectors
- lagging sectors

Important:

Market Context is created once per scan and shared with every stock.

Preferred side:

- strong market -> Buy preference
- weak market -> Sell preference
- mixed market -> neutral/medium

The base decision now treats both directions fairly:

- preferred side Buy + BUY setup gets support
- preferred side Sell + SELL setup gets support

---

## 5. Stock Universe Build

Role:

Create the raw list of stocks before the system shortlists candidates.

Current sources:

- official Nifty universe
- latest bulk deal symbols
- latest block deal symbols
- custom symbols

Official Nifty source:

The official Nifty CSV is fetched and cached for the current day. Same-day cache avoids repeatedly downloading the same constituent list.

Bulk and block deals:

The user can upload the latest JSON manually. The backend extracts unique symbols and stores only the latest uploaded list.

Invalid symbols:

The resolver tries to map symbols through Zerodha NSE/BSE instruments. If a symbol is not found, it is skipped and shown in the universe audit.

---

## 6. Dynamic Intraday Universe

Role:

From a large universe, choose the best stocks for full agent analysis.

The system does not run full specialist agents on all 500 stocks. It first uses fast live snapshots to choose the most active names.

Current shortlist size rule:

```text
full analysis size = max(user requested count * 2, 25)
maximum full analysis size = 80
```

Examples:

```text
top 5   -> full analysis shortlist 25
top 10  -> full analysis shortlist 25
top 50  -> full analysis shortlist 80
top 100 -> full analysis shortlist 80
```

Fast snapshot inputs:

- current price
- previous close
- high
- low
- VWAP
- EMA9
- EMA20
- volume
- relative volume

### 6.1 BUY Activity Score

BUY score rewards:

- price-volume confirmation
- clean upward direction
- relative volume support
- distance above VWAP
- price above VWAP
- EMA9 above EMA20
- price above previous close
- price above EMA9
- liquidity
- range discipline

BUY trend score:

```text
price > VWAP           -> +10
EMA9 > EMA20           -> +10
price move >= +0.5%    -> +5
price > EMA9           -> +5
```

### 6.2 SELL Activity Score

SELL score rewards:

- price-volume confirmation
- clean downward direction
- relative volume support
- distance below VWAP
- price below VWAP
- EMA9 below EMA20
- price below previous close
- price below EMA9
- liquidity
- range discipline

SELL trend score:

```text
price < VWAP           -> +10
EMA9 < EMA20           -> +10
price move <= -0.5%    -> +5
price < EMA9           -> +5
```

### 6.3 Shared Dynamic Score Parts

The old formula scored volume, price move, and range separately. That allowed noisy high-volume stocks to enter the top shortlist.

The new formula connects price movement with volume and penalizes excessive range.

Dynamic side score:

```text
Dynamic Score =
price volume confirmation score
+ direction trend score
+ relative volume score
+ VWAP distance score
+ liquidity score
- range penalty
```

### 6.4 Price Volume Confirmation Score

This is the most important fast-filter signal. It is high only when both relative volume and directional price movement are meaningful.

```text
rawConfirmation = relativeVolume * abs(priceMovePercent)

rawConfirmation >= 6.0 -> 35
rawConfirmation >= 4.0 -> 28
rawConfirmation >= 2.5 -> 20
rawConfirmation >= 1.5 -> 13
rawConfirmation >= 0.8 -> 7
otherwise              -> 2
```

Examples:

```text
relative volume 4.0x and move 0.3% -> raw 1.2 -> score 7
relative volume 1.5x and move 2.1% -> raw 3.15 -> score 20
relative volume 2.2x and move 3.5% -> raw 7.7 -> score 35
```

### 6.5 Relative Volume Score

Volume is now a supporting score. It no longer dominates the shortlist by itself.

```text
relativeVolume >= 3.0 -> 20
relativeVolume >= 2.0 -> 15
relativeVolume >= 1.5 -> 10
relativeVolume >= 1.2 -> 6
otherwise             -> 2
```

### 6.6 VWAP Distance Score

For BUY:

```text
vwapDistancePercent = (currentPrice - VWAP) / VWAP * 100
```

For SELL:

```text
vwapDistancePercent = (VWAP - currentPrice) / VWAP * 100
```

Score:

```text
distance >= 1.5% -> 10
distance >= 0.8% -> 7
distance >= 0.3% -> 4
distance >= 0.0% -> 1
otherwise        -> 0
```

### 6.7 Liquidity Score

```text
volume >= 1,000,000 -> 10
volume >= 500,000   -> 8
volume >= 200,000   -> 6
volume >= 75,000    -> 4
otherwise           -> 1
```

### 6.8 Range Penalty

The old formula rewarded wide intraday range. The new formula treats extreme range as execution risk.

```text
range > 6% -> -8
range > 5% -> -5
range > 4% -> -2
else       -> 0
```

Dynamic preferred action:

```text
if BUY score >= SELL score -> preferred action BUY
else -> preferred action SELL
```

Balanced selection:

The shortlist reserves space for both BUY-pressure and SELL-pressure stocks, then fills remaining slots with the strongest overall scores.

This fixes the old issue where strong bearish movers could be removed before full analysis.

### 6.9 Verification Examples

Noisy volume, no direction:

```text
relative volume 4x, move +0.3%, range 2%, volume 800,000, flat vs VWAP/EMAs
score ~= 36
```

Clean BUY trend:

```text
relative volume 1.5x, move +2.1%, range 2.4%, volume 400,000,
price above VWAP, EMA9 > EMA20, price > previous close, price > EMA9
score ~= 73
```

Note:

The previous-close direction point uses a small 0.5% threshold so tiny flat moves, such as +0.3%, do not count as clean direction.

Strong SELL breakdown:

```text
relative volume 2.2x, move -3.5%, range 3.8%, volume 600,000,
price below VWAP, EMA9 < EMA20, price < previous close, price < EMA9
score ~= 95 using the exact VWAP bucket formula
```

---

## 7. Candidate Discovery

Role:

Convert shortlisted stocks into candidate objects.

Current behavior:

- Dynamic Universe candidates enter mostly as SCAN_UNIVERSE
- custom symbols enter as CUSTOM_SYMBOL
- news is not used as a pre-analysis candidate collector
- news is checked later inside Catalyst Agent

Important current QA behavior:

SCAN_UNIVERSE, CUSTOM_SYMBOL, and MARKET_MOVERS are now treated as valid discovery inputs. A Nifty/Dynamic Universe stock is not weakened just because it did not come from news or unusual activity.

---

## 8. Full Analysis Parallel Flow

After candidate creation, the backend runs full analysis.

Parallelism happens in two ways:

1. Multiple stocks are analyzed in parallel.
2. For each stock, independent agents run in parallel.

For each candidate:

1. Fetch full intraday snapshot from Zerodha.
2. Create base BUY/SELL/WATCH/AVOID decision.
3. Run independent specialist agents in parallel.
4. Run QA after specialist agents.
5. Run Confidence Engine.
6. Build final opportunity row.

Independent agents:

- Market Context Agent
- Technical Analysis Agent
- Volume and Liquidity Agent
- Risk Management Agent
- Sector Rotation Agent
- Catalyst Agent
- Options Data Agent

Dependent agent:

- QA / Validation Agent

Post-agent scorer:

- Confidence Engine

---

## 9. Base Intraday Decision Service

Role:

Create the first directional decision before final QA and confidence.

Inputs:

- current price
- previous close
- VWAP
- EMA9
- EMA20
- RSI
- relative volume
- intraday range
- candidate source
- market context

### 9.1 Base Technical Score

Starts at 4.

Adds:

```text
price > VWAP       -> +2
price < VWAP       -> +2
EMA9 > EMA20       -> +2
EMA9 < EMA20       -> +2
RSI 50 to 70       -> +2
RSI < 45           -> +2
RSI > 70           -> -1
```

This measures directional clarity. It can reward bullish or bearish alignment.

### 9.2 Base Volume Score

```text
relative volume >= 2.0 -> 9
relative volume >= 1.5 -> 8
relative volume >= 1.2 -> 7
otherwise              -> 5
```

### 9.3 Base Risk Score

Based on intraday range:

```text
range > 5.0% -> 4
range > 3.5% -> 6
otherwise    -> 8
```

If risk score is 5 or below, it is high risk for the base decision.

---

## 10. Direction-Aware BUY/SELL Decision Score

The base decision calculates both sides for every stock:

```text
BUY score
SELL score
```

### 10.1 BUY Score

BUY score starts at 0.

Adds:

```text
price > VWAP                      -> +22
EMA9 > EMA20                      -> +22
price >= EMA9                     -> +10
price move vs previous close >= 0 -> +8
RSI 50 to 72                      -> +14
RSI 72 to 78                      -> +5
volume score 9                    -> +12
volume score 8                    -> +10
volume score 7                    -> +8
risk score 8                      -> +7
risk score 6                      -> +4
news/research catalyst exists     -> +3
market preferred side Buy         -> +5
```

### 10.2 SELL Score

SELL score starts at 0.

Adds:

```text
price < VWAP                      -> +22
EMA9 < EMA20                      -> +22
price <= EMA9                     -> +10
price move vs previous close <= 0 -> +8
RSI 28 to 48                      -> +14
RSI 22 to 28                      -> +5
volume score 9                    -> +12
volume score 8                    -> +10
volume score 7                    -> +8
risk score 8                      -> +7
risk score 6                      -> +4
news/research catalyst exists     -> +3
market preferred side Sell        -> +5
```

Scores are clamped between 0 and 100.

### 10.3 Action Decision Rule

```text
if BUY score >= 70
and BUY score >= SELL score
and risk is not high
-> BUY

else if SELL score >= 70
and SELL score > BUY score
and risk is not high
-> SELL

else if max(BUY score, SELL score) >= 58
or catalyst exists
or strong volume exists
or sector momentum exists
-> WATCH

else
-> AVOID
```

This is the key direction-aware upgrade.

---

## 11. Base Decision Confidence

If action is AVOID:

```text
confidence = 42
```

Otherwise:

```text
old confidence =
technicalScore * 4
+ volumeScore * 3
+ riskScore * 2
+ 6 if catalyst exists
+ 5 if market preferred side supports the action
- 8 if action is WATCH
```

Then it blends with directional confidence:

```text
base confidence =
old confidence * 60%
+ selected BUY/SELL directional score * 40%
```

Clamp:

```text
minimum 45
maximum 92
```

Initial QA status:

```text
AVOID or riskScore <= 5 -> Rejected
WATCH or confidence < 70 -> Needs Watch
otherwise -> Approved
```

---

## 12. Entry, Target, Stop-Loss

For BUY:

```text
entry     = current price * 1.006
stop loss = current price * 0.988
target 1  = current price * 1.022
target 2  = current price * 1.038
```

For SELL:

```text
entry     = current price * 0.994
stop loss = current price * 1.012
target 1  = current price * 0.978
target 2  = current price * 0.962
```

Risk reward:

```text
BUY  reward = target1 - entry
BUY  risk   = entry - stop

SELL reward = entry - target1
SELL risk   = stop - entry
```

---

## 13. Market Context Agent

Role:

Attach broad market state to the stock.

It uses the shared Market Context and does not call APIs per stock.

Output:

- signal = market bias
- score = 7
- source status = market source status

Evidence:

- market bias
- risk environment
- preferred side
- breadth

Confidence weight:

```text
2%
```

---

## 14. Technical Analysis Agent

Role:

Judge price action quality for the proposed action.

Uses:

- current price
- previous close
- open
- high
- low
- VWAP
- EMA9
- EMA20
- RSI
- price move
- gap
- intraday range
- distance from VWAP
- EMA spread

BUY setup is stronger when:

- price above VWAP
- EMA9 above EMA20
- price move positive
- not overextended

SELL setup is stronger when:

- price below VWAP
- EMA9 below EMA20
- price move negative
- not too stretched down

Possible signals:

- Strong BUY Setup
- BUY Setup
- Strong SELL Setup
- SELL Setup
- Watch Setup
- Mixed Technicals
- Overextended

Confidence weight:

```text
37%
```

---

## 15. Volume And Liquidity Agent

Role:

Check whether the stock is liquid enough and whether volume participation is meaningful.

It calculates:

- liquidity sub-score
- volume shock sub-score
- combined volume/liquidity score

Liquidity score starts at 4.

Volume thresholds:

```text
volume >= 1,000,000 -> +3
volume >= 500,000   -> +2
volume >= 150,000   -> +1
volume < 75,000     -> -2
```

Relative volume thresholds:

```text
relative volume >= 2.0 -> +2
relative volume >= 1.2 -> +1
relative volume < 0.7  -> -1
```

Low price:

```text
current price < Rs 20 -> -1
```

Shock score starts at 4.

```text
relative volume >= 3.0 -> +4
relative volume >= 2.0 -> +3
relative volume >= 1.5 -> +2
relative volume >= 1.2 -> +1
abs(price move) >= 2%  -> +1
intraday range >= 2.5% -> +1
intraday range > 5%    -> -1
```

Combined score:

```text
liquidity score * 60%
+ shock score * 40%
```

If liquidity score <= 3, combined score is capped at 4.

If relative volume < 0.7, score loses 1.

Signals:

- High Participation
- Tradable Volume
- Normal Volume
- Acceptable Liquidity
- Weak Liquidity
- Reject

Confidence weight:

```text
35%
```

This is a very important agent. Weak liquidity can still cause QA rejection.

---

## 16. Risk Management Agent

Role:

Check whether the intraday range is manageable.

Uses:

- high
- low
- current price
- base risk score

Signals:

```text
risk score >= 7 -> Acceptable
otherwise       -> Caution
```

Confidence weight:

```text
15%
```

---

## 17. Sector Rotation Agent

Role:

Check whether the stock's sector supports the proposed action.

For BUY:

- leading sector + positive stock -> Tailwind
- lagging sector -> Headwind

For SELL:

- lagging sector + negative stock -> Tailwind
- leading sector -> Headwind

Signals:

- Strong Tailwind
- Tailwind
- Sector Watch
- Neutral
- Headwind
- Strong Headwind

Confidence weight:

```text
6%
```

---

## 18. Catalyst Agent

Role:

Check whether there is a catalyst behind the move.

Current sources:

- public/news RSS through NewsSignalService
- candidate source flags
- live market behavior

Research/official announcement lookup is currently disabled for scan speed.

News lookup is capped to protect intraday performance.

Catalyst score starts at 4.

Adds:

```text
candidate has news source          -> +2
candidate has unusual activity     -> +1
candidate has sector momentum      -> +1
relative volume >= 2.0             -> +1
abs(price move) >= 2% or gap >= 1% -> +1
news aligns with action            -> +2
```

Subtracts:

```text
news conflicts with action -> -3
news is stale              -> -1
```

For BUY:

- positive news aligns
- negative news conflicts

For SELL:

- negative news aligns
- positive news conflicts

Confidence weight:

```text
5%
```

---

## 19. Options Data Agent

Role:

Provide options context when available.

Expected future checks:

- PCR
- max pain
- OI change
- call writing
- put writing
- unusual options activity

Current state:

Context-only. It is not included in Confidence Engine weights because reliable live options data is not fully connected.

Confidence weight:

```text
0%
```

---

## 20. Institutional Flow Agent

Role:

Future institutional activity signal.

Expected future checks:

- FII/DII mood
- delivery percentage
- bulk deals
- block deals
- futures OI change
- long buildup
- short buildup
- short covering
- long unwinding

Current state:

Disabled from active intraday scoring until reliable licensed/live data is connected.

Confidence weight:

```text
0%
```

---

## 21. QA / Validation Agent

Role:

Final guardrail before the opportunity is trusted.

QA runs after the specialist agents because it reads their results.

QA checks:

- live market data exists
- live stock snapshot exists
- risk score is acceptable
- volume/liquidity is tradable
- volume shock is meaningful
- technical setup is not mixed
- stock is not overextended
- sector does not conflict
- intraday range is not too wide
- price is not too far from VWAP
- BUY setup is above VWAP and EMA9 > EMA20
- SELL setup is below VWAP and EMA9 < EMA20
- BUY RSI is not overextended
- SELL RSI is not too stretched down
- candidate has a valid discovery source

Valid discovery sources now include:

- SCAN_UNIVERSE
- CUSTOM_SYMBOL
- MARKET_MOVERS
- TECHNICAL_VOLUME
- UNUSUAL_ACTIVITY
- NEWS_CATALYST
- RESEARCH_ANNOUNCEMENT
- SECTOR_MOMENTUM

QA outputs:

- Approved
- Needs Watch
- Rejected

Hard reject happens if:

```text
live data missing
or risk score <= 4
or base action is AVOID
or weak liquidity
or intraday range > 6%
or BUY RSI > 78
or SELL RSI < 22
```

Needs Watch happens if:

```text
sector conflict
or no volume shock
or overextended technicals
or mixed technicals
or price far from VWAP
or wide range
or action is WATCH
or technical score < 8
or volume score < 7
or blocking warnings remain
```

Blocking warnings are now selective. Minor warnings no longer automatically block the trade.

Important behavior:

If QA says Needs Watch, the system keeps the directional action. A BUY remains BUY and a SELL remains SELL, but QA status shows caution.

If QA says Rejected, final action becomes AVOID.

---

## 22. Confidence Engine

Role:

Calculate final confidence out of 100.

Weighted agents:

| Agent | Weight |
| --- | ---: |
| Technical Analysis Agent | 37 |
| Volume and Liquidity Agent | 35 |
| Risk Management Agent | 15 |
| Sector Rotation Agent | 6 |
| Catalyst Agent | 5 |
| Market Context Agent | 2 |
| Total | 100 |

Not weighted currently:

- Options Data Agent
- Institutional Flow Agent
- QA Agent

QA is not directly weighted, but it adjusts and caps final confidence.

Weighted Agent Score:

```text
sum(agent score / 10 * agent weight)
```

Blend:

```text
blended score =
Weighted Agent Score * 80%
+ Base Decision Confidence * 20%
```

QA adjustment:

```text
Approved    -> +3
Needs Watch -> -4
Rejected    -> -18
```

Missing data penalty:

```text
weighted agent unavailable -> -2 each
stale source               -> -3
```

Weak signal penalty:

```text
weak/reject/normal Volume and Liquidity -> -8
weak/mixed/overextended Technical       -> -6
sector headwind/conflict                -> -5
```

QA cap:

```text
Rejected    -> max confidence 44
Needs Watch -> max confidence 74
Approved    -> no cap
```

Confidence band:

```text
85+          -> Very High
75 to 84     -> High
60 to 74     -> Medium
below 60     -> Low
below 45 or QA Rejected -> Avoid
```

---

## 23. Final Action Reconciliation

Final action depends on QA:

```text
QA Approved:
    keep base action

QA Needs Watch:
    keep base action
    keep qaStatus = Needs Watch
    cap base decision confidence at 74 before final Confidence Engine result

QA Rejected:
    action = AVOID
    qaStatus = Rejected
```

This is important:

Needs Watch no longer erases BUY or SELL direction. It only tells the user the setup needs caution.

---

## 24. CEO Ranking

Role:

Sort opportunities for UI.

Ranking uses:

- confidence descending
- QA status priority
- risk priority
- symbol as final tie-breaker

If user asks for top 50:

- the system may analyze up to 80 shortlisted stocks
- then it returns top 50 ranked rows

If the market is weak or mixed, top rows may include BUY, SELL, WATCH, and AVOID.

---

## 25. Worked Example: BUY Setup

Stock: ABCBANK

Live data:

```text
current price: Rs 500
previous close: Rs 490
VWAP: Rs 496
EMA9: Rs 501
EMA20: Rs 497
RSI: 62
relative volume: 1.8x
high: Rs 505
low: Rs 488
market preferred side: Buy
```

Base scores:

```text
technical score = 10
volume score = 8
risk score = 8
```

BUY score:

```text
price > VWAP          +22
EMA9 > EMA20          +22
price >= EMA9         no, 0
positive move         +8
RSI 50 to 72          +14
volume score 8        +10
risk score 8          +7
market supports Buy   +5
total                 88
```

SELL score is low because price is not below VWAP and EMA9 is not below EMA20.

Base action:

```text
BUY
```

Base confidence:

```text
old confidence =
10*4 + 8*3 + 8*2 + 5
= 40 + 24 + 16 + 5
= 85

directional confidence = 88

base confidence =
85*0.6 + 88*0.4
= 51 + 35.2
= 86
```

If agents confirm:

```text
Technical: 9/10
Volume/Liquidity: 7/10
Risk: 8/10
Sector: 5/10
Catalyst: 4/10
Market: 7/10
```

Weighted Agent Score:

```text
Technical 9/10 * 37 = 33.3
Volume 7/10 * 35    = 24.5
Risk 8/10 * 15      = 12.0
Sector 5/10 * 6     = 3.0
Catalyst 4/10 * 5   = 2.0
Market 7/10 * 2     = 1.4
total               = 76.2
```

Blended score:

```text
76*0.8 + 86*0.2
= 60.8 + 17.2
= 78
```

If QA Approved:

```text
final = 78 + 3 = 81
action = BUY
band = High
```

---

## 26. Worked Example: SELL Setup

Stock: XYZTECH

Live data:

```text
current price: Rs 980
previous close: Rs 1010
VWAP: Rs 995
EMA9: Rs 982
EMA20: Rs 992
RSI: 38
relative volume: 1.7x
high: Rs 1015
low: Rs 975
market preferred side: Sell
```

Base scores:

```text
technical score = 10
volume score = 8
risk score = 6
```

SELL score:

```text
price < VWAP           +22
EMA9 < EMA20           +22
price <= EMA9          +10
negative move          +8
RSI 28 to 48           +14
volume score 8         +10
risk score 6           +4
market supports Sell   +5
total                  95
```

BUY score is low because the price is below VWAP, EMA9 is below EMA20, and price is down.

Base action:

```text
SELL
```

Base confidence:

```text
old confidence =
10*4 + 8*3 + 6*2 + 5
= 40 + 24 + 12 + 5
= 81

directional confidence = 95

base confidence =
81*0.6 + 95*0.4
= 48.6 + 38
= 87
```

If QA says Needs Watch due to moderate range:

```text
action remains SELL
qaStatus = Needs Watch
QA cap = 74
```

The UI can now show:

```text
SELL, Needs Watch
```

This is the key difference from the old design, where SELL could be hidden or converted to WATCH.

---

## 27. Why A Good Stock May Still Not Appear

Possible reasons:

1. It is not in the selected universe.
2. It failed Zerodha symbol mapping.
3. Zerodha quote/candle data was unavailable.
4. It did not reach the top full-analysis shortlist.
5. It had weak volume/liquidity.
6. QA rejected it due to risk, data, or execution guardrails.
7. It ranked below the requested top N after final confidence sorting.

Use the Scan Universe Audit in the UI to verify whether a stock was:

- fetched
- mapped to Zerodha
- analyzed
- skipped
- ranked

---

## 28. Current Remaining Improvement Areas

The algorithm is now direction-aware, but it can still become stronger.

High-value future improvements:

- true institutional flow data
- live options chain data
- better sector index mapping
- better pre-market/opening range breakout logic
- stronger backtesting feedback loop
- separate UI sections for Top BUY and Top SELL
- confidence calibration based on historical outcomes

---

## 29. Persistent Top Gainers And Losers

The Market Movers workflow now records the actual price path of stocks appearing in the Groww Top Gainers and Top Losers lists.

Collection behavior:

```text
Backend scheduler
-> every 1 minute from 9:15 AM to 3:30 PM IST on weekdays
-> fetch Top Gainers and Top Losers
-> save one observation per category, symbol, and minute
-> calculate persistent direction from today's observations
```

The browser does not need to remain open. The old page-level Start/Stop timer has been removed. The page polls the saved backend result and still provides a manual Refresh action for an immediate capture.

Each saved observation contains:

- trading day and observation time
- category
- symbol and company name
- current rank
- market price
- daily change percentage
- volume

Observations are retained for seven calendar days. Persistent scoring always uses only the current trading day.

A stock needs at least 4 observations before it can qualify. With one observation per minute, the first qualification can normally appear after about 4 minutes. The first valid appearance becomes its baseline; a stock that first enters at 10:05 AM is measured from 10:05 AM, not assigned an artificial 9:15 AM price.

Persistent qualification requires:

- at least 4 valid price observations
- at least 70% presence in category snapshots since first appearance
- at least 65% direction-supporting price transitions
- at least 0.5% movement from first observed price
- regression slope in the expected direction
- latest five-observation movement still supporting the direction
- consistency score of at least 65

Flat price transitions contribute half credit to direction rate. Small pullbacks or rebounds are allowed, but the largest counter-direction move reduces the score.

Consistency score:

```text
30% direction rate
25% list presence
20% move strength
15% regression slope strength
10% recent direction strength
- counter-move penalty, capped at 20 points
```

Possible classifications:

```text
BUILDING
STRONG_PERSISTENT_GAINER
PERSISTENT_GAINER
STRONG_PERSISTENT_LOSER
PERSISTENT_LOSER
REVERSING
UNSTABLE
```

The Market Movers page shows a separate price-path table above the existing latest-snapshot table. It includes first-seen time, start/current prices, movement, presence rate, direction rate, observation coverage, status, and consistency score.

This signal is currently observational. It does not yet change the main Confidence Engine or automatically place trades.
