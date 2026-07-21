package com.aiceo.ism.scan;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.aiceo.ism.ai.AiCallBudgetService;
import com.aiceo.ism.ai.AiReasoningService;
import com.aiceo.ism.ai.AiRunContext;
import com.aiceo.ism.candidates.Candidate;
import com.aiceo.ism.candidates.CandidateSource;
import com.aiceo.ism.candidates.CandidateDiscoveryResult;
import com.aiceo.ism.candidates.CandidateDiscoveryService;
import com.aiceo.ism.deals.InstitutionalDealService;
import com.aiceo.ism.market.MarketContext;
import com.aiceo.ism.market.MarketService;
import com.aiceo.ism.market.MarketDataProvider;
import com.aiceo.ism.marketmovers.MarketMoversService;
import com.aiceo.ism.settings.AppSettingsService;
import com.aiceo.ism.signals.ZerodhaOptionsChainSnapshotService;
import com.aiceo.ism.stocks.Stock;
import com.aiceo.ism.stocks.StocksService;

@Service
public class ScanService {
    private static final String DISCLAIMER = "This is an AI-based market analysis tool for educational and informational purposes only. It does not guarantee profit and is not financial advice. Users must make their own trading decisions.";
    private static final int MIN_SCAN_UNIVERSE_SIZE = 20;
    private static final int MIN_FULL_ANALYSIS_CANDIDATES = 25;
    private static final int MAX_FULL_ANALYSIS_CANDIDATES = 80;

    private final StocksService stocksService;
    private final MarketService marketService;
    private final CandidateDiscoveryService candidateDiscoveryService;
    private final DynamicIntradayUniverseService dynamicUniverseService;
    private final OfficialNiftyUniverseService officialNiftyUniverseService;
    private final InstitutionalDealService institutionalDealService;
    private final MarketMoversService marketMoversService;
    private final CeoCommandInterpreter ceoCommandInterpreter;
    private final IntradayOpportunityBuilder opportunityBuilder;
    private final CeoRankingService ceoRankingService;
    private final ScanPersistenceService scanPersistenceService;
    private final MarketDataProvider marketDataProvider;
    private final ZerodhaOptionsChainSnapshotService optionsChainSnapshotService;
    private final AiRunContext aiRunContext;
    private final AiCallBudgetService aiCallBudgetService;
    private final AiReasoningService aiReasoningService;
    private final CeoSummaryService ceoSummaryService;
    private final AppSettingsService appSettingsService;
    private final String dataProvider;
    private final int defaultScanUniverseLimit;
    private final int defaultFullAnalysisParallelism;
    private final AtomicReference<ScanResult> latestResult = new AtomicReference<>();

    public ScanService(
            StocksService stocksService,
            MarketService marketService,
            CandidateDiscoveryService candidateDiscoveryService,
            DynamicIntradayUniverseService dynamicUniverseService,
            OfficialNiftyUniverseService officialNiftyUniverseService,
            InstitutionalDealService institutionalDealService,
            MarketMoversService marketMoversService,
            CeoCommandInterpreter ceoCommandInterpreter,
            IntradayOpportunityBuilder opportunityBuilder,
            CeoRankingService ceoRankingService,
            ScanPersistenceService scanPersistenceService,
            MarketDataProvider marketDataProvider,
            ZerodhaOptionsChainSnapshotService optionsChainSnapshotService,
            AiRunContext aiRunContext,
            AiCallBudgetService aiCallBudgetService,
            AiReasoningService aiReasoningService,
            CeoSummaryService ceoSummaryService,
            AppSettingsService appSettingsService,
            @Value("${app.scan.stock-universe-limit:200}") int scanUniverseLimit,
            @Value("${app.scan.full-analysis-parallelism:4}") int fullAnalysisParallelism,
            @Value("${app.market-data-provider}") String dataProvider
    ) {
        this.stocksService = stocksService;
        this.marketService = marketService;
        this.candidateDiscoveryService = candidateDiscoveryService;
        this.dynamicUniverseService = dynamicUniverseService;
        this.officialNiftyUniverseService = officialNiftyUniverseService;
        this.institutionalDealService = institutionalDealService;
        this.marketMoversService = marketMoversService;
        this.ceoCommandInterpreter = ceoCommandInterpreter;
        this.opportunityBuilder = opportunityBuilder;
        this.ceoRankingService = ceoRankingService;
        this.scanPersistenceService = scanPersistenceService;
        this.marketDataProvider = marketDataProvider;
        this.optionsChainSnapshotService = optionsChainSnapshotService;
        this.aiRunContext = aiRunContext;
        this.aiCallBudgetService = aiCallBudgetService;
        this.aiReasoningService = aiReasoningService;
        this.ceoSummaryService = ceoSummaryService;
        this.appSettingsService = appSettingsService;
        this.dataProvider = dataProvider;
        this.defaultScanUniverseLimit = Math.max(MIN_SCAN_UNIVERSE_SIZE, scanUniverseLimit);
        this.defaultFullAnalysisParallelism = Math.max(1, fullAnalysisParallelism);
    }

