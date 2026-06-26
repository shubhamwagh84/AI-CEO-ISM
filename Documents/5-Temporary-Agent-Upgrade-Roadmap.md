# AI CEO ISM - Temporary Agent Upgrade Roadmap

Date: 2026-06-22

## Goal

Add the next intelligence layer to the current intraday scanner without breaking the stable Version 1 flow.

Near-term upgrade:

```text
Institutional Flow Agent
Sector Rotation Agent
Options Data Agent
Confidence Engine
```

Current stable flow:

```text
CEO -> Candidate Discovery -> Specialist Agents -> QA -> CEO Ranking -> DB -> UI
```

Target temporary flow:

```text
CEO -> Candidate Discovery -> Specialist Agents -> New Agents -> Confidence Engine -> QA -> CEO Ranking -> DB -> UI
```

## Implementation Principle

Build the structure first, then connect stronger data source by source.

Important rule:

```text
If live data is missing, show sourceStatus = unavailable.
Do not mock institutional/options facts as if they are real.
```

## Phase 1 - Sector Rotation Agent

Priority: First

Reason:

- We already have sector foundations through market breadth and sector momentum.
- This agent can improve confidence immediately with less external-data risk.

Agent responsibility:

```text
Compare stock sector strength with market strength.
Compare stock movement with sector movement.
Support BUY when sector is strong.
Reduce BUY confidence when sector is weak.
Support SELL when sector is weak.
Warn when trade conflicts with sector flow.
```

Checks:

```text
Strongest sectors of the day
Weakest sectors of the day
Sector index trend
Stock performance vs sector
Stock performance vs Nifty
Sector-wide buying or selling pressure
```

Output:

```text
Signal: Sector Supported / Sector Conflict / Neutral
Score: 0-10
Source status: live / unavailable
Evidence: sector move, stock move, market bias
Warnings: conflicting sector trend, weak sector, stale sector data
```

UI:

- Add Sector Rotation Agent in opportunity View popup.
- Add it to `/agents`.
- Add it to stock detail agent list.

## Phase 2 - Confidence Engine Foundation

Priority: Second

Reason:

- New agents should not directly distort final ranking randomly.
- Confidence Engine should centrally combine all agent scores.

Current issue:

```text
CEO Ranking currently sorts by final confidence, QA, risk, and symbol.
Confidence is mostly generated before all agent intelligence is considered.
```

New responsibility:

```text
Read all agent outputs.
Apply weights.
Apply missing-data penalties.
Apply source freshness penalties.
Create final confidence score and confidence band.
```

Inputs:

```text
Technical score
Volume score
Risk score
Market context score
News score
Research score
Social score
Sector rotation score
Institutional flow score
Options data score
QA score
Source freshness
Missing data
```

Output:

```text
Final confidence score: 0-100
Confidence band: Very High / High / Medium / Low / Avoid
Confidence explanation
Agent contribution breakdown
```

Initial confidence bands:

```text
Very High: 85-100
High: 75-84
Medium: 60-74
Low: 45-59
Avoid: below 45 or QA rejected
```

Implementation note:

- Start deterministic.
- Store contribution breakdown in scan JSON.
- Later Version 2 can make weights editable and learning-based.

## Phase 3 - Institutional Flow Agent

Priority: Third

Reason:

- This can improve accuracy, but some inputs need stronger data sources.
- Build honest structure first, then connect each source.

Agent responsibility:

```text
Detect big-money or institutional activity.
Identify long buildup, short buildup, short covering, or long unwinding.
Warn when institutional data is missing or stale.
```

Checks:

```text
FII activity
DII activity
Bulk deals
Block deals
Delivery percentage
Open Interest change
Futures buildup
Long buildup
Short buildup
Short covering
Long unwinding
```

Example bullish logic:

```text
Price up
Open Interest up
Volume up
=> Long Build-up Detected
```

Example bearish logic:

```text
Price down
Open Interest up
Volume up
=> Short Build-up Detected
```

Output:

```text
Signal: Long Build-up / Short Build-up / Short Covering / Long Unwinding / Unavailable
Score: 0-10
Source status: live / partial / unavailable
Evidence: OI change, price change, delivery %, bulk/block activity
Warnings: data missing, delayed data, non-F&O stock
```

Data source strategy:

```text
Step 1: Add agent with unavailable status when data not connected.
Step 2: Add bulk/block deal source.
Step 3: Add delivery percentage source.
Step 4: Add futures OI source for F&O stocks.
Step 5: Add FII/DII market-level context.
```

## Phase 4 - Options Data Agent

Priority: Fourth

Reason:

- Powerful for intraday, but only valid for F&O stocks.
- Requires option-chain data and careful interpretation.

Agent responsibility:

```text
Read options chain intelligence for F&O stocks.
Identify support/resistance from OI.
Detect call writing, put writing, PCR changes, max pain, and unusual options activity.
```

Checks:

```text
PCR
Max Pain
Open Interest change
Call writing
Put writing
Options-based support
Options-based resistance
Unusual options activity
```

Example bullish signal:

```text
Heavy put writing near support
PCR improving
Spot price holding above options support
=> Bullish Support Found
```

Example bearish signal:

