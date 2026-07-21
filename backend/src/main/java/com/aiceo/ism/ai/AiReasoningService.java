package com.aiceo.ism.ai;

import java.util.List;
import java.util.Optional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.aiceo.ism.agents.IntradayAgentContext;
import com.aiceo.ism.aiagent.AiIntradayAgentResponse;
import com.aiceo.ism.aiagent.AiIntradaySourceSummary;
import com.aiceo.ism.aiagent.AiIntradayStockInvestigation;
import com.aiceo.ism.aiagent.AiIntradayStockPick;
import com.aiceo.ism.candidates.Candidate;
import com.aiceo.ism.signals.NewsSignalResponse;
import com.aiceo.ism.signals.NewsDashboardResponse;
import com.aiceo.ism.signals.SourceItem;
import com.aiceo.ism.signals.MarketNewsItem;
import com.aiceo.ism.signals.MarketNewsRecommendation;
import com.aiceo.ism.signals.OiTrendAiRequest;
import com.aiceo.ism.signals.OiTrendAiResponse;
import com.aiceo.ism.signals.StockNewsAiBrief;
import com.aiceo.ism.scan.ScanResult;
import com.aiceo.ism.scan.CeoSummaryService;
import com.aiceo.ism.scan.StockOpportunity;

@Service
public class AiReasoningService {
    private final AiProvider aiProvider;
    private final ObjectMapper objectMapper;
    private final AiAgentRunRepository aiAgentRunRepository;
    private final CeoSummaryService ceoSummaryService;
    private final AiRunContext aiRunContext;
    private final AiCallBudgetService aiCallBudgetService;
    private final boolean ceoEnabled;
    private final boolean newsEnabled;
    private final boolean qaEnabled;

    public AiReasoningService(
            AiProvider aiProvider,
            ObjectMapper objectMapper,
            AiAgentRunRepository aiAgentRunRepository,
            CeoSummaryService ceoSummaryService,
            AiRunContext aiRunContext,
            AiCallBudgetService aiCallBudgetService,
            @Value("${app.ai.ceo.enabled:true}") boolean ceoEnabled,
            @Value("${app.ai.news.enabled:true}") boolean newsEnabled,
            @Value("${app.ai.qa.enabled:true}") boolean qaEnabled
    ) {
        this.aiProvider = aiProvider;
        this.objectMapper = objectMapper;
        this.aiAgentRunRepository = aiAgentRunRepository;
        this.ceoSummaryService = ceoSummaryService;
        this.aiRunContext = aiRunContext;
        this.aiCallBudgetService = aiCallBudgetService;
        this.ceoEnabled = ceoEnabled;
        this.newsEnabled = newsEnabled;
        this.qaEnabled = qaEnabled;
    }

    public boolean available() {
        return aiProvider.available();
    }

    public String providerName() {
        return aiProvider.providerName();
    }

    public String model() {
        return aiProvider.model();
    }

    public void resetCallBudget() {
        aiCallBudgetService.reset();
    }

    public record AiReasoningOutcome<T>(
            Optional<T> value,
            String failureReason
    ) {
        public boolean successful() {
            return value.isPresent();
        }
    }

    public Optional<AiCommandIntent> interpretCommand(String command, int fallbackLimit) {
        if (!ceoEnabled || !available()) {
            return Optional.empty();
        }
        String system = """
                You are the CEO AI Agent for an Indian intraday stock scanner.
                Convert the user request into strict JSON only.
                Do not promise profit. Supported scanType is INTRADAY for now.
                Schema: {"scanType":"INTRADAY","limit":50,"riskPreference":"ANY|LOW|MEDIUM|HIGH","requestedAction":"SCAN","explanation":"short reason"}
                """;
        String user = """
                User command: %s
                Deterministic fallback limit: %d
                Return JSON only.
                """.formatted(command, fallbackLimit);
        return completeJson("CEO Agent", null, "ceo-command-v1", command, system, user, 0)
                .flatMap(node -> {
                    int limit = intValue(node, "limit", fallbackLimit);
                    return Optional.of(new AiCommandIntent(
                            textValue(node, "scanType", "INTRADAY"),
                            limit,
                            textValue(node, "riskPreference", "ANY"),
                            textValue(node, "requestedAction", "SCAN"),
                            textValue(node, "explanation", "CEO interpreted the request as an intraday scan.")
                    ));
                });
    }

    public Optional<AiAgentAnalysis> analyzeNews(Candidate candidate, NewsSignalResponse signal) {
        if (!newsEnabled || !available() || signal == null || signal.items().isEmpty()) {
            return Optional.empty();
        }
        String system = agentSystem("Catalyst News Source Input", "news headlines and snippets for the Catalyst Agent", "Positive, Negative, or Neutral");
        String user = """
                Stock: %s - %s
                Candidate reasons: %s
                Existing news sentiment: %s
                Existing source status: %s
                Existing summary: %s
                Intraday decision rule:
                - Fresh/recent company-specific catalysts can support scoreAdjustment +1 or +2.
                - Stale/background-only news must not improve the setup.
                - Negative or conflicting news should reduce the score.
                - If the headline is not clearly about this company, warn and use scoreAdjustment -1 or -2.
                Source items:
                %s
                Return JSON only.
                """.formatted(
                candidate.stock().symbol(),
                candidate.stock().companyName(),
                String.join("; ", candidate.reasons()),
                signal.sentiment(),
                signal.sourceStatus(),
                signal.summary(),
                sourceItems(signal.items())
        );
        return completeJson("Catalyst News Source Input", candidate.stock().symbol(), "news-source-reasoning-v2", signal.summary(), system, user, 1)
                .map(this::analysisFromJson);
    }

