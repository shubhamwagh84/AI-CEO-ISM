package com.aiceo.ism.aiagent;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;

import com.aiceo.ism.ai.AiReasoningService;
import com.aiceo.ism.ai.AiReasoningService.AiReasoningOutcome;
import com.aiceo.ism.deals.InstitutionalDealItem;
import com.aiceo.ism.deals.InstitutionalDealService;
import com.aiceo.ism.deals.InstitutionalDealUploadResponse;
import com.aiceo.ism.deals.InstitutionalFlowInputService;
import com.aiceo.ism.deals.InstitutionalFlowUploadResponse;
import com.aiceo.ism.market.MarketContext;
import com.aiceo.ism.market.MarketService;
import com.aiceo.ism.market.ZerodhaQuoteResponse;
import com.aiceo.ism.market.ZerodhaQuoteService;
import com.aiceo.ism.marketmovers.MarketMoverCategoryResult;
import com.aiceo.ism.marketmovers.MarketMoverItem;
import com.aiceo.ism.marketmovers.MarketMoversResponse;
import com.aiceo.ism.marketmovers.MarketMoversService;
import com.aiceo.ism.signals.NewsDashboardResponse;
import com.aiceo.ism.signals.NewsDashboardService;
import com.aiceo.ism.signals.OiAnalysisRow;
import com.aiceo.ism.signals.OiAnalysisSnapshot;
import com.aiceo.ism.signals.OiAnalysisStorageService;
import com.aiceo.ism.scan.OfficialNiftyUniverseResult;
import com.aiceo.ism.scan.OfficialNiftyUniverseService;
import com.aiceo.ism.stocks.Stock;
import com.aiceo.ism.stocks.StocksService;

@Service
public class AiIntradayAgentService {
    private static final ZoneId INDIA_ZONE = ZoneId.of("Asia/Kolkata");
    private static final Pattern SYMBOL_TOKEN = Pattern.compile("\\b[A-Z][A-Z0-9&-]{1,14}\\b");
    private static final int MAX_FULL_MARKET_CANDIDATES = 220;
    private static final int AI_BATCH_SIZE = 35;
    private static final List<String> FULL_MARKET_SECTION_ORDER = List.of(
            "User Search",
            "OI Analysis",
            "Block Deal",
            "Bulk Deal",
            "Volume Shockers",
            "Top By Volume",
            "Top Gainers",
            "Top Losers",
            "Latest News",
            "Zerodha Quote"
    );

    private final MarketMoversService marketMoversService;
    private final InstitutionalDealService institutionalDealService;
    private final InstitutionalFlowInputService institutionalFlowInputService;
    private final OiAnalysisStorageService oiAnalysisStorageService;
    private final MarketService marketService;
    private final ZerodhaQuoteService quoteService;
    private final NewsDashboardService newsDashboardService;
    private final StocksService stocksService;
    private final OfficialNiftyUniverseService officialNiftyUniverseService;
    private final AiReasoningService aiReasoningService;
    private final AiIntradayAgentHistoryService historyService;

    public AiIntradayAgentService(
            MarketMoversService marketMoversService,
            InstitutionalDealService institutionalDealService,
            InstitutionalFlowInputService institutionalFlowInputService,
            OiAnalysisStorageService oiAnalysisStorageService,
            MarketService marketService,
            ZerodhaQuoteService quoteService,
            NewsDashboardService newsDashboardService,
            StocksService stocksService,
            OfficialNiftyUniverseService officialNiftyUniverseService,
            AiReasoningService aiReasoningService,
            AiIntradayAgentHistoryService historyService
    ) {
        this.marketMoversService = marketMoversService;
        this.institutionalDealService = institutionalDealService;
        this.institutionalFlowInputService = institutionalFlowInputService;
        this.oiAnalysisStorageService = oiAnalysisStorageService;
        this.marketService = marketService;
        this.quoteService = quoteService;
        this.newsDashboardService = newsDashboardService;
        this.stocksService = stocksService;
        this.officialNiftyUniverseService = officialNiftyUniverseService;
        this.aiReasoningService = aiReasoningService;
        this.historyService = historyService;
    }

    public AiIntradayAgentResponse analyze(AiIntradayAgentRequest request) {
        return run("ANALYZE", normalizeRequest(request));
    }