    public ScanResult latestResult() {
        ScanResult result = latestResult.get();
        if (result != null) {
            return result;
        }
        return scanPersistenceService.latestResult()
                .map(persistedResult -> {
                    latestResult.set(persistedResult);
                    return persistedResult;
                })
                .orElseGet(this::emptyResult);
    }

    public List<ScanHistoryItem> history() {
        return scanPersistenceService.history();
    }

    public ScanResult historyResult(String scanId) {
        return scanPersistenceService.findResult(scanId)
                .orElseThrow(() -> new IllegalArgumentException("Scan history result not found"));
    }

    public void deleteHistoryResult(String scanId) {
        scanPersistenceService.deleteResult(scanId);
        ScanResult current = latestResult.get();
        if (current != null && scanId.equals(current.scanId())) {
            latestResult.set(null);
        }
    }

    public ScanResult emptyResult() {
        return new ScanResult(
                null,
                "empty",
                ScanMetadata.empty(),
                0,
                dataProvider,
                null,
                List.of(),
                null,
                null,
                null,
                List.of(),
                null,
                DISCLAIMER
        );
    }

    public ScanResult runIntradayScan() {
        return runIntradayScan(new ScanRequest(null, null));
    }

    public ScanResult runIntradayScan(ScanRequest request) {
        return runIntradayScan(request, progress -> {
        });
    }

    public ScanResult runIntradayScan(ScanRequest request, Consumer<ScanProgressUpdate> progressConsumer) {
        ScanRequest normalizedRequest = request == null ? new ScanRequest(null, null) : request;
        return runIntradayScan(ceoCommandInterpreter.interpret(normalizedRequest), normalizedRequest, progressConsumer);
    }

    public ScanResult runIntradayScan(ScanCommandIntent intent) {
        return runIntradayScan(intent, progress -> {
        });
    }

    public ScanResult runIntradayScan(ScanCommandIntent intent, Consumer<ScanProgressUpdate> progressConsumer) {
        return runIntradayScan(intent, new ScanRequest(intent == null ? null : intent.normalizedCommand(), intent == null ? null : intent.limit()), progressConsumer);
    }