    public Optional<AiAgentAnalysis> validateQa(Candidate candidate, IntradayAgentContext context) {
        if (!qaEnabled || !available()) {
            return Optional.empty();
        }
        String system = """
                You are the QA / Validation AI Agent for an intraday stock scanner.
                Use only the supplied numeric setup and candidate evidence. Do not invent market facts.
                Validate consistency, stale/missing evidence risk, stop-loss/target sanity, and whether the recommendation should be approved, watched, or rejected.
                Hard rules:
                - Reject if live market data is missing, risk score is too low, or action is AVOID.
                - BUY needs price above VWAP, EMA9 above EMA20, price not materially below EMA9, RSI not overextended, and volume confirmation.
                - SELL needs price below VWAP, EMA9 below EMA20, price not materially above EMA9, RSI not overextended downside, and volume confirmation.
                - Needs Watch is correct when setup is constructive but confirmation is incomplete.
                Return strict JSON only: {"signal":"Approved|Needs Watch|Rejected","scoreAdjustment":-2..2,"summary":"short QA verdict","evidence":["..."],"warnings":["..."]}
                Never promise profit.
                """;
        String user = """
                Stock: %s - %s
                Candidate sources: %s
                Candidate reasons: %s
                Final action: %s
                Rule QA status: %s
                Technical score: %d/10
                Volume score: %d/10
                Risk score: %d/10
                Current price: %.2f
                VWAP: %.2f
                EMA9: %.2f
                EMA20: %.2f
                RSI: %.2f
                Relative volume: %.2f
                Market bias: %s
                Risk environment: %s
                Market source status: %s
                Snapshot source status: %s
                Return JSON only.
                """.formatted(
                candidate.stock().symbol(),
                candidate.stock().companyName(),
                candidate.sources(),
                String.join("; ", candidate.reasons()),
                context.action(),
                context.qaStatus(),
                context.technicalScore(),
                context.volumeScore(),
                context.riskScore(),
                context.snapshot().currentPrice(),
                context.snapshot().vwap(),
                context.snapshot().ema9(),
                context.snapshot().ema20(),
                context.snapshot().rsi(),
                context.snapshot().relativeVolume(),
                context.marketContext().marketBias(),
                context.marketContext().riskEnvironment(),
                context.marketSourceStatus(),
                context.snapshotSourceStatus()
        );
        return completeJson(
                "QA / Validation Agent",
                candidate.stock().symbol(),
                "qa-validation-v2",
                "Action " + context.action() + ", QA " + context.qaStatus() + ", technical " + context.technicalScore()
                        + ", volume " + context.volumeScore() + ", risk " + context.riskScore(),
                system,
                user,
                1
        ).map(this::analysisFromJson);
    }

    public Optional<String> summarizeScan(ScanResult result) {
        if (!ceoEnabled || !available() || result.opportunities().isEmpty()) {
            return Optional.empty();
        }
        String system = """
                You are the CEO AI Agent for an Indian intraday stock scanner.
                Write a concise final scan summary using only supplied ranked opportunities and market context.
                Mention market mood, strongest sectors, agent confirmations/conflicts, missing-data penalties, and QA cautions.
                Do not promise profit. Return strict JSON only: {"summary":"short user-facing summary"}
                """;
        String user = """
                Command: %s
                Market bias: %s
                Risk environment: %s
                Preferred side: %s
                Opportunities:
                %s
                Deterministic evidence summary:
                %s
                Return JSON only.
                """.formatted(
                result.metadata().command(),
                result.marketContext() == null ? "-" : result.marketContext().marketBias(),
                result.marketContext() == null ? "-" : result.marketContext().riskEnvironment(),
                result.marketContext() == null ? "-" : result.marketContext().preferredSide(),
                ceoSummaryService.evidenceBrief(result),
                ceoSummaryService.summarize(result)
        );
        return completeJson("CEO Agent", null, "ceo-summary-v1", result.metadata().command(), system, user, 0)
                .map(node -> textValue(node, "summary", ""));
    }

    public Optional<List<MarketNewsRecommendation>> recommendFromMarketNews(List<MarketNewsItem> items) {
        if (!newsEnabled || !available() || items == null || items.isEmpty()) {
            return Optional.empty();
        }
        String system = """
                You are the News Intelligence AI Agent for an Indian intraday stock scanner.
                Use only the supplied stored news items. Do not invent stocks, prices, events, or sources.
                Create a concise intraday watch table from news only. News is not a trade order.
                Prefer company-specific fresh news over broad market headlines.
                Return strict JSON only:
                {"items":[{"symbol":"RELIANCE","companyName":"Reliance Industries","sector":"Energy","shortSummary":"...","newsType":"Order / Contract Win","marketSentiment":"Bullish|Bearish|Neutral","intradayImpact":"High|Medium|Low","suggestedAction":"BUY WATCH|SELL WATCH|AVOID|WAIT","confidence":65,"aiReason":"...","sourceCount":1,"latestPublishedAt":"2026-07-13T09:45:00+05:30","sourceUrl":"https://..."}]}
                """;
        String user = """
                Stored market news items:
                %s
                Return JSON only.
                """.formatted(marketNewsLines(items));
        return completeJson("News Intelligence Agent", null, "market-news-recommendation-v1",
                "Market news items: " + items.size(), system, user, 0)
                .map(node -> {
                    JsonNode values = node.get("items");
                    if (values == null || !values.isArray()) {
                        return List.<MarketNewsRecommendation>of();
                    }
                    java.util.ArrayList<MarketNewsRecommendation> rows = new java.util.ArrayList<>();
                    values.forEach(value -> {
                        if (rows.size() < 25) {
                            rows.add(new MarketNewsRecommendation(
                                    textValue(value, "symbol", ""),
                                    textValue(value, "companyName", ""),
                                    textValue(value, "sector", ""),
                                    textValue(value, "shortSummary", ""),
                                    textValue(value, "newsType", ""),
                                    textValue(value, "marketSentiment", "Neutral"),
                                    textValue(value, "intradayImpact", "Low"),
                                    textValue(value, "suggestedAction", "WAIT"),
                                    Math.max(0, Math.min(100, intValue(value, "confidence", 50))),
                                    textValue(value, "aiReason", ""),
                                    Math.max(1, intValue(value, "sourceCount", 1)),
                                    parseOffsetDateTime(textValue(value, "latestPublishedAt", "")),
                                    textValue(value, "sourceUrl", "")
                            ));
                        }
                    });
                    return rows;
                });
    }