    public AiIntradayAgentResponse search(AiIntradayAgentRequest request) {
        return run("SEARCH", normalizeRequest(request));
    }

    private AiIntradayAgentResponse run(String mode, AiIntradayAgentRequest request) {
        String command = request.command();
        OffsetDateTime generatedAt = OffsetDateTime.now(INDIA_ZONE);
        List<AiIntradaySourceSummary> sources = new ArrayList<>();
        Map<String, AiIntradayCandidateContext> candidates = new LinkedHashMap<>();
        List<String> warnings = new ArrayList<>();

        MarketContext marketContext = safeMarketContext(warnings);
        if (marketContext != null) {
            sources.add(new AiIntradaySourceSummary("Market", marketContext.sourceStatus(), 1, marketContext.lastUpdated(), marketContext.marketBias()));
        }

        addNiftyCandidates(candidates, request, sources, warnings);
        addFnoCandidates(candidates, request, sources, warnings);

        MarketMoversResponse movers = safeMovers(warnings);
        if (movers != null) {
            for (MarketMoverCategoryResult category : movers.categories()) {
                sources.add(new AiIntradaySourceSummary(category.label(), category.sourceStatus(), category.items().size(), category.fetchedAt(), category.message()));
                if (includeMoverCategory(request, category)) {
                    addMoverCandidates(candidates, category);
                }
            }
        }

        InstitutionalDealUploadResponse bulkDeals = request.includeBulkDealSource() ? safeDeals("BULK_DEAL", warnings) : null;
        InstitutionalDealUploadResponse blockDeals = request.includeBlockDealSource() ? safeDeals("BLOCK_DEAL", warnings) : null;
        if (request.includeBulkDealSource()) addDeals(candidates, bulkDeals, "Bulk Deal");
        if (request.includeBlockDealSource()) addDeals(candidates, blockDeals, "Block Deal");
        if (bulkDeals != null) sources.add(new AiIntradaySourceSummary("Bulk Deals", "saved", bulkDeals.uniqueSymbolCount(), bulkDeals.uploadedAt(), "Latest uploaded bulk deal symbols."));
        if (blockDeals != null) sources.add(new AiIntradaySourceSummary("Block Deals", "saved", blockDeals.uniqueSymbolCount(), blockDeals.uploadedAt(), "Latest uploaded block deal symbols."));

        InstitutionalFlowUploadResponse flow = safeFlow(warnings);
        if (flow != null) {
            sources.add(new AiIntradaySourceSummary("FII/DII Flow", "saved", flow.recordCount(), flow.uploadedAt(), "FII net " + round(flow.fiiNetValueCrore()) + " cr, DII net " + round(flow.diiNetValueCrore()) + " cr."));
        }

        OiAnalysisSnapshot oiSnapshot = oiAnalysisStorageService.latestToday();
        sources.add(new AiIntradaySourceSummary("OI Analysis", oiSnapshot.rowCount() > 0 ? "saved-today" : "missing", oiSnapshot.rowCount(), oiSnapshot.savedAt(), "Latest OI rows saved for today."));
        if (request.includeOiStockSource()) {
            addOiCandidates(candidates, oiSnapshot);
        }

        addCommandCandidates(candidates, command, warnings);
        enrichStocks(candidates);
        if (candidates.isEmpty()) {
            throw new IllegalArgumentException("No AI Agent stock universe was created. Select at least one source checkbox or type a stock symbol/search command.");
        }

        List<String> newsSymbols = fullMarketCandidates(candidates).stream()
                .map(candidate -> candidate.symbol)
                .limit(80)
                .toList();
        NewsDashboardResponse news = safeNews(newsSymbols, warnings);
        if (news != null) {
            sources.add(new AiIntradaySourceSummary("Latest News", news.sourceStatus(), news.rows().size(), news.generatedAt(), "Google RSS/news checked for selected trending symbols."));
            addNewsEvidence(candidates, news);
        }

        String portalContext = contextText(mode, command, marketContext, flow, oiSnapshot, sources, candidates, news);
        List<String> stockContexts = stockInvestigationContexts(candidates);
        warnings.add("AI investigated " + stockContexts.size() + " unique stock case(s) one by one before final chief review.");
        warnings.add("Each stock carries its section list, such as Top Gainers, Top By Volume, OI Analysis, Bulk Deal, Block Deal, Volume Shockers, Latest News.");
        aiReasoningService.resetCallBudget();
        AiReasoningOutcome<AiIntradayAgentResponse> aiOutcome = aiReasoningService.investigateStocksThenChiefReview(mode, command, portalContext, stockContexts, sources);
        return aiOutcome.value()
                .map(response -> enrichAiResponse(response, candidates, sources, warnings))
                .map(historyService::save)
                .orElseThrow(() -> new IllegalStateException(aiFailureMessage(aiOutcome.failureReason())));
    }