    private ScanResult runIntradayScan(ScanCommandIntent intent, ScanRequest request, Consumer<ScanProgressUpdate> progressConsumer) {
        Consumer<ScanProgressUpdate> progress = progressConsumer == null ? update -> {
        } : progressConsumer;
        OffsetDateTime now = OffsetDateTime.now();
        String scanId = UUID.randomUUID().toString();
        aiRunContext.setScanId(scanId);
        aiCallBudgetService.reset();
        try {
        progress.accept(new ScanProgressUpdate(8, "Loading live market context."));
        MarketContext context = marketService.context();
        int limit = intent.limit();
        String command = intent.normalizedCommand();
        List<Stock> stocks;
        String universeSummary;
        String universeStatus;
        boolean customScan = request != null && request.hasCustomSymbols();
        int scanUniverseLimit = scanUniverseLimit(limit, request);
        int fullAnalysisLimit = fullAnalysisLimit(limit, scanUniverseLimit);
        CandidateSource candidateSource;
        if (customScan) {
            progress.accept(new ScanProgressUpdate(15, "Resolving custom stock symbol list."));
            stocks = resolveCustomStocks(request.normalizedSymbols());
            universeSummary = "Custom symbol scan requested " + request.normalizedSymbols().size()
                    + " symbol(s); resolved " + stocks.size()
                    + " Zerodha equity instrument(s). Dynamic Universe is skipped because the user supplied the stock list directly.";
            universeStatus = "custom-symbol-list";
            candidateSource = CandidateSource.CUSTOM_SYMBOL;
        } else {
            progress.accept(new ScanProgressUpdate(15, "Building merged selected stock universe."));
            UniverseBuildResult mergedUniverse = buildMergedUniverse(request, scanUniverseLimit);
            progress.accept(new ScanProgressUpdate(
                    18,
                    "Ranking " + mergedUniverse.stocks().size() + " merged universe stock(s) with live market snapshots."
            ));
            DynamicUniverseResult universeResult = dynamicUniverseService.selectFromPool(
                    mergedUniverse.stocks(),
                    scanUniverseLimit,
                    fullAnalysisLimit,
                    "merged Nifty/deal universe",
                    mergedUniverse.summary(),
                    context
            );
            stocks = universeResult.stocks();
            universeSummary = "Merged scan universe requested " + scanUniverseLimit
                    + " stock(s); full agent analysis shortlist requested "
                    + universeResult.fullAnalysisLimit() + " stock(s). " + universeResult.summary();
            universeStatus = universeResult.dynamic() ? "merged-universe-live-ranked" : "merged-universe-configured";
            candidateSource = CandidateSource.SCAN_UNIVERSE;
        }
        progress.accept(new ScanProgressUpdate(25, customScan ? "Creating custom symbol candidates." : "Creating Dynamic Universe shortlist candidates."));
        CandidateDiscoveryResult discoveryResult = candidateDiscoveryService.discoverWithAudit(stocks, (candidateProgress, message) -> {
            int mappedProgress = 25 + Math.max(0, Math.min(100, candidateProgress)) * 40 / 100;
            progress.accept(new ScanProgressUpdate(mappedProgress, message));
        }, candidateSource);
        List<Candidate> candidates = discoveryResult.candidates();
        int fullAnalysisParallelism = fullAnalysisParallelism(candidates.size());
        progress.accept(new ScanProgressUpdate(65, "Running agent analysis for " + candidates.size()
                + " candidates with " + fullAnalysisParallelism + " worker(s)."));

        List<StockOpportunity> unranked;
        List<String> skippedCandidates = new ArrayList<>();
        marketDataProvider.prepareIntradayScan(stocks);
        try {
            prefetchOptionsData(candidates);
            AnalysisBatchResult analysisResult = analyzeCandidatesInParallel(
                    candidates,
                    context,
                    now,
                    scanId,
                    fullAnalysisParallelism,
                    progress
            );
            unranked = analysisResult.opportunities();
            skippedCandidates.addAll(analysisResult.skippedCandidates());
        } finally {
            marketDataProvider.finishIntradayScan();
        }

        if (unranked.isEmpty()) {
            String skippedDetail = skippedCandidates.isEmpty()
                    ? ""
                    : " First skipped reasons: " + String.join("; ", skippedCandidates.stream().limit(5).toList());
            throw new IllegalStateException(customScan
                    ? "No stocks could be analyzed because live Zerodha quote/candle data was unavailable for all custom symbols." + skippedDetail
                    : "No stocks could be analyzed because live Zerodha quote/candle data was unavailable for all merged Nifty/Bulk/Block universe candidates." + skippedDetail);
        }

        progress.accept(new ScanProgressUpdate(90, "Ranking opportunities."));
        List<StockOpportunity> rankedAll = ceoRankingService.rankAll(unranked);
        List<StockOpportunity> opportunities = rankedAll.stream().limit(limit).toList();
        ScanUniverseAudit universeAudit = buildUniverseAudit(stocks, candidates, rankedAll, opportunities, skippedCandidates);
        List<ScanOrchestrationStep> orchestrationSteps = orchestrationSteps(
                intent,
                universeStatus,
                universeSummary,
                candidates.size(),
                unranked.size(),
                opportunities.size(),
                skippedCandidates,
                fullAnalysisParallelism
        );

        ScanResult baseResult = new ScanResult(
                scanId,
                "completed",
                ScanMetadata.intraday(command, limit),
                stocks.size(),
                dataProvider,
                context,
                opportunities,
                now,
                discoveryResult.audits(),
                universeAudit,
                orchestrationSteps,
                null,
                DISCLAIMER
        );
        String ceoSummary = aiReasoningService.summarizeScan(baseResult)
                .filter(summary -> !summary.isBlank())
                .orElseGet(() -> ceoSummaryService.summarize(baseResult));
        ScanResult result = new ScanResult(
                baseResult.scanId(),
                baseResult.status(),
                baseResult.metadata(),
                baseResult.stocksScanned(),
                baseResult.dataProvider(),
                baseResult.marketContext(),
                baseResult.opportunities(),
                baseResult.lastUpdated(),
                baseResult.discoveryAudits(),
                baseResult.universeAudit(),
                baseResult.orchestrationSteps(),
                ceoSummary,
                baseResult.disclaimer()
        );
        progress.accept(new ScanProgressUpdate(96, "Saving scan result."));
        latestResult.set(result);
        scanPersistenceService.save(result);
        progress.accept(new ScanProgressUpdate(100, "Scan completed."));
        return result;
        } finally {
            aiRunContext.clear();
            aiCallBudgetService.clear();
        }
    }