    public Optional<StockNewsAiBrief> summarizeStockNewsBrief(
            String symbol,
            String companyName,
            String sector,
            List<NewsDashboardResponse.NewsDashboardRow> rows,
            List<String> sourceLabels,
            StockNewsAiBrief fallback,
            String marketQuestionContext
    ) {
        if (!newsEnabled || !available() || rows == null || rows.isEmpty()) {
            return Optional.empty();
        }
        String system = """
                You are the News Intelligence AI Agent for an Indian intraday stock scanner.
                Review all supplied Google RSS/news rows and Zerodha market context for one stock.
                AI owns the interpretation: classify useful news as positive, negative, or neutral; answer the stock questions; and produce the final view.
                Do not rely on any app pre-classification. Use headlines, summaries, source/time, and Zerodha price context.
                Put bullish/positive news points in positiveBulletSummary and bearish/negative/news-risk points in negativeBulletSummary.
                Answer these stock questions clearly:
                - whyPriceCanFallToday: why this stock price can fall today and the reason.
                - whyPriceCanGainToday: why this stock price can gain today and the reason.
                - previousTradingDayMove + previousTradingDayReason: what happened on the previous trading day, using Zerodha daily OHLC when available.
                - prediction: upcoming view as per news plus your market-context view. Use decision-support wording only.
                finalSummary must be a strong analyst-style summary in 1-2 sentences. Do not write mechanical phrases like "has X matched news items".
                Return strict JSON only:
                {"bulletSummary":["..."],"positiveBulletSummary":["..."],"negativeBulletSummary":["..."],"whyPriceCanFallToday":"...","whyPriceCanGainToday":"...","previousTradingDayMove":"...","previousTradingDayReason":"...","prediction":"...","finalSummary":"...","shortHeadline":"...","confidence":65}
                """;
        String user = """
                Stock: %s - %s
                Sector: %s
                Trending source labels: %s
                Source count: %d
                Zerodha market context for direct AI questions:
                %s
                Fallback computed view:
                - Bearish: %s
                - Bullish: %s
                - Prediction: %s
                Important: fallback labels above are only backup context. Re-classify and reason yourself.
                AI tasks:
                1. Review this news for %s and classify positive/negative/neutral points.
                2. Why can %s stock price fall today, and what is the reason?
                3. Why can %s stock price gain today, and what is the reason?
                4. What happened on the previous trading day for %s, using Zerodha OHLC if available?
                5. What is the upcoming prediction as per news and your own market-context view?
                6. Write a powerful finalSummary. Do not mention matched-news count.
                News rows:
                %s
                Return JSON only.
                """.formatted(
                symbol,
                companyName,
                sector,
                sourceLabels == null || sourceLabels.isEmpty() ? "news only" : String.join(", ", sourceLabels),
                fallback.sourceCount(),
                marketQuestionContext == null || marketQuestionContext.isBlank() ? "Zerodha market context unavailable." : marketQuestionContext,
                fallback.whyPriceCanFallToday(),
                fallback.whyPriceCanGainToday(),
                fallback.prediction(),
                symbol,
                symbol,
                symbol,
                symbol,
                newsDashboardLines(rows)
        );
        return completeJson("Stock News Brief Agent", symbol, "stock-news-brief-v1",
                symbol + " news rows: " + rows.size(), system, user, 0)
                .map(node -> new StockNewsAiBrief(
                        fallback.symbol(),
                        fallback.companyName(),
                        fallback.sector(),
                        fallback.sourceCount(),
                        fallback.sourceNames(),
                        listValue(node, "bulletSummary").isEmpty() ? fallback.bulletSummary() : listValue(node, "bulletSummary"),
                        listValue(node, "positiveBulletSummary").isEmpty() ? fallback.positiveBulletSummary() : listValue(node, "positiveBulletSummary"),
                        listValue(node, "negativeBulletSummary").isEmpty() ? fallback.negativeBulletSummary() : listValue(node, "negativeBulletSummary"),
                        textValue(node, "whyPriceCanFallToday", fallback.whyPriceCanFallToday()),
                        textValue(node, "whyPriceCanGainToday", fallback.whyPriceCanGainToday()),
                        textValue(node, "previousTradingDayMove", fallback.previousTradingDayMove()),
                        textValue(node, "previousTradingDayReason", fallback.previousTradingDayReason()),
                        textValue(node, "prediction", fallback.prediction()),
                        textValue(node, "finalSummary", fallback.finalSummary()),
                        textValue(node, "shortHeadline", fallback.shortHeadline()),
                        Math.max(0, Math.min(100, intValue(node, "confidence", fallback.confidence()))),
                        fallback.latestPublishedAt(),
                        fallback.sourceStatus(),
                        fallback.sourceUrls()
                ));
    }

    public Optional<OiTrendAiResponse> analyzeOiTrend(OiTrendAiRequest request) {
        if (!newsEnabled || !available() || request == null || request.symbol() == null || request.symbol().isBlank()) {
            return Optional.empty();
        }
        String symbol = request.symbol().trim().toUpperCase();
        String system = """
                You are the OI Intelligence AI Agent for an Indian intraday stock scanner.
                Analyze only the supplied open-interest row. Do not invent price, OI, volume, or F&O facts.
                Answer this user question: why is this stock trending in OI today, and is it a buy or sell opportunity?
                Rules:
                - Rising OI alone is not automatically BUY. Mention whether it looks like long buildup, short buildup, short covering, long unwinding, or unclear.
                - If price/current underlying value is missing, say price confirmation is required.
                - verdict must be BUY WATCH, SELL WATCH, WAIT, or AVOID.
                - opportunity must be Buy opportunity, Sell opportunity, Watch only, or Avoid.
                - Keep summary practical and short.
                Return strict JSON only:
                {"verdict":"BUY WATCH|SELL WATCH|WAIT|AVOID","opportunity":"Buy opportunity|Sell opportunity|Watch only|Avoid","summary":"...","reasons":["..."],"risks":["..."],"confidence":65}
                """;
        String user = """
                OI row:
                Symbol: %s
                Current/underlying price: %s
                Latest OI: %s
                Previous OI: %s
                OI change: %s
                OI change percent: %s
                Volume: %s
                Futures value: %s
                Options value: %s
                Premium value: %s
                Total value: %s
                Rank: %s
                Rank path: %s
                Previous report OI percent: %s
                OI percent delta vs previous report: %s
                Return JSON only.
                """.formatted(
                symbol,
                valueText(request.currentPrice() != null ? request.currentPrice() : request.underlyingValue()),
                valueText(request.latestOi()),
                valueText(request.previousOi()),
                valueText(request.changeInOi()),
                valueText(request.changePercent()),
                valueText(request.volume()),
                valueText(request.futuresValue()),
                valueText(request.optionsValue()),
                valueText(request.premiumValue()),
                valueText(request.totalValue()),
                valueText(request.rank()),
                textOrDash(request.rankPath()),
                valueText(request.previousReportChangePercent()),
                valueText(request.reportChangePercentDelta())
        );
        return completeJson("OI Intelligence Agent", symbol, "oi-trend-analysis-v1",
                symbol + " OI change " + valueText(request.changePercent()), system, user, 0)
                .map(node -> new OiTrendAiResponse(
                        symbol,
                        textValue(node, "verdict", "WAIT"),
                        textValue(node, "opportunity", "Watch only"),
                        textValue(node, "summary", "AI OI analysis was not available."),
                        listValue(node, "reasons"),
                        listValue(node, "risks"),
                        Math.max(0, Math.min(100, intValue(node, "confidence", 50))),
                        "ai",
                        java.time.OffsetDateTime.now()
                ));
    }

    public Optional<AiIntradayAgentResponse> analyzeIntradayPortal(
            String mode,
            String command,
            String portalContext,
            List<AiIntradaySourceSummary> sources
    ) {
        return analyzeIntradayPortalWithReason(mode, command, portalContext, sources).value();
    }