    private AiIntradayAgentRequest normalizeRequest(AiIntradayAgentRequest request) {
        if (request == null) {
            return new AiIntradayAgentRequest("", false, true, true, false, true, true, true, true, true);
        }
        return request;
    }

    private void addNiftyCandidates(Map<String, AiIntradayCandidateContext> candidates,
                                    AiIntradayAgentRequest request,
                                    List<AiIntradaySourceSummary> sources,
                                    List<String> warnings) {
        if (!request.includeNiftySource()) return;
        try {
            OfficialNiftyUniverseResult nifty = officialNiftyUniverseService.select(50);
            for (Stock stock : nifty.stocks()) {
                String symbol = normalize(stock.symbol());
                if (symbol.isBlank()) continue;
                AiIntradayCandidateContext candidate = candidate(candidates, symbol);
                candidate.companyName = first(candidate.companyName, stock.companyName());
                candidate.sources.add("Nifty Stocks");
                candidate.evidence.add(nifty.indexName() + " member from official/index universe.");
            }
            sources.add(new AiIntradaySourceSummary("Nifty Stocks", nifty.officialSourceUsed() ? "official" : "fallback", nifty.stocks().size(), OffsetDateTime.now(INDIA_ZONE), nifty.summary()));
        } catch (RuntimeException exception) {
            warnings.add("Nifty source failed: " + exception.getMessage());
        }
    }

    private void addFnoCandidates(Map<String, AiIntradayCandidateContext> candidates,
                                  AiIntradayAgentRequest request,
                                  List<AiIntradaySourceSummary> sources,
                                  List<String> warnings) {
        if (!request.includeFnoStockSource()) return;
        try {
            List<String> symbols = institutionalDealService.latestSymbols("FNO_STOCK");
            for (String rawSymbol : symbols) {
                String symbol = normalize(rawSymbol);
                if (symbol.isBlank()) continue;
                AiIntradayCandidateContext candidate = candidate(candidates, symbol);
                candidate.sources.add("F&O Stocks");
                candidate.evidence.add("F&O stock universe symbol.");
            }
            sources.add(new AiIntradaySourceSummary("F&O Stocks", "saved", symbols.size(), OffsetDateTime.now(INDIA_ZONE), "Latest uploaded F&O stock symbols."));
        } catch (RuntimeException exception) {
            warnings.add("F&O source failed: " + exception.getMessage());
        }
    }

    private boolean includeMoverCategory(AiIntradayAgentRequest request, MarketMoverCategoryResult category) {
        String code = normalize(category.category()).replace("_", "-");
        String label = category.label() == null ? "" : category.label().toLowerCase(Locale.ROOT);
        if (code.contains("GAIN") || label.contains("gainer")) return request.includeTopGainerSource();
        if (code.contains("LOS") || label.contains("loser")) return request.includeTopLoserSource();
        if (code.contains("VOLUME-SHOCK") || label.contains("volume shock")) return request.includeVolumeShockerSource();
        if (code.contains("TOP-VOLUME") || label.contains("top by volume") || label.contains("highest-volume")) return request.includeTopVolumeSource();
        return true;
    }