```text
Heavy call writing near resistance
PCR weakening
Spot price rejected near options resistance
=> Bearish Resistance Found
```

Output:

```text
Signal: Bullish Support / Bearish Resistance / Neutral / Not F&O / Unavailable
Score: 0-10
Source status: live / partial / unavailable / not-applicable
Evidence: PCR, max pain, OI levels, call/put writing
Warnings: stale chain, non-F&O stock, conflicting options data
```

Data source strategy:

```text
Step 1: Add agent shell and not-applicable/unavailable handling.
Step 2: Add option-chain provider contract.
Step 3: Add PCR/max-pain calculation.
Step 4: Add OI support/resistance.
Step 5: Feed Options score into Confidence Engine.
```

## Phase 5 - QA and CEO Integration

Goal:

- Make new intelligence influence final decision safely.

QA upgrades:

```text
Downgrade BUY to WATCH if Sector Rotation conflicts.
Downgrade SELL to WATCH if sector is strongly bullish.
Increase caution if Institutional Flow is unavailable for F&O candidate.
Increase caution if Options Agent conflicts with BUY/SELL.
Reject if confidence band is Avoid.
Add missing-data penalty to QA warnings.
```

CEO Ranking upgrades:

```text
Rank by Confidence Engine score.
Then QA status.
Then risk level.
Then liquidity/volume.
Then symbol.
```

CEO summary upgrades:

```text
Mention strongest sectors.
Mention whether institutional/options confirmation is available.
Mention top reasons for high-confidence opportunities.
Mention QA downgrade themes.
```

## Phase 6 - UI Updates

Pages to update:

```text
/opportunities
/stocks/:symbol
/agents
/history
/dashboard saved-result modal
```

UI additions:

```text
Confidence band
Agent contribution breakdown
Sector Rotation Agent card
Institutional Flow Agent card
Options Data Agent card
Confidence Engine summary
Why ranked in top N
Missing data warnings
```

## Temporary Build Order

```text
1. Add Sector Rotation Agent model/output.
2. Add Sector Rotation Agent to IntradayAgentEngine.
3. Add Confidence Engine service.
4. Feed existing agents into Confidence Engine.
5. Update ranking to use Confidence Engine score.
6. Add Institutional Flow Agent shell with honest unavailable/partial status.
7. Add Options Data Agent shell with not-applicable/unavailable status.
8. Update QA to consume new agent signals.
9. Update UI View popup and stock detail.
10. Add persistence fields or JSON compatibility for confidence breakdown.
11. Add tests for ranking, confidence bands, and unavailable data behavior.
```

## Non-Negotiable Rules

```text
No fake institutional data.
No fake options data.
No fake FII/DII data.
No AI-invented OI, PCR, max pain, or bulk deal facts.
Unavailable data must be clearly shown as unavailable.
```

## Temporary Success Criteria

- Scanner still works with current Zerodha/live public-source setup.
- New agents appear in View popup and `/agents`.
- Confidence Engine produces a clear score and band.
- Missing institutional/options data does not break scans.
- QA and CEO can use new agent signals when available.
- Results remain explainable and auditable.

## Current Implementation Status

Implemented now (completed 22 June 2026):

- Sector Rotation Agent is active and uses current market/sector context where available.
- Institutional Flow Agent uses a provider contract with automated canonical JSON/CSV ingestion, a 10-minute cache, and safe configured/manual fallback. It never invents missing values.
- Options Data Agent uses a provider contract with automated canonical JSON/CSV ingestion, a 5-minute cache, configurable verified fallback values, F&O applicability, and deterministic PCR/writing/OI calculations.
- Confidence Engine is active and calculates the final opportunity confidence score/band from agent scores, QA status, and missing-data penalties.
- Agent monitoring, scan verification, persistence expectations, and frontend source labels are updated for the new components.
- Institutional Flow Agent Phase 1 now attaches configured official NSE source links for FII/DII activity, bulk/block deals, and large deals. It stays neutral and applies no confidence uplift until numeric parsing or a vendor feed is connected.
- Institutional Flow Agent Phase 2 has structured FII/DII, bulk/block, delivery, OI, and futures-buildup fields plus automated endpoint parsing and editable settings.
- Options signals now feed QA and the Confidence Engine when verified values exist; unavailable values stay neutral and receive a missing-data penalty.
- CEO summaries now include market regime, leading sectors, QA counts, top-ranked opportunities, and institutional/options confirmations or gaps. OpenAI can enhance this audited deterministic summary.
- Focused tests cover confidence caps and missing-data penalties, requested-limit ranking, options signal behavior, and CEO explainability.

Still source-dependent (configuration/procurement, not missing application code):

- Connect an approved/licensed institutional endpoint to `signals.institutional.automated-data-url-template`.
- Connect an approved/licensed options endpoint to `signals.options.automated-data-url-template`.
- Deeper UI contribution breakdown beyond the current agent-detail popup.

## Future After Temporary Roadmap

After this temporary roadmap is complete, continue into the larger Version 2 roadmap:

```text
Advanced technical indicators
Real institutional data integrations
Real options-chain provider
Backtesting engine
Learning loop
Production-grade queue/cache/rate limits
```