    public AiReasoningOutcome<AiIntradayAgentResponse> analyzeIntradayPortalWithReason(
            String mode,
            String command,
            String portalContext,
            List<AiIntradaySourceSummary> sources
    ) {
        if (!ceoEnabled || !available() || portalContext == null || portalContext.isBlank()) {
            String reason = !ceoEnabled
                    ? "AI CEO reasoning is disabled by app.ai.ceo.enabled=false."
                    : !available()
                    ? "AI provider is not available. Provider: " + aiProvider.providerName() + ", model: " + aiProvider.model() + "."
                    : "Portal context was empty, so the AI prompt was not sent.";
            return new AiReasoningOutcome<>(Optional.empty(), reason);
        }
        String system = """
                You are the AI Intraday Command Center agent for this project.
                Think like a top-tier professional Indian intraday analyst.
                You have data from market movers, OI analysis, bulk/block deals, FII/DII flow, market context, Zerodha live quotes, and latest news rows when available.
                Portal data is your evidence base, but your job is not to merely summarize it. Apply your own intraday reasoning, market structure understanding, OI/volume interpretation, and risk judgement.
                Strict freshness rule: prefer today's live/saved data and latest RSS/news. Do not use 20-day or 30-day-old reasoning. If a news item is stale/background-only, mention it as weak evidence or reject it.
                You may use general stock-market and intraday trading knowledge for interpretation, but never invent today's external facts, prices, news, or events that are not in the supplied evidence.
                Your job:
                - Identify stocks that are genuinely active today with real reasons, not just because they appear in a table.
                - Do not return only the highest ranked gainers/losers. Compare all batch findings and include meaningful OI, deal, volume, loser, and news-driven names when evidence is strong.
                - For each selected stock, explain why it is in top gainer/top loser/volume shock/top volume/OI/deal/news signals.
                - Explain whether today's price is neutral, increasing, or decreasing, and why that behavior makes sense from the supplied OI, volume, price, news, and market context.
                - Decide whether OI activity suggests long buildup, short buildup, short covering, long unwinding, or unclear participation when evidence allows.
                - Decide whether the move is supported by real participation, news/deal/institutional evidence, or looks like weak/noisy/bubble movement.
                - Split into positive and negative intraday watchlists.
                - Reject stocks that look like noise, weak evidence, stale news, or bubble movement without confirmation.
                - Explain why the stock is trending, whether the trend may continue, when entry is early/wait/late, and where the move may normalize.
                - Never promise profit and never invent unavailable facts.
                - Keep the answer useful but compact: maximum 8 positive stocks, 8 negative stocks, and 8 rejected/noisy stocks.
                - Each explanation must be one short sentence under 18 words.
                - Evidence and risks arrays must contain maximum 1 short item each.
                - Return compact one-line JSON, fewer rows if needed, but never truncate JSON and never add markdown/code fences.
                Return strict JSON only:
                {"summary":"...","marketRead":"...","dataFreshness":"...","analysisQuestion":"What I asked myself before selecting stocks...","positiveAiSummary":"Why I selected the positive watchlist...","negativeAiSummary":"Why I selected the negative watchlist...","positive":[{"symbol":"RELIANCE","companyName":"Reliance Industries","side":"Positive","action":"BUY WATCH|WAIT|AVOID","whyTrending":"Appears in Top Gainers, OI Analysis and Top By Volume because ...","intradayReason":"...","trendContinuation":"...","entryTiming":"Early|Wait for pullback|Late|Avoid","normalisationPoint":"...","confidence":65,"evidence":["..."],"risks":["..."]}],"negative":[{"symbol":"ABC","companyName":"ABC Ltd","side":"Negative","action":"SELL WATCH|WAIT|AVOID","whyTrending":"Appears in Top Losers and Volume Shockers because ...","intradayReason":"...","trendContinuation":"...","entryTiming":"Early|Wait|Late|Avoid","normalisationPoint":"...","confidence":65,"evidence":["..."],"risks":["..."]}],"rejected":[{"symbol":"XYZ","companyName":"XYZ Ltd","side":"Rejected","action":"AVOID","whyTrending":"Weak/noisy evidence","intradayReason":"...","trendContinuation":"Not reliable","entryTiming":"Avoid","normalisationPoint":"...","confidence":40,"evidence":["..."],"risks":["..."]}],"warnings":["..."]}
                """;
        String user = """
                Mode: %s
                User command/search: %s

                Portal context:
                %s

                Produce the intraday report now. Keep each stock reason practical and evidence-backed.
                """.formatted(mode, command == null || command.isBlank() ? "Analyze full intraday market context" : command, portalContext);

        JsonCompletionResult completion = completeJsonDetailed("AI Intraday Command Center", null, "ai-intraday-command-center-v1",
                mode + " / " + (command == null ? "" : command), system, user, 0);
        return new AiReasoningOutcome<>(
                completion.node().map(node -> new AiIntradayAgentResponse(
                        java.time.OffsetDateTime.now(),
                        mode,
                        command == null ? "" : command,
                        "ai",
                        textValue(node, "summary", "AI intraday report was generated from latest portal context."),
                        textValue(node, "marketRead", "Market read unavailable."),
                        textValue(node, "dataFreshness", "Latest portal snapshot."),
                        textValue(node, "analysisQuestion", "Which stocks have the strongest intraday evidence after comparing price, volume, OI, deals, news, and market context?"),
                        textValue(node, "positiveAiSummary", "AI selected positive stocks where evidence supports bullish continuation or buy-watch setups."),
                        textValue(node, "negativeAiSummary", "AI selected negative stocks where evidence supports bearish pressure or sell/watch caution."),
                        List.of(),
                        textValue(node, "chiefReviewSummary", "AI chief review synthesized the final intraday watchlists."),
                        stockPicks(node, "positive", "Positive"),
                        stockPicks(node, "negative", "Negative"),
                        stockPicks(node, "rejected", "Rejected"),
                        sources == null ? List.of() : sources,
                        listValue(node, "warnings")
                )),
                completion.failureReason()
        );
    }