    private void addMoverCandidates(Map<String, AiIntradayCandidateContext> candidates, MarketMoverCategoryResult category) {
        String source = category.label();
        for (MarketMoverItem item : category.items().stream().limit(80).toList()) {
            String symbol = normalize(item.matchedSymbol());
            if (symbol.isBlank()) continue;
            AiIntradayCandidateContext candidate = candidate(candidates, symbol);
            candidate.companyName = first(candidate.companyName, item.companyName());
            candidate.sources.add(source);
            candidate.currentPrice = item.marketPriceValue() == null ? candidate.currentPrice : item.marketPriceValue();
            candidate.changePercent = item.changePercent() == null ? candidate.changePercent : item.changePercent();
            candidate.volume = item.volumeValue() == null ? candidate.volume : item.volumeValue();
            candidate.evidence.add(source + " rank #" + item.rank() + ", price " + text(item.marketPrice()) + ", change " + text(item.changeText()) + ", volume " + text(item.volume()) + ".");
        }
    }

    private void addDeals(Map<String, AiIntradayCandidateContext> candidates, InstitutionalDealUploadResponse deals, String label) {
        if (deals == null) return;
        for (InstitutionalDealItem item : deals.records().stream().limit(120).toList()) {
            String symbol = normalize(item.symbol());
            if (symbol.isBlank()) continue;
            AiIntradayCandidateContext candidate = candidate(candidates, symbol);
            candidate.sources.add(label);
            candidate.evidence.add(label + " uploaded row #" + item.rowIndex() + ".");
        }
    }

    private void addOiCandidates(Map<String, AiIntradayCandidateContext> candidates, OiAnalysisSnapshot snapshot) {
        for (OiAnalysisRow row : snapshot.rows().stream().limit(160).toList()) {
            String symbol = normalize(row.symbol());
            if (symbol.isBlank()) continue;
            AiIntradayCandidateContext candidate = candidate(candidates, symbol);
            candidate.sources.add("OI Analysis");
            candidate.oiChangePercent = row.changePercent();
            candidate.oiChange = row.changeInOi();
            candidate.currentPrice = row.underlyingValue() == null ? candidate.currentPrice : row.underlyingValue();
            candidate.volume = row.volume() == null ? candidate.volume : row.volume().longValue();
            candidate.evidence.add("OI change " + round(row.changePercent()) + "%, latest OI " + round(row.latestOi()) + ", previous OI " + round(row.previousOi()) + ".");
        }
    }

    private void addCommandCandidates(Map<String, AiIntradayCandidateContext> candidates, String command, List<String> warnings) {
        if (command == null || command.isBlank()) return;
        Matcher matcher = SYMBOL_TOKEN.matcher(command.toUpperCase(Locale.ROOT));
        Set<String> symbols = new LinkedHashSet<>();
        while (matcher.find()) {
            String token = normalize(matcher.group());
            if (!Set.of("BUY", "SELL", "WHY", "TODAY", "STOCK", "ANALYZE", "SEARCH").contains(token)) {
                symbols.add(token);
            }
        }
        if (symbols.isEmpty()) {
            try {
                stocksService.searchStocks(command, 5).forEach(stock -> symbols.add(normalize(stock.symbol())));
            } catch (RuntimeException exception) {
                warnings.add("Stock search warning: " + exception.getMessage());
            }
        }
        symbols.forEach(symbol -> candidate(candidates, symbol).sources.add("User Search"));
    }

    private void enrichStocks(Map<String, AiIntradayCandidateContext> candidates) {
        try {
            List<Stock> stocks = stocksService.findStocksBySymbols(new ArrayList<>(candidates.keySet()));
            for (Stock stock : stocks) {
                AiIntradayCandidateContext candidate = candidates.get(normalize(stock.symbol()));
                if (candidate != null) {
                    candidate.companyName = first(candidate.companyName, stock.companyName());
                }
            }
        } catch (RuntimeException ignored) {
        }
    }

