# DhanHQ 200-Level Market Depth Integration Reference

Date: 2026-09-17

Status: **Read-only Depth Book implemented - live Dhan credential and market-hours verification pending**

Current blocker: Dhan account KYC is in progress. The DhanHQ Data API subscription and access-token controls may not appear until the account is fully activated.

This document records the agreed direction and current implementation for adding deep NSE market-depth data to AI CEO ISM. The application now includes a manual, read-only Depth Book page and backend WebSocket decoder. This is not a claim that the local Dhan feed is active until credentials and a market-hours packet check are completed.

Implemented on 2026-09-18:

- added the `Depth Book` navigation page for manual NSE equity selection
- added one-instrument DhanHQ 200-level WebSocket subscription management
- decode stacked little-endian bid and ask packets with up to 200 rows per side
- show price, aggregate quantity, visible order count, and notional value per level
- calculate total buy/sell quantity, total visible orders, total notional value, and quantity imbalance
- keep the latest book in memory only; no order placement and no confidence-score contribution
- detect a stale book after 15 seconds without an update
- load Dhan client ID and access token only from backend environment configuration

Still pending:

- configure `DHAN_CLIENT_ID` and `DHAN_ACCESS_TOKEN` in an ignored local `.env`
- verify changing real packets during NSE market hours and compare sample levels with Dhan
- verify expired-token and provider disconnect reason behavior against the live account

This project is an analysis and education tool. Market-depth signals can be misleading and do not guarantee profitable trades.

---

## 1. Goal

Add DhanHQ as a market-depth data source so the system can analyze substantially more visible buy and sell liquidity than the current Zerodha API feed.

Target capability:

- receive live 200-level NSE market depth for selected instruments
- show price, aggregate quantity, and number of orders at each bid and ask level
- calculate order-book imbalance, liquidity walls, absorption, replenishment, and cancellation behavior
- combine depth evidence with the existing technical, volume, liquidity, risk, and confidence workflow
- keep Zerodha as the current quote/candle provider unless a later decision changes provider ownership
- never place trades automatically as part of this integration

Example expected data:

```text
BUYERS                         SELLERS
Price    Quantity   Orders    Price    Quantity   Orders
99.95         800       12    100.00        450        8
99.90       1,250       19    100.05        900       14
99.85       3,400       31    100.10        775       10
...
up to 200 price levels         up to 200 price levels
```

---

## 2. Important Terminology

### 2.1 Regular broker depth

Most retail broker APIs expose five bid prices and five ask prices. This is useful near the last traded price but does not show liquidity farther away.

### 2.2 DhanHQ 200-level depth

DhanHQ documents a WebSocket feed containing up to 200 bid price levels and 200 ask price levels for NSE Equity and NSE Derivatives.

Each level contains:

- price
- aggregate visible quantity at that price
- number of visible orders at that price

This is market-by-price data. Orders at the same price are combined.

### 2.3 True full exchange order book

The official NSE Tick-by-Tick feed sends individual order events, including new orders, modifications, cancellations, and trades. A receiving system reconstructs the book using exchange order IDs.

Dhan's 200-level feed is the selected practical solution for this project. It is much deeper than 5- or 20-level data, but it must not be described internally as identical to NSE's complete order-by-order Tick-by-Tick feed.

---

## 3. Agreed Provider Direction

Use a multi-provider arrangement:

```text
Zerodha
  -> current quotes
  -> historical/intraday candles
  -> existing scan inputs

DhanHQ
  -> live 200-level market depth
  -> order-book snapshots/events for selected instruments
  -> depth-derived signals

AI CEO ISM
  -> combines both sources by normalized NSE instrument identity
  -> records source and timestamp for every signal
  -> rejects stale or mismatched depth
```

DhanHQ should initially supplement Zerodha, not replace it. This limits the first implementation's scope and protects the current working scan pipeline.

---

## 4. Dhan Account And Subscription Prerequisites

Complete these manually before implementation:

1. Finish Dhan account KYC and wait for account activation.
2. Activate the Equity segment for NSE stocks.
3. Activate the F&O segment only if futures/options depth is required. Dhan may require income proof.
4. Add enough money to the Dhan trading ledger for the Data API subscription.
5. Open Dhan Web.
6. Navigate to `My Profile -> Get Trading & Data APIs`.
7. Open the `Data APIs` section.
8. Subscribe to the Data API plan.
9. Confirm that the plan includes 20-level and 200-level market depth.
10. Generate an access token only when implementation/testing begins.