    public AiReasoningOutcome<AiIntradayAgentResponse> analyzeFullMarketIntradayWithReason(
            String mode,
            String command,
            String portalContext,
            List<String> batchContexts,
            List<AiIntradaySourceSummary> sources
    ) {
        if (batchContexts == null || batchContexts.isEmpty()) {
            return analyzeIntradayPortalWithReason(mode, command, portalContext, sources);
        }
        aiCallBudgetService.setScopedMaxCalls(Math.max(30, batchContexts.size() * 3 + 5));
        try {
            List<String> batchFindings = new java.util.ArrayList<>();
            for (int index = 0; index < batchContexts.size(); index++) {
                String system = """
                        You are a full-market Indian intraday stock analyst.
                        Analyze every stock in the supplied batch internally. Do not only inspect the top performer or biggest price mover.
                        For each stock, use its sections list to understand why it appeared: top gainer, top loser, volume shocker, top by volume, OI, bulk/block deal, news, or quote.
                        Preserve section diversity: a stock appearing only in OI or deals can be important even if it is not a top gainer.
                        Apply your own intraday reasoning to decide whether each stock is positive, negative, rejected, or watch-only.
                        Return only the most useful notable findings from this batch, not every stock. Prefer section diversity.
                        Maximum 12 items. Reasons under 16 words. No long prose.
                        Never invent today's facts beyond the supplied evidence.
                        Return compact JSON only:
                        {"covered":35,"items":[{"symbol":"RELIANCE","view":"Positive|Negative|Rejected|Watch","reason":"short reason","sections":"Top Gainers, OI Analysis","quality":"Strong|Medium|Weak","confidence":65}],"warnings":["section with no strong candidate"]}
                        """;
                String user = """
                        Market context summary:
                        %s

                        Stock batch:
                        %s

                        Analyze every stock internally, return compact notable findings and coverage count only.
                        """.formatted(compact(portalContext, 1800), batchContexts.get(index));
                JsonCompletionResult batch = completeJsonDetailed(
                        "AI Full-Market Batch Analyst",
                        null,
                        "ai-full-market-batch-v1",
                        "batch " + (index + 1) + " / " + batchContexts.size(),
                        system,
                        user,
                        0
                );
                if (batch.node().isEmpty()) {
                    return new AiReasoningOutcome<>(Optional.empty(), "AI batch " + (index + 1) + " failed: " + batch.failureReason());
                }
                batchFindings.add(batchSummary(index + 1, batch.node().orElseThrow()));
            }

            String synthesisContext = """
                    Full-market AI batch findings:
                    %s

                    Original portal overview:
                    %s

                    Final task: synthesize all batch findings into the final intraday report. This must not be only top performers.
                    Include stocks with strong OI, volume, deals, news, price behavior, and cross-signal confirmation.
                    Preserve diversity across sections: top gainers, top losers, top by volume, volume shockers, OI, bulk deals, block deals, and news.
                    Use only the strongest final names. Do not create a huge report.
                    If a section has no strong stock, mention that in warnings instead of inventing one. Reject noisy names.
                    """.formatted(String.join("\n", batchFindings), compact(portalContext, 2600));
            return analyzeIntradayPortalWithReason(mode, command, synthesisContext, sources);
        } finally {
            aiCallBudgetService.setScopedMaxCalls(null);
        }
    }

    public AiReasoningOutcome<AiIntradayAgentResponse> investigateStocksThenChiefReview(
            String mode,
            String command,
            String portalContext,
            List<String> stockContexts,
            List<AiIntradaySourceSummary> sources
    ) {
        if (!ceoEnabled || !available()) {
            String reason = !ceoEnabled
                    ? "AI CEO reasoning is disabled by app.ai.ceo.enabled=false."
                    : "AI provider is not available. Provider: " + aiProvider.providerName() + ", model: " + aiProvider.model() + ".";
            return new AiReasoningOutcome<>(Optional.empty(), reason);
        }
        if (stockContexts == null || stockContexts.isEmpty()) {
            return new AiReasoningOutcome<>(Optional.empty(), "No stock cases were available for AI investigation.");
        }
        aiCallBudgetService.setScopedMaxCalls(Math.max(30, stockContexts.size() * 3 + 8));
        try {
            List<AiIntradayStockInvestigation> investigations = new java.util.ArrayList<>();
            for (int index = 0; index < stockContexts.size(); index++) {
                AiReasoningOutcome<AiIntradayStockInvestigation> investigation =
                        investigateSingleStock(mode, command, stockContexts.get(index), index + 1);
                if (investigation.value().isEmpty()) {
                    return new AiReasoningOutcome<>(Optional.empty(),
                            "AI stock investigation " + (index + 1) + " failed: " + investigation.failureReason());
                }
                investigations.add(investigation.value().orElseThrow());
            }
            return chiefReview(mode, command, portalContext, investigations, sources);
        } finally {
            aiCallBudgetService.setScopedMaxCalls(null);
        }
    }

    private AiReasoningOutcome<AiIntradayStockInvestigation> investigateSingleStock(
            String mode,
            String command,
            String stockContext,
            int rank
    ) {
        String system = """
                You are a professional Indian intraday stock investigator.
                Analyze exactly one stock case at a time.
                The app gives you only the stock symbol and the sections where this stock appeared today, such as Top Gainers, Top Losers, Top By Volume, Volume Shockers, OI Analysis, Bulk Deal, Block Deal, or Latest News.
                Your job is to investigate why this stock is trending today.
                Check whether stock-specific news, sector news, broad market news, or participation behavior can explain the move.
                Decide whether the move looks real, weak/noisy, or bubble-like.
                Decide whether today's behavior from open till now looks up, down, or neutral if you can infer it; if not, say price confirmation is required.
                Use your market knowledge, but do not invent exact live prices, exact events, or exact news that were not supplied.
                Return strict compact JSON only. No markdown.
                JSON shape:
                {"symbol":"RELIANCE","companyName":"Reliance Industries","sections":["Top By Volume","OI Analysis"],"investigationQuestion":"...","aiReturned":"...","whyTrending":"...","newsAndSectorImpact":"...","todayMoveRead":"...","bubbleCheck":"Real|Weak|Bubble|Unclear - short reason","finalSummary":"...","verdict":"Positive|Negative|Rejected","positivePercent":70,"negativePercent":30,"confidence":65,"evidence":["..."],"risks":["..."]}
                """;
        String user = """
                Mode: %s
                User command/search: %s

                Stock case:
                %s

                Ask yourself:
                1. Why is this stock in these sections today?
                2. Is there stock/sector/market news that can explain it?
                3. Is this a real intraday move or just bubble/noise?
                4. Is today's stock behavior up, down, or neutral from open till now?
                5. What is the final positive/negative percentage?

                Return JSON only.
                """.formatted(mode, command == null || command.isBlank() ? "Full market analysis" : command, stockContext);
        JsonCompletionResult completion = completeJsonDetailed(
                "AI Stock Investigation",
                null,
                "ai-stock-investigation-v1",
                compact(stockContext, 220),
                system,
                user,
                0
        );
        return new AiReasoningOutcome<>(
                completion.node().map(node -> stockInvestigation(node, stockContext, rank)),
                completion.failureReason()
        );
    }

