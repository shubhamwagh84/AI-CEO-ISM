package com.aiceo.ism.scan;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.aiceo.ism.ai.AiCallBudgetService;
import com.aiceo.ism.ai.AiReasoningService;
import com.aiceo.ism.ai.AiRunContext;
import com.aiceo.ism.candidates.Candidate;
import com.aiceo.ism.candidates.CandidateDiscoveryResult;
import com.aiceo.ism.candidates.CandidateDiscoveryService;
import com.aiceo.ism.market.MarketContext;
import com.aiceo.ism.market.MarketService;
import com.aiceo.ism.market.MarketDataProvider;
import com.aiceo.ism.settings.AppSettingsService;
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
    private final CeoCommandInterpreter ceoCommandInterpreter;
    private final IntradayOpportunityBuilder opportunityBuilder;
    private final CeoRankingService ceoRankingService;
    private final ScanPersistenceService scanPersistenceService;
    private final MarketDataProvider marketDataProvider;
    private final AiRunContext aiRunContext;
    private final AiCallBudgetService aiCallBudgetService;
    private final AiReasoningService aiReasoningService;
    private final CeoSummaryService ceoSummaryService;
    private final AppSettingsService appSettingsService;
    private final String dataProvider;
    private final int defaultScanUniverseLimit;
    private final AtomicReference<ScanResult> latestResult = new AtomicReference<>();

    public ScanService(
            StocksService stocksService,
            MarketService marketService,
            CandidateDiscoveryService candidateDiscoveryService,
            DynamicIntradayUniverseService dynamicUniverseService,
            CeoCommandInterpreter ceoCommandInterpreter,
            IntradayOpportunityBuilder opportunityBuilder,
            CeoRankingService ceoRankingService,
            ScanPersistenceService scanPersistenceService,
            MarketDataProvider marketDataProvider,
            AiRunContext aiRunContext,
            AiCallBudgetService aiCallBudgetService,
            AiReasoningService aiReasoningService,
            CeoSummaryService ceoSummaryService,
            AppSettingsService appSettingsService,
            @Value("${app.scan.stock-universe-limit:200}") int scanUniverseLimit,
            @Value("${app.market-data-provider}") String dataProvider
    ) {
        this.stocksService = stocksService;
        this.marketService = marketService;
        this.candidateDiscoveryService = candidateDiscoveryService;
        this.dynamicUniverseService = dynamicUniverseService;
        this.ceoCommandInterpreter = ceoCommandInterpreter;
        this.opportunityBuilder = opportunityBuilder;
        this.ceoRankingService = ceoRankingService;
        this.scanPersistenceService = scanPersistenceService;
        this.marketDataProvider = marketDataProvider;
        this.aiRunContext = aiRunContext;
        this.aiCallBudgetService = aiCallBudgetService;
        this.aiReasoningService = aiReasoningService;
        this.ceoSummaryService = ceoSummaryService;
        this.appSettingsService = appSettingsService;
        this.dataProvider = dataProvider;
        this.defaultScanUniverseLimit = Math.max(MIN_SCAN_UNIVERSE_SIZE, scanUniverseLimit);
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
        return runIntradayScan(ceoCommandInterpreter.interpret(request), progressConsumer);
    }

    public ScanResult runIntradayScan(ScanCommandIntent intent) {
        return runIntradayScan(intent, progress -> {
        });
    }

    public ScanResult runIntradayScan(ScanCommandIntent intent, Consumer<ScanProgressUpdate> progressConsumer) {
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
        int scanUniverseLimit = scanUniverseLimit(limit);
        int fullAnalysisLimit = fullAnalysisLimit(limit, scanUniverseLimit);
        progress.accept(new ScanProgressUpdate(15, "Building official Nifty index stock universe."));
        DynamicUniverseResult universeResult = dynamicUniverseService.select(scanUniverseLimit, fullAnalysisLimit);
        stocks = universeResult.stocks();
        universeSummary = "Official Nifty index universe requested " + scanUniverseLimit
                + " stock(s); full agent analysis shortlist requested "
                + universeResult.fullAnalysisLimit() + " stock(s). " + universeResult.summary();
        universeStatus = universeResult.dynamic() ? "official-nifty-live-ranked" : "official-nifty-configured";
        progress.accept(new ScanProgressUpdate(25, "Discovering candidate stocks."));
        CandidateDiscoveryResult discoveryResult = candidateDiscoveryService.discoverWithAudit(stocks, (candidateProgress, message) -> {
            int mappedProgress = 25 + Math.max(0, Math.min(100, candidateProgress)) * 40 / 100;
            progress.accept(new ScanProgressUpdate(mappedProgress, message));
        });
        List<Candidate> candidates = discoveryResult.candidates();
        progress.accept(new ScanProgressUpdate(65, "Running agent analysis for " + candidates.size() + " candidates."));

        List<StockOpportunity> unranked;
        List<String> skippedCandidates = new ArrayList<>();
        marketDataProvider.prepareIntradayScan(stocks);
        try {
            unranked = new ArrayList<>();
            int totalCandidates = Math.max(1, candidates.size());
            for (int index = 0; index < candidates.size(); index++) {
                Candidate candidate = candidates.get(index);
                try {
                    unranked.add(opportunityBuilder.build(candidate, index, context, now));
                } catch (RuntimeException exception) {
                    skippedCandidates.add(candidate.stock().symbol() + ": " + safeMessage(exception));
                    progress.accept(new ScanProgressUpdate(
                            65 + (index + 1) * 23 / totalCandidates,
                            "Skipped " + candidate.stock().symbol() + " because live market data was unavailable."
                    ));
                    continue;
                }
                int mappedProgress = 65 + (index + 1) * 23 / totalCandidates;
                progress.accept(new ScanProgressUpdate(
                        mappedProgress,
                        "Agent analysis completed " + (index + 1) + "/" + candidates.size() + " candidates."
                ));
            }
        } finally {
            marketDataProvider.finishIntradayScan();
        }

        if (unranked.isEmpty()) {
            throw new IllegalStateException("No stocks could be analyzed because live Zerodha quote/candle data was unavailable for all official Nifty universe candidates.");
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
                skippedCandidates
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
        if (universeStocks != null) {
            for (Stock item : universeStocks) {
                ScanUniverseStock stock = new ScanUniverseStock(
                        item.symbol(),
                        item.companyName(),
                        null,
                        null,
                        "Zerodha configured NSE universe",
                        item.exchange(),
                        item.symbol(),
                        item.symbol(),
                        "configured",
                        "Loaded from configured Zerodha/NSE universe for live intraday analysis."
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
        if (sources == null || sources.stream().noneMatch(source -> "MARKET_MOVERS".equals(String.valueOf(source)))) {
            return null;
        }
        return "Market Mover";
    }

    private List<ScanOrchestrationStep> orchestrationSteps(
            ScanCommandIntent intent,
            String universeStatus,
            String universeSummary,
            int candidateCount,
            int analyzedCount,
            int rankedCount,
            List<String> skippedCandidates
    ) {
        String specialistSummary = "Analyzed " + analyzedCount + " candidate setup(s) through market, technical, volume/liquidity, risk, sector, catalyst, options, and QA agents. Official Nifty universe and Dynamic Universe are selection/audit inputs. Catalyst uses news plus live market behavior; research/announcement lookup is disabled for scan speed. Institutional Flow Agent is disabled for the current intraday MVP and reserved for future licensed/live data integration.";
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
                        "Official Nifty Universe Loader",
                        universeStatus,
                        universeSummary
                ),
                new ScanOrchestrationStep(
                        3,
                        "Candidate Discovery Agents",
                        "completed",
                        "Discovered " + candidateCount + " candidate stock setup(s) from configured universe, technical, volume, source catalyst, sector, and unusual-activity paths."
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

    private int scanUniverseLimit(int resultLimit) {
        int configured = appSettingsService.intValue("scanner.stock-universe-limit", defaultScanUniverseLimit);
        return Math.max(MIN_SCAN_UNIVERSE_SIZE, Math.max(resultLimit, configured));
    }

    private int fullAnalysisLimit(int resultLimit, int scanUniverseLimit) {
        int requested = Math.max(resultLimit * 2, MIN_FULL_ANALYSIS_CANDIDATES);
        int capped = Math.min(requested, MAX_FULL_ANALYSIS_CANDIDATES);
        return Math.max(1, Math.min(scanUniverseLimit, capped));
    }
}