As documented on 2026-09-17, the Data API plan costs INR 499 plus applicable GST per 30 days and renews from the trading ledger. Pricing and terms must be checked again before subscribing because they can change.

The access token generated directly in Dhan Web is documented as valid for 24 hours. Long-term automation may use Dhan's API key/secret authorization flow and TOTP, subject to the then-current rules.

---

## 5. Credential And Security Rules

The following values are secrets:

- Dhan client ID
- Dhan access token
- API key
- API secret
- trading PIN
- OTP or TOTP secret/code

Rules:

- never put secrets in this document
- never send secrets in chat
- never expose secrets to the frontend
- never commit secrets to Git
- load local credentials from ignored environment configuration
- mask credentials in logs and error messages
- keep data access separate from order placement
- do not request or store the Dhan PIN, OTP, or TOTP secret in AI CEO ISM
- use the minimum permissions and capabilities required for market data

Suggested future environment-variable names:

```text
DHAN_CLIENT_ID
DHAN_ACCESS_TOKEN
DHAN_DATA_ENABLED
DHAN_DEPTH_LEVEL=200
```

Actual names should follow the backend's configuration conventions when implementation begins.

---

## 6. Documented Dhan Feed Constraints

Current documentation indicates:

- 200-level depth is available for NSE Equity and NSE Derivatives.
- One instrument can be subscribed per 200-depth WebSocket connection.
- No more than five Dhan WebSocket connections should be opened for an account.
- Bid and ask data arrive as binary packets and must be decoded.
- Each 200-level side contains rows with price, quantity, and number of orders.
- The connection uses ping/pong keepalive behavior.
- Reconnection and resubscription are required after disconnects.

Because other Dhan applications may consume connections, the first version should conservatively support no more than four simultaneous 200-depth instruments. The exact usable connection count must be tested with the account before finalizing the limit.

---

## 7. Proposed Backend Architecture

Keep depth behavior separate from the existing general market-data interface unless code inspection at implementation time shows that extending it is cleaner.

Proposed components:

```text
MarketDepthProvider
  -> DhanMarketDepthProvider
  -> MockMarketDepthProvider

DhanDepthWebSocketClient
  -> connection lifecycle
  -> authentication
  -> subscribe/unsubscribe
  -> binary packet decoding
  -> reconnect and resubscribe

MarketDepthBookService
  -> latest normalized book per instrument
  -> freshness and sequence checks
  -> snapshots for scoring

MarketDepthSignalService
  -> imbalance
  -> walls
  -> absorption
  -> replenishment
  -> cancellation/spoofing warnings
  -> liquidity gaps

DepthHealthService
  -> provider state
  -> token state
  -> connection count
  -> last message time
  -> stale-data status
```

The names above are design placeholders. Existing code conventions must be inspected before selecting final class names and package locations.

---

## 8. Normalized Data Model

Suggested in-memory model:

```text
MarketDepthSnapshot
  provider
  exchange
  segment
  symbol
  providerSecurityId
  exchangeTimestamp
  receivedTimestamp
  lastTradedPrice
  bids[]
  asks[]
  depthLevelCount
  stale

MarketDepthLevel
  position
  price
  quantity
  orderCount
```

The system must preserve decimal price precision and must not compare floating-point prices using exact equality. Prefer a tick-based integer representation or `BigDecimal`, consistent with the surrounding Java code.

---

## 9. Instrument Mapping

Zerodha and Dhan use different instrument identifiers. A reliable mapping layer is required.

Map instruments using stable fields where possible:

- exchange
- segment
- trading symbol
- instrument type
- expiry date
- strike price
- option type

Do not join feeds only by a loosely formatted display symbol.

The implementation should download and cache Dhan's current instrument master, then resolve the Dhan security ID for each selected Zerodha/NSE instrument. Mapping failures must exclude depth scoring rather than silently attaching another instrument's book.

---

## 10. Candidate Selection Strategy

It is not possible to open a separate 200-depth connection for every NSE stock. Depth analysis must run on a small shortlist.

Recommended flow:

```text
Existing broad scan using Zerodha quotes/candles
-> shortlist strongest candidates
-> allocate available Dhan 200-depth connections
-> observe each candidate for a minimum evidence window
-> compute depth features
-> merge depth evidence into final analysis
```

Initial limit:

- up to four concurrently observed instruments
- reserve capacity for Dhan's shared feeds or manual testing
- make the limit configurable but never exceed documented/provider-tested constraints

Avoid rotating symbols too quickly. A single snapshot cannot establish absorption, replenishment, persistence, or suspicious cancellations.

---

## 11. Proposed Depth Features

### 11.1 Near-price imbalance

Compare weighted bid and ask quantities near the best prices.

```text
imbalance = (weightedBidQty - weightedAskQty)
            / (weightedBidQty + weightedAskQty)
```

Closer levels should normally receive greater weight than distant levels.

### 11.2 Multi-band imbalance

Calculate imbalance separately for configurable bands, for example:

- levels 1-5
- levels 1-20
- levels 21-50
- levels 51-100
- levels 101-200

This prevents distant liquidity from overpowering immediate executable pressure.

### 11.3 Liquidity walls

Detect quantities that are unusually large relative to neighboring levels and the instrument's recent depth distribution.

A wall is evidence, not automatically support or resistance. Track whether it persists, moves, gets executed, replenishes, or disappears.

### 11.4 Absorption

Possible buy absorption:

- repeated selling occurs near a bid
- the bid quantity persists or replenishes
- price does not continue downward

Possible sell absorption is the inverse near an ask.

Trades or reliable LTP/volume changes are needed to avoid treating static depth as absorption.

### 11.5 Liquidity gaps

Measure thin areas between price levels. A large gap may indicate potential fast movement and slippage if the best levels are consumed.

### 11.6 Add/cancel behavior

Track rapid additions and removals of large quantities. Repeated large orders that disappear before price reaches them should reduce trust in the displayed wall.

This can only produce a spoofing-risk warning. It must not assert illegal manipulation from market data alone.

### 11.7 Spread and book quality

Track:

- bid-ask spread
- total near-price liquidity
- order count per level
- average quantity per visible order
- depth update frequency
- book stability

---

## 12. Scoring Integration Direction

Do not immediately give market depth a large weight in the main Confidence Engine.

Recommended rollout:

1. Record depth signals without affecting recommendations.
2. Compare signals with the existing backtest checkpoints.
3. Measure usefulness separately for BUY and SELL opportunities.
4. Introduce a small capped contribution only after validation.
5. Penalize stale, incomplete, unstable, or contradictory depth.

Possible normalized signal:

```text
Depth Score =
  near-price imbalance
  + persistent wall support/resistance
  + absorption evidence
  + replenishment evidence
  + liquidity-gap opportunity/risk
  - cancellation instability
  - spread/slippage risk
  - stale-data penalty
```

The final formula and weight are intentionally undecided. They require captured live data and backtesting.

---

## 13. Persistence And Data Volume

Persisting every 200-level update can generate a large dataset. Do not store unbounded JSON snapshots in the primary application database.

Recommended stages:

- first implementation: latest book in memory plus compact derived metrics
- study mode: optional sampled snapshots at a configurable interval
- research mode: compressed files or a time-series/columnar store designed for high-volume data
- persist provider, symbol, timestamps, feature values, freshness, and quality flags with every scored observation

Retention limits must be defined before enabling continuous recording.

---

## 14. Failure And Safety Behavior

If Dhan data is unavailable:

- the existing Zerodha-based scan must continue
- depth contribution must become unavailable/neutral, not zero-confidence for the entire stock
- the UI must show that depth data is unavailable or stale
- reconnect with bounded backoff
- resubscribe only after authentication and connection recovery
- never reuse an old book as if it were live
- clear or mark books stale after a configured silence threshold
- do not log raw credentials or full authentication URLs

The provider health status should distinguish:

```text
DISABLED
KYC_OR_SUBSCRIPTION_REQUIRED
TOKEN_MISSING
TOKEN_EXPIRED
CONNECTING
LIVE
STALE
DISCONNECTED
ERROR
```

---

## 15. Suggested Implementation Phases

The initial read-only implementation began after explicit approval. Remaining provider verification should follow these phases.

### Phase 1 - Account verification

- confirm KYC complete
- subscribe to Dhan Data APIs
- confirm 200-depth entitlement
- generate a temporary 24-hour access token
- test one NSE equity during market hours

### Phase 2 - Isolated technical proof

- connect to the 200-depth WebSocket from a small local test
- decode bid and ask binary packets
- verify price, quantity, order count, side, and row count
- confirm reconnect behavior
- compare a few levels with Dhan's visible market depth