    private AiReasoningOutcome<AiIntradayAgentResponse> chiefReview(
            String mode,
            String command,
            String portalContext,
            List<AiIntradayStockInvestigation> investigations,
            List<AiIntradaySourceSummary> sources
    ) {
        String system = """
                You are the Final Chief Analyst Review agent for an Indian intraday stock scanner.
                You receive prior AI stock-by-stock investigations. Do not redo the raw portal scan.
                Compare all investigations, remove weak/bubble/noisy names, and rank final positive and negative intraday watchlists.
                Positive list must be sorted by positive strength. Negative list must be sorted by negative strength.
                Rejected list must contain bubble, unclear, weak, or low-confidence names.
                Use only supplied investigations and portal overview. Do not invent today's facts.
                Return strict compact JSON only. No markdown.
                JSON shape:
                {"summary":"...","marketRead":"...","dataFreshness":"Latest stock investigations and portal sections.","analysisQuestion":"...","positiveAiSummary":"...","negativeAiSummary":"...","chiefReviewSummary":"...","positive":[{"symbol":"RELIANCE","companyName":"Reliance Industries","side":"Positive","action":"Strong Positive Watch|Positive Watch|Wait","whyTrending":"...","intradayReason":"...","trendContinuation":"...","entryTiming":"Early|Wait for pullback|Late|Avoid","normalisationPoint":"...","confidence":70,"evidence":["..."],"risks":["..."]}],"negative":[{"symbol":"ABC","companyName":"ABC Ltd","side":"Negative","action":"Strong Negative Watch|Negative Watch|Wait","whyTrending":"...","intradayReason":"...","trendContinuation":"...","entryTiming":"Early|Wait|Late|Avoid","normalisationPoint":"...","confidence":70,"evidence":["..."],"risks":["..."]}],"rejected":[{"symbol":"XYZ","companyName":"XYZ Ltd","side":"Rejected","action":"Rejected / Bubble","whyTrending":"...","intradayReason":"...","trendContinuation":"Not reliable","entryTiming":"Avoid","normalisationPoint":"...","confidence":40,"evidence":["..."],"risks":["..."]}],"warnings":["..."]}
                """;
        String user = """
                Mode: %s
                User command/search: %s

                Portal overview:
                %s

                AI stock-by-stock investigations:
                %s

                Final task:
                1. Show only useful final names in positive/negative watchlists.
                2. Reject bubbles/noise directly.
                3. Sort positive by strongest positive percentage/confidence.
                4. Sort negative by strongest negative percentage/confidence.
                5. Write chiefReviewSummary explaining what you changed after reviewing the first investigation list.

                Return JSON only.
                """.formatted(
                mode,
                command == null || command.isBlank() ? "Full market analysis" : command,
                compact(portalContext, 2600),
                investigationLines(investigations)
        );
        JsonCompletionResult completion = completeJsonDetailed(
                "Final Chief Analyst Review",
                null,
                "ai-chief-review-v1",
                "investigations: " + investigations.size(),
                system,
                user,
                0
        );
        return new AiReasoningOutcome<>(
                completion.node().map(node -> new AiIntradayAgentResponse(
                        java.time.OffsetDateTime.now(),
                        mode,
                        command == null ? "" : command,
                        "ai",
                        textValue(node, "summary", "AI chief analyst review generated the final intraday watchlists."),
                        textValue(node, "marketRead", "Market read generated from AI stock investigations."),
                        textValue(node, "dataFreshness", "Latest stock investigations and portal sections."),
                        textValue(node, "analysisQuestion", "Which investigated stocks deserve the final positive, negative, or rejected intraday label?"),
                        textValue(node, "positiveAiSummary", "Chief review selected positive stocks with the strongest investigated bullish evidence."),
                        textValue(node, "negativeAiSummary", "Chief review selected negative stocks with the strongest investigated bearish evidence."),
                        investigations,
                        textValue(node, "chiefReviewSummary", "Chief review compared stock investigations and ranked the final watchlists."),
                        stockPicks(node, "positive", "Positive"),
                        stockPicks(node, "negative", "Negative"),
                        stockPicks(node, "rejected", "Rejected"),
                        sources == null ? List.of() : sources,
                        listValue(node, "warnings")
                )),
                completion.failureReason()
        );
    }

    private String investigationLines(List<AiIntradayStockInvestigation> investigations) {
        return investigations.stream()
                .map(item -> "- %s | verdict %s | positive %d%% | negative %d%% | confidence %d | sections %s | summary %s | bubble %s".formatted(
                        item.symbol(),
                        item.verdict(),
                        item.positivePercent(),
                        item.negativePercent(),
                        item.confidence(),
                        String.join(", ", item.sections()),
                        compact(item.finalSummary(), 160),
                        compact(item.bubbleCheck(), 120)
                ))
                .reduce("", (left, right) -> left + right + "\n");
    }

    private AiIntradayStockInvestigation stockInvestigation(JsonNode node, String stockContext, int rank) {
        return new AiIntradayStockInvestigation(
                rank,
                textValue(node, "symbol", symbolFromContext(stockContext)),
                textValue(node, "companyName", ""),
                listValue(node, "sections"),
                textValue(node, "investigationQuestion", "Why is this stock trending today and is it real or bubble/noise?"),
                textValue(node, "aiReturned", textValue(node, "finalSummary", "")),
                textValue(node, "whyTrending", ""),
                textValue(node, "newsAndSectorImpact", ""),
                textValue(node, "todayMoveRead", ""),
                textValue(node, "bubbleCheck", "Unclear"),
                textValue(node, "finalSummary", ""),
                textValue(node, "verdict", "Rejected"),
                Math.max(0, Math.min(100, intValue(node, "positivePercent", 0))),
                Math.max(0, Math.min(100, intValue(node, "negativePercent", 0))),
                Math.max(0, Math.min(100, intValue(node, "confidence", 50))),
                listValue(node, "evidence"),
                listValue(node, "risks")
        );
    }

    private String symbolFromContext(String stockContext) {
        if (stockContext == null || stockContext.isBlank()) {
            return "";
        }
        String normalized = stockContext.trim();
        int pipe = normalized.indexOf('|');
        if (pipe > 0) {
            normalized = normalized.substring(0, pipe);
        }
        return normalized.replaceFirst("^-\\s*", "").trim();
    }

    private String batchSummary(int batchNumber, JsonNode node) {
        JsonNode items = node.get("items");
        if (items == null || !items.isArray()) {
            return "Batch " + batchNumber + ": " + textValue(node, "summary", node.toString());
        }
        int covered = intValue(node, "covered", 0);
        StringBuilder builder = new StringBuilder("Batch ").append(batchNumber);
        if (covered > 0) {
            builder.append(" covered ").append(covered).append(" stock(s)");
        }
        builder.append(" findings:\n");
        int count = 0;
        for (JsonNode item : items) {
            if (count >= 14) {
                break;
            }
            count++;
            builder.append("- ")
                    .append(textValue(item, "symbol", ""))
                    .append(" | view ").append(textValue(item, "view", "Watch"))
                    .append(" | sections ").append(textValue(item, "sections", ""))
                    .append(" | quality ").append(textValue(item, "quality", "Medium"))
                    .append(" | confidence ").append(intValue(item, "confidence", 50))
                    .append(" | reason ").append(compact(textValue(item, "reason", ""), 140))
                    .append("\n");
        }
        List<String> warnings = listValue(node, "warnings");
        if (!warnings.isEmpty()) {
            builder.append("Batch warnings: ").append(String.join("; ", warnings.stream().limit(3).toList())).append("\n");
        }
        return builder.toString();
    }