    private void enrichQuotes(Map<String, AiIntradayCandidateContext> candidates, List<String> warnings) {
        List<String> symbols = candidates.keySet().stream().limit(180).toList();
        try {
            Map<String, ZerodhaQuoteResponse> quotes = quoteService.quotes(symbols, "NSE");
            for (Map.Entry<String, ZerodhaQuoteResponse> entry : quotes.entrySet()) {
                AiIntradayCandidateContext candidate = candidates.get(normalize(entry.getKey()));
                ZerodhaQuoteResponse quote = entry.getValue();
                if (candidate == null || quote == null) continue;
                candidate.sources.add("Zerodha Quote");
                candidate.currentPrice = quote.lastPrice() == null ? candidate.currentPrice : quote.lastPrice();
                candidate.previousClose = quote.close() == null ? candidate.previousClose : quote.close();
                candidate.volume = quote.volume() == null ? candidate.volume : quote.volume();
                candidate.changePercent = quote.lastPrice() != null && quote.close() != null && quote.close() != 0
                        ? ((quote.lastPrice() - quote.close()) * 100) / quote.close()
                        : candidate.changePercent;
                candidate.evidence.add("Zerodha quote price " + round(quote.lastPrice()) + ", prev close " + round(quote.close()) + ", volume " + value(quote.volume()) + ", status " + quote.sourceStatus() + ".");
            }
        } catch (RuntimeException exception) {
            warnings.add("Zerodha quote enrichment failed: " + exception.getMessage());
        }
    }

    private void addNewsEvidence(Map<String, AiIntradayCandidateContext> candidates, NewsDashboardResponse news) {
        for (NewsDashboardResponse.NewsDashboardRow row : news.rows().stream().limit(80).toList()) {
            AiIntradayCandidateContext candidate = candidates.get(normalize(row.symbol()));
            if (candidate == null) continue;
            candidate.sources.add("Latest News");
            candidate.evidence.add("News: " + row.headline() + " (" + row.freshness() + ", " + row.sourceName() + ").");
        }
    }

    private String contextText(String mode, String command, MarketContext market, InstitutionalFlowUploadResponse flow,
                               OiAnalysisSnapshot oi, List<AiIntradaySourceSummary> sources,
                               Map<String, AiIntradayCandidateContext> candidates, NewsDashboardResponse news) {
        StringBuilder builder = new StringBuilder();
        builder.append("Generated at ").append(OffsetDateTime.now(INDIA_ZONE)).append(". Mode ").append(mode).append(".\n");
        builder.append("Freshness policy: use today's saved/live portal data and latest RSS/news only; reject stale or weak evidence.\n");
        builder.append("Analysis expectation: do not summarize tables only. Investigate why each candidate is active today, connect OI/volume/deals/news/price/market context, and reject weak moves.\n");
        builder.append("If a stock has no clear portal-backed reason, say the cause is unclear instead of inventing news.\n");
        if (market != null) {
            builder.append("Market: bias ").append(market.marketBias())
                    .append(", risk ").append(market.riskEnvironment())
                    .append(", preferred side ").append(market.preferredSide())
                    .append(", Nifty ").append(round(market.niftyChangePercent()))
                    .append("%, BankNifty ").append(round(market.bankNiftyChangePercent()))
                    .append("%, source ").append(market.sourceStatus()).append(".\n");
        }
        if (flow != null) {
            builder.append("FII/DII: FII net ").append(round(flow.fiiNetValueCrore()))
                    .append(" cr, DII net ").append(round(flow.diiNetValueCrore()))
                    .append(" cr, total ").append(round(flow.totalNetValueCrore())).append(" cr.\n");
        }
        builder.append("OI snapshot rows: ").append(oi.rowCount()).append(", saved at ").append(oi.savedAt()).append(".\n");
        builder.append("Full candidate universe size: ").append(candidates.size())
                .append(". AI investigates each stock case first and then creates one final chief analyst review.\n");
        builder.append("Sources: ");
        sources.forEach(source -> builder.append(source.source()).append(" ").append(source.status()).append(" count ").append(source.itemCount()).append("; "));
        builder.append("\nCandidate stock context for AI investigation:\n");
        rankedCandidates(candidates).stream()
                .limit(60)
                .forEach(candidate -> builder.append(stockInvestigationLine(candidate)).append("\n"));
        if (news != null) {
            builder.append("News rows checked: ").append(news.rows().size()).append(", source ").append(news.sourceStatus()).append(".\n");
        }
        return builder.toString();
    }