    List<Stock> resolveCustomStocks(List<String> requestedSymbols) {
        if (requestedSymbols == null || requestedSymbols.isEmpty()) {
            return List.of();
        }
        Map<String, Stock> resolved = new LinkedHashMap<>();
        List<String> missing = new ArrayList<>();
        for (String requestedSymbol : requestedSymbols) {
            List<Stock> matches = stocksService.searchStocks(requestedSymbol, 5);
            Stock exact = matches.stream()
                    .filter(stock -> stock.symbol().equalsIgnoreCase(requestedSymbol))
                    .findFirst()
                    .orElse(matches.isEmpty() ? null : matches.get(0));
            if (exact == null) {
                missing.add(requestedSymbol);
            } else {
                resolved.putIfAbsent(exact.exchange() + ":" + exact.symbol().toUpperCase(), exact);
            }
        }
        if (resolved.isEmpty()) {
            throw new IllegalArgumentException("No custom symbols could be resolved in Zerodha instruments. Check symbols like RELIANCE,TCS,INFY and sync NSE/BSE instruments from Settings if needed.");
        }
        return new ArrayList<>(resolved.values());
    }

    UniverseBuildResult buildMergedUniverse(ScanRequest request, int scanUniverseLimit) {
        ScanRequest scanRequest = request == null ? new ScanRequest(null, null) : request;
        Map<String, Stock> uniqueBySymbol = new LinkedHashMap<>();
        int niftyCount = 0;
        int bulkInputCount = 0;
        int bulkAddedCount = 0;
        int blockInputCount = 0;
        int blockAddedCount = 0;
        int fnoInputCount = 0;
        int fnoAddedCount = 0;
        int topGainersInputCount = 0;
        int topGainersAddedCount = 0;
        int topLosersInputCount = 0;
        int topLosersAddedCount = 0;
        int volumeShockersInputCount = 0;
        int volumeShockersAddedCount = 0;
        int topVolumeInputCount = 0;
        int topVolumeAddedCount = 0;
        int oiInputCount = 0;
        int oiAddedCount = 0;
        String niftySummary = "Nifty source disabled.";

        if (scanRequest.includeNiftyUniverse()) {
            OfficialNiftyUniverseResult officialUniverse = officialNiftyUniverseService.select(scanUniverseLimit);
            niftySummary = officialUniverse.summary();
            for (Stock stock : officialUniverse.stocks()) {
                uniqueBySymbol.putIfAbsent(stock.symbol().toUpperCase(), stock);
            }
            niftyCount = officialUniverse.stocks().size();
        }

        if (scanRequest.includeBulkDealStocks()) {
            List<String> symbols = institutionalDealService.latestSymbols("BULK_DEAL");
            bulkInputCount = symbols.size();
            bulkAddedCount = addResolvedSymbols(uniqueBySymbol, symbols);
        }

        if (scanRequest.includeBlockDealStocks()) {
            List<String> symbols = institutionalDealService.latestSymbols("BLOCK_DEAL");
            blockInputCount = symbols.size();
            blockAddedCount = addResolvedSymbols(uniqueBySymbol, symbols);
        }

        if (scanRequest.includeFnoStockUniverse()) {
            List<String> symbols = institutionalDealService.latestSymbols("FNO_STOCK");
            fnoInputCount = symbols.size();
            fnoAddedCount = addResolvedSymbols(uniqueBySymbol, symbols);
        }

        if (scanRequest.includeTopGainersStocks()) {
            List<String> symbols = requiredMarketMoverSymbols("top-gainers", "Top Gainers");
            topGainersInputCount = symbols.size();
            topGainersAddedCount = addResolvedSymbols(uniqueBySymbol, symbols);
        }

        if (scanRequest.includeTopLosersStocks()) {
            List<String> symbols = requiredMarketMoverSymbols("top-losers", "Top Losers");
            topLosersInputCount = symbols.size();
            topLosersAddedCount = addResolvedSymbols(uniqueBySymbol, symbols);
        }

        if (scanRequest.includeVolumeShockerStocks()) {
            List<String> symbols = requiredMarketMoverSymbols("volume-shockers", "Volume Shockers");
            volumeShockersInputCount = symbols.size();
            volumeShockersAddedCount = addResolvedSymbols(uniqueBySymbol, symbols);
        }

        if (scanRequest.includeTopVolumeStocks()) {
            List<String> symbols = requiredMarketMoverSymbols("top-volume", "Top By Volume");
            topVolumeInputCount = symbols.size();
            topVolumeAddedCount = addResolvedSymbols(uniqueBySymbol, symbols);
        }

        if (scanRequest.includeOiStockUniverse()) {
            List<String> symbols = scanRequest.normalizedOiSymbols();
            oiInputCount = symbols.size();
            oiAddedCount = addResolvedSymbols(uniqueBySymbol, symbols);
        }

        if (uniqueBySymbol.isEmpty()) {
            throw new IllegalArgumentException("No scan universe sources produced stocks. Select Nifty, upload bulk/block/F&O stocks, refresh market movers, or enter custom symbols.");
        }

        String summary = "Merged universe sources: Nifty " + (scanRequest.includeNiftyUniverse() ? "enabled" : "disabled")
                + " (" + niftyCount + " stock(s)), Bulk Deals " + (scanRequest.includeBulkDealStocks() ? "enabled" : "disabled")
                + " (" + bulkInputCount + " symbol(s), " + bulkAddedCount + " new), Block Deals "
                + (scanRequest.includeBlockDealStocks() ? "enabled" : "disabled")
                + " (" + blockInputCount + " symbol(s), " + blockAddedCount + " new), F&O Stocks "
                + (scanRequest.includeFnoStockUniverse() ? "enabled" : "disabled")
                + " (" + fnoInputCount + " symbol(s), " + fnoAddedCount + " new), Top Gainers "
                + (scanRequest.includeTopGainersStocks() ? "enabled" : "disabled")
                + " (" + topGainersInputCount + " symbol(s), " + topGainersAddedCount + " new), Top Losers "
                + (scanRequest.includeTopLosersStocks() ? "enabled" : "disabled")
                + " (" + topLosersInputCount + " symbol(s), " + topLosersAddedCount + " new), Volume Shockers "
                + (scanRequest.includeVolumeShockerStocks() ? "enabled" : "disabled")
                + " (" + volumeShockersInputCount + " symbol(s), " + volumeShockersAddedCount + " new), Top By Volume "
                + (scanRequest.includeTopVolumeStocks() ? "enabled" : "disabled")
                + " (" + topVolumeInputCount + " symbol(s), " + topVolumeAddedCount + " new), OI Analysis "
                + (scanRequest.includeOiStockUniverse() ? "enabled" : "disabled")
                + " (" + oiInputCount + " symbol(s), " + oiAddedCount + " new). "
                + "Deduped final pre-quote universe has " + uniqueBySymbol.size()
                + " unique stock symbol(s). " + niftySummary;
        return new UniverseBuildResult(new ArrayList<>(uniqueBySymbol.values()), summary);
    }