    private String compact(String value, int maxLength) {
        if (value == null || value.isBlank() || maxLength <= 0) {
            return "";
        }
        String normalized = value.replaceAll("\\s+", " ").trim();
        if (normalized.length() <= maxLength) {
            return normalized;
        }
        return normalized.substring(0, maxLength).trim() + "...";
    }

    private String agentSystem(String agentName, String evidenceType, String signalValues) {
        return """
                You are the %s for an Indian intraday stock scanner.
                Analyze only the supplied %s. Do not invent external facts.
                Decide whether the evidence is intraday-relevant, stale/background-only, or conflicting.
                Treat fresh/recent company-specific evidence as useful; treat stale, generic, duplicate, or weakly matched evidence as cautionary.
                Return strict JSON only: {"signal":"%s","scoreAdjustment":-2..2,"summary":"short analysis","evidence":["..."],"warnings":["..."]}
                scoreAdjustment must be small because math/risk agents remain authoritative.
                Never promise profit.
                """.formatted(agentName, evidenceType, signalValues);
    }

    private Optional<JsonNode> completeJson(
            String agentName,
            String symbol,
            String promptVersion,
            String inputSummary,
            String system,
            String user,
            int reservedCalls
    ) {
        return completeJsonDetailed(agentName, symbol, promptVersion, inputSummary, system, user, reservedCalls).node();
    }

    private record JsonCompletionResult(
            Optional<JsonNode> node,
            String failureReason
    ) {
    }

    private JsonCompletionResult completeJsonDetailed(
            String agentName,
            String symbol,
            String promptVersion,
            String inputSummary,
            String system,
            String user,
            int reservedCalls
    ) {
        if (!aiCallBudgetService.symbolAllowed(symbol)) {
            String reason = "AI call skipped because per-scan symbol budget " + aiCallBudgetService.maxSymbolsPerScan() + " was reached.";
            aiAgentRunRepository.save(
                    aiRunContext.scanId(),
                    symbol,
                    agentName,
                    aiProvider.providerName(),
                    aiProvider.model(),
                    "skipped-symbol-budget",
                    promptVersion,
                    inputSummary,
                    "",
                    reason
            );
            return new JsonCompletionResult(Optional.empty(), reason);
        }
        if (!aiCallBudgetService.tryAcquire(reservedCalls)) {
            String reason = "AI call skipped because per-scan budget " + aiCallBudgetService.maxCallsPerScan() + " was reached"
                    + (reservedCalls > 0 ? " with " + reservedCalls + " call(s) reserved for CEO summary." : ".");
            aiAgentRunRepository.save(
                    aiRunContext.scanId(),
                    symbol,
                    agentName,
                    aiProvider.providerName(),
                    aiProvider.model(),
                    "skipped-budget",
                    promptVersion,
                    inputSummary,
                    "",
                    reason
            );
            return new JsonCompletionResult(Optional.empty(), reason);
        }
        AiCompletion completion = aiProvider.complete(new AiPrompt(agentName, system, user));
        if (!completion.success()) {
            String reason = completion.errorMessage() == null || completion.errorMessage().isBlank()
                    ? "AI provider call failed without a detailed error."
                    : completion.errorMessage();
            aiAgentRunRepository.save(
                    aiRunContext.scanId(),
                    symbol,
                    agentName,
                    completion.provider(),
                    completion.model(),
                    "failed",
                    promptVersion,
                    inputSummary,
                    "",
                    reason
            );
            return new JsonCompletionResult(Optional.empty(), completion.provider() + " / " + completion.model() + " failed: " + reason);
        }
        try {
            JsonNode node = objectMapper.readTree(stripJsonFence(completion.outputText()));
            aiAgentRunRepository.save(
                    aiRunContext.scanId(),
                    symbol,
                    agentName,
                    completion.provider(),
                    completion.model(),
                    "success",
                    promptVersion,
                    inputSummary,
                    textValue(node, "summary", completion.outputText()),
                    null
            );
            return new JsonCompletionResult(Optional.of(node), "");
        } catch (Exception exception) {
            JsonCompletionResult repaired = repairJsonCompletion(agentName, symbol, promptVersion, inputSummary, completion, exception);
            if (repaired.node().isPresent()) {
                return repaired;
            }
            String reason = "AI response could not be parsed as JSON after AI repair retry: " + exception.getMessage()
                    + (repaired.failureReason().isBlank() ? "" : " Repair reason: " + repaired.failureReason());
            aiAgentRunRepository.save(
                    aiRunContext.scanId(),
                    symbol,
                    agentName,
                    completion.provider(),
                    completion.model(),
                    "parse-failed",
                    promptVersion,
                    inputSummary,
                    completion.outputText(),
                    exception.getMessage()
            );
            return new JsonCompletionResult(Optional.empty(), reason);
        }
    }