    private List<String> batchContexts(Map<String, AiIntradayCandidateContext> candidates) {
        List<AiIntradayCandidateContext> ranked = fullMarketCandidates(candidates).stream()
                .limit(MAX_FULL_MARKET_CANDIDATES)
                .toList();
        List<String> batches = new ArrayList<>();
        for (int index = 0; index < ranked.size(); index += AI_BATCH_SIZE) {
            List<AiIntradayCandidateContext> batch = ranked.subList(index, Math.min(index + AI_BATCH_SIZE, ranked.size()));
            StringBuilder builder = new StringBuilder();
            builder.append("Batch ").append((index / AI_BATCH_SIZE) + 1)
                    .append(" of ").append((ranked.size() + AI_BATCH_SIZE - 1) / AI_BATCH_SIZE)
                    .append(". Analyze every stock in this batch; do not only pick the top row.\n");
            for (AiIntradayCandidateContext candidate : batch) {
                builder.append(candidateLine(candidate, 6)).append("\n");
            }
            batches.add(builder.toString());
        }
        return batches;
    }

    private List<String> stockInvestigationContexts(Map<String, AiIntradayCandidateContext> candidates) {
        return fullMarketCandidates(candidates).stream()
                .limit(MAX_FULL_MARKET_CANDIDATES)
                .map(this::stockInvestigationLine)
                .toList();
    }

    private String stockInvestigationLine(AiIntradayCandidateContext candidate) {
        String sections = candidate.sources.isEmpty() ? "Portal candidate" : String.join(", ", candidate.sources);
        String evidence = candidate.evidence.isEmpty()
                ? "No extra stored evidence beyond section membership."
                : String.join(" ", candidate.evidence.stream().limit(6).toList());
        return candidate.symbol
                + " | name " + text(candidate.companyName)
                + " | sections " + sections
                + " | OI% " + round(candidate.oiChangePercent)
                + " | evidence " + evidence;
    }

    private String candidateLine(AiIntradayCandidateContext candidate, int evidenceLimit) {
        return "- " + candidate.symbol
                + " | name " + text(candidate.companyName)
                + " | sections " + String.join(", ", candidate.sources)
                + " | price " + round(candidate.currentPrice)
                + " | change% " + round(candidate.changePercent)
                + " | volume " + value(candidate.volume)
                + " | OI% " + round(candidate.oiChangePercent)
                + " | evidence " + String.join(" ", candidate.evidence.stream().limit(evidenceLimit).toList());
    }

    private List<AiIntradayCandidateContext> rankedCandidates(Map<String, AiIntradayCandidateContext> candidates) {
        return candidates.values().stream()
                .sorted(Comparator
                        .comparingInt((AiIntradayCandidateContext item) -> Math.max(item.positiveScore(), item.negativeScore()))
                        .reversed()
                        .thenComparing(item -> item.symbol))
                .toList();
    }

    private List<AiIntradayCandidateContext> fullMarketCandidates(Map<String, AiIntradayCandidateContext> candidates) {
        Map<String, AiIntradayCandidateContext> selected = new LinkedHashMap<>();
        List<AiIntradayCandidateContext> ranked = rankedCandidates(candidates);

        for (String section : FULL_MARKET_SECTION_ORDER) {
            ranked.stream()
                    .filter(candidate -> candidate.sources.contains(section))
                    .limit(45)
                    .forEach(candidate -> selected.putIfAbsent(candidate.symbol, candidate));
        }

        ranked.forEach(candidate -> selected.putIfAbsent(candidate.symbol, candidate));
        return selected.values().stream()
                .limit(MAX_FULL_MARKET_CANDIDATES)
                .toList();
    }

    private AiIntradayAgentResponse enrichAiResponse(AiIntradayAgentResponse response,
                                                     Map<String, AiIntradayCandidateContext> candidates,
                                                     List<AiIntradaySourceSummary> sources, List<String> warnings) {
        return new AiIntradayAgentResponse(
                response.generatedAt(),
                response.mode(),
                response.query(),
                response.sourceStatus(),
                response.summary(),
                response.marketRead(),
                response.dataFreshness(),
                response.analysisQuestion(),
                response.positiveAiSummary(),
                response.negativeAiSummary(),
                response.stockInvestigations(),
                response.chiefReviewSummary(),
                enrichPicks(response.positive(), candidates),
                enrichPicks(response.negative(), candidates),
                enrichPicks(response.rejected(), candidates),
                sources,
                mergedWarnings(response.warnings(), warnings)
        );
    }