    private List<String> requiredMarketMoverSymbols(String categoryCode, String label) {
        List<String> symbols = marketMoversService.latestSymbols(categoryCode);
        if (symbols.isEmpty()) {
            throw new IllegalArgumentException("Refresh Market Movers first to use " + label + " stocks in Dashboard scan.");
        }
        return symbols;
    }

    private int addResolvedSymbols(Map<String, Stock> uniqueBySymbol, List<String> requestedSymbols) {
        if (requestedSymbols == null || requestedSymbols.isEmpty()) {
            return 0;
        }
        int added = 0;
        List<String> unresolved = requestedSymbols.stream()
                .map(symbol -> symbol == null ? "" : symbol.trim().toUpperCase())
                .filter(symbol -> !symbol.isBlank())
                .filter(symbol -> !uniqueBySymbol.containsKey(symbol))
                .distinct()
                .toList();
        Map<String, Stock> batchMatches = new LinkedHashMap<>();
        for (Stock stock : stocksService.findStocksBySymbols(unresolved)) {
            batchMatches.putIfAbsent(stock.symbol().toUpperCase(), stock);
        }
        for (String normalized : unresolved) {
            if (uniqueBySymbol.containsKey(normalized)) {
                continue;
            }
            Stock exact = batchMatches.get(normalized);
            if (exact == null) {
                List<Stock> matches = stocksService.searchStocks(normalized, 5);
                exact = matches.stream()
                        .filter(stock -> stock.symbol().equalsIgnoreCase(normalized))
                        .findFirst()
                        .orElse(matches.isEmpty() ? null : matches.get(0));
            }
            if (exact != null && !uniqueBySymbol.containsKey(exact.symbol().toUpperCase())) {
                uniqueBySymbol.put(exact.symbol().toUpperCase(), exact);
                added++;
            }
        }
        return added;
    }