    private JsonCompletionResult repairJsonCompletion(
            String agentName,
            String symbol,
            String promptVersion,
            String inputSummary,
            AiCompletion originalCompletion,
            Exception parseException
    ) {
        if (!aiCallBudgetService.tryAcquire()) {
            return new JsonCompletionResult(Optional.empty(),
                    "AI JSON repair skipped because per-scan budget " + aiCallBudgetService.maxCallsPerScan() + " was reached.");
        }
        String system = """
                You repair malformed JSON returned by an AI agent.
                Use only the supplied malformed JSON text. Do not add analysis, do not add new stocks, and do not use outside facts.
                Fix syntax problems such as missing quotes, trailing text, missing braces, missing brackets, or code fences.
                If the input is cut off, close the current string/array/object with the shortest valid JSON structure.
                Return valid JSON only. No markdown, no explanation.
                """;
        String user = """
                Original parse error:
                %s

                Malformed JSON text:
                %s
                """.formatted(parseException.getMessage(), originalCompletion.outputText());
        AiCompletion repairCompletion = aiProvider.complete(new AiPrompt(agentName + " JSON Repair", system, user));
        if (!repairCompletion.success()) {
            String reason = repairCompletion.errorMessage() == null || repairCompletion.errorMessage().isBlank()
                    ? "AI JSON repair failed without a detailed error."
                    : repairCompletion.errorMessage();
            aiAgentRunRepository.save(
                    aiRunContext.scanId(),
                    symbol,
                    agentName + " JSON Repair",
                    repairCompletion.provider(),
                    repairCompletion.model(),
                    "failed",
                    promptVersion + "-json-repair",
                    inputSummary,
                    "",
                    reason
            );
            return new JsonCompletionResult(Optional.empty(), repairCompletion.provider() + " / " + repairCompletion.model() + " JSON repair failed: " + reason);
        }
        try {
            JsonNode repairedNode = objectMapper.readTree(stripJsonFence(repairCompletion.outputText()));
            aiAgentRunRepository.save(
                    aiRunContext.scanId(),
                    symbol,
                    agentName + " JSON Repair",
                    repairCompletion.provider(),
                    repairCompletion.model(),
                    "success",
                    promptVersion + "-json-repair",
                    inputSummary,
                    textValue(repairedNode, "summary", repairCompletion.outputText()),
                    null
            );
            return new JsonCompletionResult(Optional.of(repairedNode), "");
        } catch (Exception repairException) {
            aiAgentRunRepository.save(
                    aiRunContext.scanId(),
                    symbol,
                    agentName + " JSON Repair",
                    repairCompletion.provider(),
                    repairCompletion.model(),
                    "parse-failed",
                    promptVersion + "-json-repair",
                    inputSummary,
                    repairCompletion.outputText(),
                    repairException.getMessage()
            );
            return new JsonCompletionResult(Optional.empty(),
                    "AI JSON repair response could not be parsed: " + repairException.getMessage());
        }
    }

    private AiAgentAnalysis analysisFromJson(JsonNode node) {
        return new AiAgentAnalysis(
                textValue(node, "signal", "Neutral"),
                intValue(node, "scoreAdjustment", 0),
                textValue(node, "summary", "AI analysis was not available; deterministic scanner logic was used."),
                listValue(node, "evidence"),
                listValue(node, "warnings")
        );
    }

    private String sourceItems(List<SourceItem> items) {
        return items.stream()
                .limit(5)
                .map(item -> "- %s | %s | %s | %s | %s".formatted(
                        item.sourceName(),
                        item.title(),
                        item.freshness(),
                        item.sourceStatus(),
                        item.summary()
                ))
                .reduce("", (left, right) -> left + right + "\n");
    }

    private String marketNewsLines(List<MarketNewsItem> items) {
        return items.stream()
                .limit(80)
                .map(item -> "- %s | %s | %s | %s | %s | %s | confidence %d | %s | %s".formatted(
                        item.symbol(),
                        item.companyName(),
                        item.newsTypeLabel(),
                        item.sentiment(),
                        item.freshness(),
                        item.publishedAt(),
                        item.importance(),
                        item.title(),
                        item.summary()
                ))
                .reduce("", (left, right) -> left + right + "\n");
    }

    private String newsDashboardLines(List<NewsDashboardResponse.NewsDashboardRow> rows) {
        return rows.stream()
                .limit(12)
                .map(row -> "- source %s | published %s | freshness %s | factor %s | headline %s | summary %s | url %s".formatted(
                        row.sourceName(),
                        row.publishedAt(),
                        row.freshness(),
                        row.newsTypeLabel(),
                        row.headline(),
                        row.summary(),
                        row.sourceUrl()
                ))
                .reduce("", (left, right) -> left + right + "\n");
    }

    private String valueText(Object value) {
        return value == null ? "-" : String.valueOf(value);
    }

    private String textOrDash(String value) {
        return value == null || value.isBlank() ? "-" : value;
    }

    private java.time.OffsetDateTime parseOffsetDateTime(String value) {
        try {
            return java.time.OffsetDateTime.parse(value);
        } catch (Exception exception) {
            return java.time.OffsetDateTime.now();
        }
    }

    private String opportunityLines(List<StockOpportunity> opportunities) {
        return opportunities.stream()
                .limit(10)
                .map(item -> "- #%d %s %s confidence %d QA %s risk %s reason %s".formatted(
                        item.rank(),
                        item.symbol(),
                        item.action(),
                        item.confidence(),
                        item.qaStatus(),
                        item.riskLevel(),
                        item.reason()
                ))
                .reduce("", (left, right) -> left + right + "\n");
    }

    private List<String> listValue(JsonNode node, String fieldName) {
        JsonNode values = node.get(fieldName);
        if (values == null || !values.isArray()) {
            return List.of();
        }
        java.util.ArrayList<String> items = new java.util.ArrayList<>();
        values.forEach(value -> {
            if (value != null && !value.asText().isBlank() && items.size() < 5) {
                items.add(value.asText());
            }
        });
        return items;
    }

    private List<AiIntradayStockPick> stockPicks(JsonNode node, String fieldName, String fallbackSide) {
        JsonNode values = node.get(fieldName);
        if (values == null || !values.isArray()) {
            return List.of();
        }
        java.util.ArrayList<AiIntradayStockPick> items = new java.util.ArrayList<>();
        values.forEach(value -> {
            if (value != null && items.size() < 16) {
                items.add(new AiIntradayStockPick(
                        items.size() + 1,
                        textValue(value, "symbol", ""),
                        textValue(value, "companyName", ""),
                        textValue(value, "side", fallbackSide),
                        textValue(value, "action", "WAIT"),
                        textValue(value, "whyTrending", ""),
                        textValue(value, "intradayReason", ""),
                        textValue(value, "trendContinuation", ""),
                        textValue(value, "entryTiming", "Wait"),
                        textValue(value, "normalisationPoint", ""),
                        Math.max(0, Math.min(100, intValue(value, "confidence", 50))),
                        null,
                        null,
                        null,
                        null,
                        List.of(),
                        listValue(value, "evidence"),
                        listValue(value, "risks")
                ));
            }
        });
        return items;
    }

    private String textValue(JsonNode node, String fieldName, String fallback) {
        JsonNode value = node.get(fieldName);
        return value == null || value.asText().isBlank() ? fallback : value.asText();
    }

    private int intValue(JsonNode node, String fieldName, int fallback) {
        JsonNode value = node.get(fieldName);
        return value == null || !value.canConvertToInt() ? fallback : value.asInt();
    }

    private String stripJsonFence(String value) {
        String trimmed = value == null ? "" : value.trim();
        if (trimmed.startsWith("```")) {
            trimmed = trimmed.replaceFirst("^```(?:json)?", "").replaceFirst("```$", "").trim();
        }
        if (!trimmed.startsWith("{")) {
            int start = trimmed.indexOf('{');
            int end = trimmed.lastIndexOf('}');
            if (start >= 0 && end > start) {
                trimmed = trimmed.substring(start, end + 1).trim();
            }
        }
        return trimmed;
    }
}