### Phase 3 - Backend provider

- add secure Dhan configuration
- implement provider interface and health status
- add instrument-master mapping
- maintain normalized in-memory snapshots
- add mock-provider tests

### Phase 4 - Observation and recording

- select up to four shortlisted candidates
- collect compact depth features over time
- store freshness and quality metadata
- leave main confidence unchanged

### Phase 5 - Analysis and UI

- expose normalized depth and derived evidence through backend APIs
- show bid/ask levels and depth status in a focused UI
- show reasons such as persistent bid wall or ask-side absorption
- avoid presenting a single wall as a definitive signal

### Phase 6 - Backtest and scoring

- compare depth signals with 5m, 15m, 30m, 1h, and EOD outcomes
- calibrate separate BUY and SELL behavior
- decide whether depth earns a bounded Confidence Engine weight
- document the final formula in the workflow and scoring reference

---

## 16. Verification Checklist

Before declaring the integration complete:

- account and Data API plan are active
- no credentials exist in tracked files or frontend bundles
- one real NSE equity produces changing 200-level data during market hours
- bids are sorted from highest to lowest
- asks are sorted from lowest to highest
- quantities and order counts decode correctly
- instrument mapping is verified against Dhan's instrument master
- stale feeds are detected and excluded from scoring
- reconnect and resubscribe are tested
- connection limits are respected
- existing Zerodha scans still work when Dhan is disabled
- backend tests pass
- frontend build passes if UI work is included
- live HTTP/provider-health behavior is verified
- scoring remains observational until backtest evidence approves a weight

---

## 17. Known Limitations

- Two hundred levels are deep market-by-price data, not every individual exchange order.
- Hidden/iceberg quantities are not fully visible.
- Inactive stop-loss orders are not visible in the regular book.
- Displayed liquidity can be cancelled before execution.
- Large orders may be genuine, defensive, temporary, or misleading.
- A deep book does not predict direction by itself.
- Broker timestamps and update delivery may differ from the direct NSE Tick-by-Tick feed.
- Historical 200-depth data is not automatically available unless the application records it.
- Subscription pricing, entitlements, authentication rules, and connection limits can change.

---

## 18. Decisions Still Required Before Implementation

- Analyze NSE cash stocks only first, or include NSE F&O.
- Select candidates automatically, manually, or both.
- Choose the observation window before scoring a candidate.
- Decide snapshot sampling and retention policy.
- Decide whether the first UI needs all 200 rows or summarized depth bands.
- Decide how depth interacts with the existing agent pipeline.
- Define the initial stale-data threshold.
- Decide whether token renewal remains manual for the MVP.

Recommended first release:

```text
NSE cash equities only
Manual plus scan-shortlist selection
Maximum four concurrent instruments
In-memory latest book
Compact sampled feature history
Read-only UI
No order placement
No confidence-weight change until validated
Manual daily access-token generation
```

---

## 19. Official References

- DhanHQ full market depth: https://dhanhq.co/docs/v2/full-market-depth/
- DhanHQ authentication: https://dhanhq.co/docs/v2/authentication/
- Dhan API access and subscription: https://dhan.co/support/platforms/dhanhq-api/how-to-access-dhan-api/
- Dhan access-token generation: https://dhan.co/support/platforms/dhanhq-api/how-do-i-generate-an-access-token-for-using-api/
- Dhan API/Python introduction: https://dhanhq.co/docs/v2/
- NSE real-time data subscription levels: https://www.nseindia.com/static/market-data/real-time-data-subscription
- NSE Tick-by-Tick feed specification: https://archives.nseindia.com/content/press/Realtime_CM_CD_TBT.pdf

These references must be checked again when implementation starts because broker pricing, limits, APIs, and exchange rules may change.

---

## 20. Resume Instruction For A Future Session

When the user asks to implement this integration:

1. Read this entire document.
2. Re-check the current official DhanHQ documentation and subscription status.
3. Inspect the current backend provider architecture and current scoring implementation.
4. Check the working tree and preserve unrelated user changes.
5. Confirm Dhan credentials exist only in secure local configuration without displaying them.
6. Implement Phase 1 and Phase 2 first.
7. Do not add depth to final confidence until observational data and backtesting support it.
8. Update this document and `7-Intraday-System-Workflow-And-Scoring.md` only after the implemented behavior is verified.