    /**
     * Batch-prefetches option-chain data for the whole shortlist in a handful of bulk Zerodha
     * calls, warming {@link ZerodhaOptionsChainSnapshotService}'s cache so the per-candidate
     * {@code OptionsDataAgent} calls made during {@link #analyzeCandidatesInParallel} are cache
     * hits instead of one throttled Zerodha call per stock. {@code fastIntradaySnapshot} reads
     * from the quote cache {@code prepareIntradayScan(stocks)} already populated just above this
     * call, so this costs no additional Zerodha calls itself. Best-effort: any failure here just
     * falls back to today's per-stock live-fetch behavior, so it must never fail the scan.
     */
    private void prefetchOptionsData(List<Candidate> candidates) {
        try {
            Map<String, Double> pricesBySymbol = candidates.stream()
                    .collect(Collectors.toMap(
                            candidate -> candidate.stock().symbol(),
                            candidate -> marketDataProvider.fastIntradaySnapshot(candidate.stock()).currentPrice(),
                            (first, second) -> first));
            optionsChainSnapshotService.prefetch(pricesBySymbol);
        } catch (Exception exception) {
            // Prefetch is a pure optimization; the per-stock OptionsDataAgent path falls back to
            // its own live fetch exactly as it did before this method existed.
        }
    }