    private List<String> mergedWarnings(List<String> aiWarnings, List<String> localWarnings) {
        List<String> merged = new ArrayList<>();
        if (aiWarnings != null) {
            aiWarnings.stream().filter(item -> item != null && !item.isBlank()).forEach(merged::add);
        }
        if (localWarnings != null) {
            localWarnings.stream().filter(item -> item != null && !item.isBlank() && !merged.contains(item)).forEach(merged::add);
        }
        return merged;
    }

    private List<AiIntradayStockPick> enrichPicks(List<AiIntradayStockPick> picks, Map<String, AiIntradayCandidateContext> candidates) {
        List<AiIntradayStockPick> enriched = new ArrayList<>();
        int rank = 0;
        for (AiIntradayStockPick pick : picks) {
            AiIntradayCandidateContext candidate = candidates.get(normalize(pick.symbol()));
            rank++;
            enriched.add(new AiIntradayStockPick(
                    rank,
                    pick.symbol(),
                    first(pick.companyName(), candidate == null ? "" : candidate.companyName),
                    pick.side(),
                    pick.action(),
                    pick.whyTrending(),
                    pick.intradayReason(),
                    pick.trendContinuation(),
                    pick.entryTiming(),
                    pick.normalisationPoint(),
                    pick.confidence(),
                    candidate == null ? pick.currentPrice() : candidate.currentPrice,
                    candidate == null ? pick.changePercent() : candidate.changePercent,
                    candidate == null ? pick.volume() : candidate.volume,
                    candidate == null ? pick.oiChangePercent() : candidate.oiChangePercent,
                    candidate == null ? pick.sources() : new ArrayList<>(candidate.sources),
                    pick.evidence().isEmpty() && candidate != null ? candidate.evidence.stream().limit(5).toList() : pick.evidence(),
                    pick.risks()
            ));
        }
        return enriched;
    }

    private String aiFailureMessage(String failureReason) {
        String reason = failureReason == null || failureReason.isBlank()
                ? "AI provider did not return a usable response."
                : failureReason;
        return "AI Agent reasoning failed. No deterministic fallback was used. " + reason;
    }

    private MarketContext safeMarketContext(List<String> warnings) {
        try {
            return marketService.context();
        } catch (RuntimeException exception) {
            warnings.add("Market context unavailable: " + exception.getMessage());
            return null;
        }
    }

    private MarketMoversResponse safeMovers(List<String> warnings) {
        try {
            return marketMoversService.all(true);
        } catch (RuntimeException exception) {
            warnings.add("Market movers refresh failed: " + exception.getMessage());
            return null;
        }
    }

    private InstitutionalDealUploadResponse safeDeals(String type, List<String> warnings) {
        try {
            return institutionalDealService.latest(type);
        } catch (RuntimeException exception) {
            warnings.add(type + " unavailable: " + exception.getMessage());
            return null;
        }
    }

    private InstitutionalFlowUploadResponse safeFlow(List<String> warnings) {
        try {
            return institutionalFlowInputService.latest();
        } catch (RuntimeException exception) {
            warnings.add("FII/DII flow unavailable: " + exception.getMessage());
            return null;
        }
    }

    private NewsDashboardResponse safeNews(List<String> symbols, List<String> warnings) {
        if (symbols.isEmpty()) return null;
        try {
            return newsDashboardService.dashboard(Math.min(80, symbols.size()), String.join(",", symbols));
        } catch (RuntimeException exception) {
            warnings.add("News context unavailable: " + exception.getMessage());
            return null;
        }
    }

    private AiIntradayCandidateContext candidate(Map<String, AiIntradayCandidateContext> candidates, String symbol) {
        return candidates.computeIfAbsent(normalize(symbol), AiIntradayCandidateContext::new);
    }

    private String normalize(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT).replace("NSE:", "").replace("-EQ", "").replace(" ", "");
    }

    private String first(String first, String second) {
        return first == null || first.isBlank() ? second == null ? "" : second : first;
    }

    private String text(String value) {
        return value == null || value.isBlank() ? "-" : value;
    }

    private String value(Object value) {
        return value == null ? "-" : String.valueOf(value);
    }

    private String round(Double value) {
        return value == null ? "-" : String.format(Locale.US, "%.2f", value);
    }
}
