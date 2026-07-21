# AI CEO ISM - Pending Roadmap Items

Date: 2026-07-09

This file cross-checks Documents 3 to 7 (Roadmap, Version 2 Roadmap, Temporary Agent Upgrade Roadmap, High Priority Intraday Power Roadmap, Intraday System Workflow And Scoring) against the actual current backend code. Several claims in those documents are now stale in both directions: some "still pending" items are already implemented, and some documented formulas/weights have since changed. This file lists only what genuinely remains, and separately corrects the stale claims so the older documents aren't followed at face value.

---

## 1. Corrections - documents say "pending" but code already does this

- **Claude provider implementation** (Doc 3 Phase 11, Doc 4 Phase 7 list "Claude/Gemini provider implementations later") - `ClaudeAiProvider` is implemented and is the **active** provider (`app.ai.provider=claude`). Gemini has a class (`GeminiAiProvider`) but is not selected. Only "Gemini as a live, tested option" remains open.
- **AI-assisted final CEO narrative after ranking** (Doc 3 Phase 11, Doc 4 Phase 7, Doc 6 build order) - already wired: `ScanService.summarizeScan()` calls `AiReasoningService.summarizeScan()` with a deterministic fallback to `CeoSummaryService`.
- **Prompt/version audit persistence** (Doc 4 Phase 7 lists this as still pending) - already implemented via `AiAgentRun` (`ai/AiAgentRun.java`) / `AiAgentRunRepository`, storing provider, model, `promptVersion`, input/output summary, and status per agent call per scan.
- **Institutional Flow / Options Data confidence weighting** (Doc 7 sections 19-20 say both are weight 0% and "not included in Confidence Engine") - stale. `ConfidenceEngineService.WEIGHTS` currently gives Institutional Flow Agent weight 8 and Options Data Agent weight 4. Both do contribute when their signal is present.
- **Options Data Agent live connection** (Doc 5/6 describe this as provider-contract-only with configurable fallback) - now actually fetching live Zerodha NFO option-chain quotes per scan (`ZerodhaOptionsChainSnapshotService`), batched once per scan via a prefetch step rather than per stock.
- **Entry/target/stop-loss formula** (Doc 7 section 12 documents fixed percentages: entry `x1.006`, stop `x0.988`, target1 `x1.022`, target2 `x1.038`) - replaced this session with ATR-scaled sizing (`IntradayDecisionService`), so Doc 7 section 12 no longer matches the code.
- **Opening Range Breakout / ORB** (Doc 6 Phase 6 and Doc 7 section 28 list ORB as a still-missing indicator) - implemented this session (`IntradayIndicatorCalculator.openingRange()`, folded into `TechnicalSignalCalculator`). Still missing: Supertrend, MACD, support/resistance, previous-day high/low breakout, gap analysis, VWAP retest, RSI divergence, candlestick patterns, HH/LL market structure, trend-strength score.
- **Technical/Volume scoring consistency** (not explicitly called out as a bug in any doc, but Doc 7's formulas implied one scoring path) - the decision engine and the specialist agents used to compute Technical/Volume scores independently and could disagree; both now share `TechnicalSignalCalculator` / `VolumeSignalCalculator`.

---

## 2. Genuinely pending - Production Hardening (Doc 3 Phase 10, Doc 4 Phase 10, Doc 6 Phase 10 carry-over)

Almost nothing here has changed since the documents were written:

- Still H2 file-based DB (`jdbc:h2:file:./data/ai-ceo-ism`), no PostgreSQL migration.
- No Redis or any caching layer beyond in-process maps (`ZerodhaOptionsChainSnapshotService`'s in-memory cache, `InstitutionalDerivativeFlowService`'s cache map).
- No production-grade background queue - async scan jobs still run on a single in-process worker (`ScanJobService`), no retry/cancellation beyond marking stale jobs failed on restart.
- No rate limiting at the API layer (only the internal `ZerodhaApiThrottle` for outbound Zerodha calls).
- No secret manager - Zerodha/Anthropic keys still read from `application.properties`/env placeholders; `app.secrets.allow-local-properties=true` remains for local dev.
- No monitoring/alerting beyond the existing `/api/providers/market-data/status` and `/api/ai/status` read endpoints.
- Job cancellation/retry controls are not implemented.

This entire phase is unstarted work, not partially-done work.

---

## 3. Genuinely pending - Learning Loop (Doc 4 Phase 8, Doc 6 Phase 12)

Not started at all. Confirmed via code search - no `LearningAgent`, no automatic scoring-weight adjustment, no code that reads `BacktestCheckpoint`/`OpportunityBacktestItem` outcomes back into `ConfidenceEngineService.WEIGHTS` or agent scoring.

What already exists that a Learning Loop would consume:
- `BacktestTrackerService` creates pending backtest rows per opportunity and a scheduled updater fills in 5m/15m/30m/1h/EOD checkpoints from real Zerodha prices (`backtest/BacktestTrackerService.java`).
- `GET /api/backtests`, `GET /api/backtests/scan/{scanId}`, `POST /api/backtests/update-due` exist.

What's missing: anything that reads those outcomes and changes future behavior. This is a real, unstarted gap - the measurement pipe exists, the feedback loop does not.

---

## 4. Genuinely pending - Advanced Technical Analysis (Doc 4 Phase 2, Doc 6 Phase 6)

Done this session: ATR, Opening Range Breakout.

Still missing (all from the same indicator list in Doc 4/Doc 6):
- Supertrend
- MACD
- Support and resistance levels
- Previous-day high/low breakout
- Gap up/gap down classification
- VWAP retest detection
- RSI divergence
- Candlestick pattern recognition
- Market structure (higher-high/lower-low)
- Trend strength score

None of these exist in `IntradayIndicatorCalculator` or `TechnicalSignalCalculator` today.

---

## 5. Genuinely pending - Real Institutional Flow Data (Doc 4 Phase 5, Doc 5 Phase 3, Doc 6 Phase 7)

Structure is done (has been for a while): `InstitutionalFlowAgent` -> `InstitutionalFlowSignalService` -> provider contract with automated JSON/CSV ingestion, 10-minute cache, manual/config fallback.

Still pending, same as documented:
- No licensed/live vendor endpoint is connected to `app.signals.institutional.automated-data-url-template` (blank by default) - FII/DII/bulk-deal/delivery numbers still come from manually uploaded/configured values, not a live feed.
- The NSE FII/DII/bulk-deal/large-deal URLs in config are citation links only, never scraped.
- New this session: the one piece that *was* live (Zerodha futures quote + OI candles inside `InstitutionalDerivativeFlowService.fetch()`) is now **disabled by default** (`app.signals.institutional.live-derivative-fetch.enabled=false`) to protect scan latency. This is a deliberate regression from "sometimes live" to "DB/config only," done for speed - flip the flag back to `true` if you want that partial live signal back at the cost of ~2-3 extra throttled Zerodha calls per F&O stock.

---

## 6. Genuinely pending - Multi-Provider Market Data (Doc 6 "Provider Strategy" + build order item 13)

Not started. Only `ZerodhaMarketDataProvider` and the mock/test provider exist. No Dhan or Upstox provider, no clean multi-broker abstraction beyond the existing `MarketDataProvider` interface (which was designed with this in mind but has one real implementation).

---

## 7. Genuinely pending - Settings Runtime Controls (Doc 3 Phase 6 "Future scope decision")

Explicitly deferred by prior product decision, not a gap to fix silently:
- Scoring-weight editing from Settings.
- Risk-rule editing from Settings.
- Runtime data-provider switching (mock/zerodha) from Settings.
- Scan-universe setting exposed as an editable Settings control (currently config/request-param driven only).

Doc 3 explicitly says: "Current priority is to keep the scanner workflow fixed and stable before adding admin-level tuning controls." Still true today - no reason to treat this as overdue unless priorities change.

---

## 8. Genuinely pending - UI Explainability (Doc 4 Phase 9, Doc 6 Phase 13, Doc 7 section 28)

- No separate "Top BUY" / "Top SELL" UI sections (confirmed no matching frontend code) - opportunities are shown as one ranked list today.
- No "similar historical setups" comparison view.
- No confidence-calibration-from-history display (ties back to the Learning Loop gap in section 3).
- Deeper agent-contribution breakdown beyond the current View popup is still listed by Doc 5 as source-dependent/future.

---

## 9. Deliberately out of scope (not gaps - confirm and move on)

- **Social Sentiment Agent** - class exists (`SocialSentimentAgent.java`) but has no `@Component`, so it is not wired into the active agent pipeline. This is intentional per Docs 3/6 ("noisy signal for Indian intraday liquid stocks"), not a bug. Leave disabled until an approved source is backtested.
- **VolumeShockAgent, LiquidityFilterAgent** - also un-wired dead code (no `@Component`). Doc 6 explicitly folded volume shock and liquidity into the single `VolumeLiquidityAgent` to avoid double-counting - these two classes are leftover from before that consolidation and can be deleted rather than "finished."
- **Price Action Agent as a separate component** (Doc 6's Final Target List item 9) - never built as its own agent; its intended checks (VWAP reclaim/rejection, gap continuation/fade, range expansion, ORB breakout/breakdown) were instead folded into `TechnicalAnalysisAgent`/`TechnicalSignalCalculator` this session. Functionally converging with Doc 6's intent, just not as a separate named agent - worth deciding explicitly whether a standalone agent is still wanted or whether the folded-in approach is the final design.
- **Backtesting Agent as a separate agent component** (Doc 6's Final Target List item 15) - exists as `BacktestTrackerService`, not as an `IntradayAgent`. It doesn't need to be one (it runs post-scan, not per-stock), so this is a naming mismatch with the roadmap list, not a missing feature.

---

## 10. Summary - what to prioritize next

In rough order of leverage, given what's already done:

1. **Learning Loop** (section 3) - the only missing piece to close the backtesting feedback loop that's otherwise fully built.
2. **Remaining Advanced Technical indicators** (section 4) - support/resistance, MACD, Supertrend are the highest-value ones left for intraday setup quality.
3. **Production Hardening** (section 2) - matters most once this moves beyond personal/local use; can stay deferred for now if this remains a single-user tool.
4. **Real institutional/vendor data connection** (section 5) - requires a paid/licensed source decision, not just code.
5. Everything else (multi-provider brokers, deeper UI explainability, Settings runtime editing) is lower urgency and was already correctly deprioritized in the source documents.