    private AnalysisBatchResult analyzeCandidatesInParallel(
            List<Candidate> candidates,
            MarketContext context,
            OffsetDateTime now,
            String scanId,
            int parallelism,
            Consumer<ScanProgressUpdate> progress
    ) {
        if (candidates == null || candidates.isEmpty()) {
            return new AnalysisBatchResult(List.of(), List.of());
        }

        int workerCount = Math.max(1, Math.min(parallelism, candidates.size()));
        ExecutorService executor = Executors.newFixedThreadPool(workerCount, scanThreadFactory());
        CompletionService<AnalysisResult> completionService = new ExecutorCompletionService<>(executor);
        int submitted = 0;
        for (int index = 0; index < candidates.size(); index++) {
            Candidate candidate = candidates.get(index);
            completionService.submit(analysisTask(candidate, index, context, now, scanId));
            submitted++;
        }

        List<AnalysisResult> results = new ArrayList<>();
        List<String> skippedCandidates = new ArrayList<>();
        int totalCandidates = Math.max(1, candidates.size());
        try {
            for (int completed = 1; completed <= submitted; completed++) {
                Future<AnalysisResult> future = completionService.take();
                AnalysisResult result = future.get();
                if (result.opportunity() == null) {
                    skippedCandidates.add(result.symbol() + ": " + result.message());
                    progress.accept(new ScanProgressUpdate(
                            65 + completed * 23 / totalCandidates,
                            "Skipped " + result.symbol() + " because live market data was unavailable. Completed "
                                    + completed + "/" + submitted + " candidates."
                    ));
                } else {
                    results.add(result);
                    progress.accept(new ScanProgressUpdate(
                            65 + completed * 23 / totalCandidates,
                            "Agent analysis completed " + completed + "/" + submitted + " candidates."
                    ));
                }
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Parallel agent analysis was interrupted.", exception);
        } catch (Exception exception) {
            throw new IllegalStateException("Parallel agent analysis failed: " + safeMessage(exception), exception);
        } finally {
            executor.shutdownNow();
        }

        List<StockOpportunity> opportunities = results.stream()
                .sorted(java.util.Comparator.comparingInt(AnalysisResult::index))
                .map(AnalysisResult::opportunity)
                .toList();
        return new AnalysisBatchResult(opportunities, skippedCandidates);
    }

    private Callable<AnalysisResult> analysisTask(
            Candidate candidate,
            int index,
            MarketContext context,
            OffsetDateTime now,
            String scanId
    ) {
        return () -> {
            aiRunContext.setScanId(scanId);
            try {
                return new AnalysisResult(
                        index,
                        candidate.stock().symbol(),
                        opportunityBuilder.build(candidate, index, context, now),
                        null
                );
            } catch (RuntimeException exception) {
                return new AnalysisResult(index, candidate.stock().symbol(), null, safeMessage(exception));
            } finally {
                aiRunContext.clear();
            }
        };
    }

    private ThreadFactory scanThreadFactory() {
        AtomicInteger counter = new AtomicInteger(1);
        return runnable -> {
            Thread thread = new Thread(runnable, "scan-full-analysis-" + counter.getAndIncrement());
            thread.setDaemon(true);
            return thread;
        };
    }

    private ScanUniverseAudit buildUniverseAudit(
            List<Stock> universeStocks,
            List<Candidate> candidates,
            List<StockOpportunity> rankedAll,
            List<StockOpportunity> ranked,
            List<String> skippedCandidates
    ) {
        Map<String, String> skippedReasonBySymbol = new LinkedHashMap<>();
        if (skippedCandidates != null) {
            for (String skippedCandidate : skippedCandidates) {
                int separator = skippedCandidate.indexOf(':');
                if (separator > 0) {
                    skippedReasonBySymbol.put(
                            skippedCandidate.substring(0, separator).trim().toUpperCase(),
                            skippedCandidate.substring(separator + 1).trim()
                    );
                } else if (skippedCandidate != null && !skippedCandidate.isBlank()) {
                    skippedReasonBySymbol.put(skippedCandidate.trim().toUpperCase(), "Skipped during live Zerodha execution.");
                }
            }
        }

        List<ScanUniverseStock> fetchedStocks = new ArrayList<>();
        List<ScanUniverseStock> mappedStocks = new ArrayList<>();
        List<ScanUniverseStock> unavailableStocks = new ArrayList<>();
        boolean customCandidates = candidates != null && candidates.stream()
                .anyMatch(candidate -> candidate.sources().contains(CandidateSource.CUSTOM_SYMBOL));
        if (universeStocks != null) {
            for (Stock item : universeStocks) {
                ScanUniverseStock stock = new ScanUniverseStock(
                        item.symbol(),
                        item.companyName(),
                        null,
                        null,
                        customCandidates ? "Custom symbol list" : "Official Nifty universe",
                        item.exchange(),
                        item.symbol(),
                        item.symbol(),
                        customCandidates ? "custom-resolved" : "configured",
                        customCandidates
                                ? "Resolved from user supplied symbol list through Zerodha NSE/BSE instruments."
                                : "Loaded from official Nifty index universe for live intraday analysis."
                );
                fetchedStocks.add(stock);
                mappedStocks.add(stock);
            }
        }

        Map<String, StockOpportunity> selectedBySymbol = new LinkedHashMap<>();
        ranked.forEach(item -> selectedBySymbol.put(item.symbol().toUpperCase(), item));

        List<ScanUniverseStock> analyzedStocks = rankedAll.stream()
                .map(item -> new ScanUniverseStock(
                        item.symbol(),
                        item.companyName(),
                        directionLabel(item.candidateSources()),
                        null,
                        "Zerodha",
                        item.exchange(),
                        item.symbol(),
                        item.symbol(),
                        "analyzed",
                        "Analyzed by specialist agents. Full scored rank #" + item.rank()
                                + ", confidence " + item.confidence()
                                + ", QA " + item.qaStatus()
                                + ", risk " + item.riskLevel() + "."
                ))
                .toList();

        List<ScanUniverseStock> notSelectedStocks = rankedAll.stream()
                .filter(item -> !selectedBySymbol.containsKey(item.symbol().toUpperCase()))
                .map(item -> new ScanUniverseStock(
                        item.symbol(),
                        item.companyName(),
                        directionLabel(item.candidateSources()),
                        null,
                        "Zerodha",
                        item.exchange(),
                        item.symbol(),
                        item.symbol(),
                        "not-selected",
                        notSelectedReason(item, ranked.size())
                ))
                .toList();

        List<ScanUniverseStock> rankedStocks = ranked.stream()
                .map(item -> new ScanUniverseStock(
                        item.symbol(),
                        item.companyName(),
                        directionLabel(item.candidateSources()),
                        null,
                        "Zerodha",
                        item.exchange(),
                        item.symbol(),
                        item.symbol(),
                        "ranked",
                        "Reached final ranked opportunity list at rank #" + item.rank() + "."
                ))
                .toList();

        List<ScanUniverseStock> skippedStocks = candidates.stream()
                .map(Candidate::stock)
                .filter(stock -> skippedReasonBySymbol.containsKey(stock.symbol().toUpperCase()))
                .map(stock -> new ScanUniverseStock(
                        stock.symbol(),
                        stock.companyName(),
                        null,
                        null,
                        "Zerodha",
                        stock.exchange(),
                        stock.symbol(),
                        stock.symbol(),
                        "skipped",
                        skippedReasonBySymbol.get(stock.symbol().toUpperCase())
                ))
                .toList();

        return new ScanUniverseAudit(
                fetchedStocks.size(),
                mappedStocks.size(),
                unavailableStocks.size(),
                candidates == null ? 0 : candidates.size(),
                analyzedStocks.size(),
                notSelectedStocks.size(),
                skippedStocks.size(),
                rankedStocks.size(),
                fetchedStocks,
                mappedStocks,
                unavailableStocks,
                analyzedStocks,
                notSelectedStocks,
                skippedStocks,
                rankedStocks
        );
    }

    private String notSelectedReason(StockOpportunity item, int selectedCount) {
        StringBuilder reason = new StringBuilder("Analyzed but not selected because full scored rank #")
                .append(item.rank())
                .append(" was outside the requested top ")
                .append(selectedCount)
                .append(". Final score ")
                .append(item.confidence())
                .append("/100, QA ")
                .append(item.qaStatus())
                .append(", action ")
                .append(item.action())
                .append(", risk ")
                .append(item.riskLevel())
                .append(".");
        if (!"Approved".equalsIgnoreCase(item.qaStatus())) {
            reason.append(" QA downgrade/rejection impacted ranking.");
        } else {
            reason.append(" Score pushed it below top N.");
        }
        return reason.toString();
    }

    private String directionLabel(List<?> sources) {
        if (sources == null) {
            return null;
        }
        if (sources.stream().anyMatch(source -> "CUSTOM_SYMBOL".equals(String.valueOf(source)))) {
            return "Custom Symbol";
        }
        if (sources.stream().anyMatch(source -> "MARKET_MOVERS".equals(String.valueOf(source)))) {
            return "Market Mover";
        }
        return null;
    }

    private List<ScanOrchestrationStep> orchestrationSteps(
            ScanCommandIntent intent,
            String universeStatus,
            String universeSummary,
            int candidateCount,
            int analyzedCount,
            int rankedCount,
            List<String> skippedCandidates,
            int fullAnalysisParallelism
    ) {
        boolean customSymbols = "custom-symbol-list".equalsIgnoreCase(universeStatus);
        String specialistSummary = "Analyzed " + analyzedCount + " candidate setup(s) through market, technical, volume/liquidity, risk, sector, catalyst, options, and QA agents using "
                + fullAnalysisParallelism + " full-analysis worker(s). "
                + (customSymbols
                ? "The custom symbol list is the selection input for this scan. "
                : "Official Nifty universe and Dynamic Universe are selection/audit inputs. ")
                + "Catalyst uses news plus live market behavior; research/announcement lookup is disabled for scan speed. Institutional Flow Agent uses saved FII/DII, bulk/block evidence, and live Zerodha futures OI/build-up when available; stocks without F&O are not penalized.";
        if (skippedCandidates != null && !skippedCandidates.isEmpty()) {
            specialistSummary = specialistSummary + " Skipped " + skippedCandidates.size()
                    + " stock(s) because live Zerodha quote/candle data was unavailable: "
                    + String.join("; ", skippedCandidates.stream().limit(5).toList())
                    + (skippedCandidates.size() > 5 ? "; ..." : "");
        }
        return List.of(
                new ScanOrchestrationStep(
                        1,
                        "CEO Agent",
                        intent.aiEnhanced() ? "ai-interpreted" : "deterministic",
                        intent.explanation()
                ),
                new ScanOrchestrationStep(
                        2,
                        customSymbols ? "Custom Symbol Resolver" : "Official Nifty Universe Loader",
                        universeStatus,
                        universeSummary
                ),
                new ScanOrchestrationStep(
                        3,
                        "Candidate Discovery Agents",
                        "completed",
                        "Created " + candidateCount + " candidate stock setup(s) directly from "
                                + (customSymbols ? "the custom symbol list" : "the Dynamic Universe shortlist")
                                + ". News is evaluated later inside Catalyst Agent during full specialist analysis."
                ),
                new ScanOrchestrationStep(
                        4,
                        "Specialist Agents",
                        "completed",
                        specialistSummary
                ),
                new ScanOrchestrationStep(
                        5,
                        "CEO Ranking Agent",
                        "completed",
                        "Ranked final top " + rankedCount + " opportunity row(s) by confidence, QA status, risk, and liquidity."
                )
        );
    }

    private String safeMessage(Exception exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank() ? exception.getClass().getSimpleName() : message;
    }

    int scanUniverseLimit(int resultLimit, ScanRequest request) {
        int requestedUniverseLimit = request == null ? 0 : request.requestedUniverseLimit();
        int configured = appSettingsService.intValue("scanner.stock-universe-limit", defaultScanUniverseLimit);
        int base = requestedUniverseLimit > 0 ? requestedUniverseLimit : configured;
        return Math.max(MIN_SCAN_UNIVERSE_SIZE, Math.max(resultLimit, base));
    }

    private int fullAnalysisLimit(int resultLimit, int scanUniverseLimit) {
        int requested = Math.max(resultLimit * 2, MIN_FULL_ANALYSIS_CANDIDATES);
        int capped = Math.min(requested, MAX_FULL_ANALYSIS_CANDIDATES);
        return Math.max(1, Math.min(scanUniverseLimit, capped));
    }

    private int fullAnalysisParallelism(int candidateCount) {
        int configured = appSettingsService.intValue("scanner.full-analysis-parallelism", defaultFullAnalysisParallelism);
        int capped = Math.max(1, Math.min(8, configured));
        return Math.max(1, Math.min(Math.max(1, candidateCount), capped));
    }

    private record AnalysisResult(int index, String symbol, StockOpportunity opportunity, String message) {
    }

    private record AnalysisBatchResult(List<StockOpportunity> opportunities, List<String> skippedCandidates) {
    }

    record UniverseBuildResult(List<Stock> stocks, String summary) {
    }
}
