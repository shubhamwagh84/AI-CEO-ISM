package com.aiceo.ism.scan;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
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
import com.aiceo.ism.stocks.Stock;
import com.aiceo.ism.stocks.StocksService;

@Service
public class ScanService {
    private static final String DISCLAIMER = "This is an AI-based market analysis tool for educational and informational purposes only. It does not guarantee profit and is not financial advice. Users must make their own trading decisions.";
    private static final int MIN_SCAN_UNIVERSE_SIZE = 20;

    private final StocksService stocksService;
    private final MarketService marketService;
    private final CandidateDiscoveryService candidateDiscoveryService;
    private final CeoCommandInterpreter ceoCommandInterpreter;
    private final IntradayOpportunityBuilder opportunityBuilder;
    private final CeoRankingService ceoRankingService;
    private final ScanPersistenceService scanPersistenceService;
    private final MarketDataProvider marketDataProvider;
    private final AiRunContext aiRunContext;
    private final AiCallBudgetService aiCallBudgetService;
    private final AiReasoningService aiReasoningService;
    private final String dataProvider;
    private final AtomicReference<ScanResult> latestResult = new AtomicReference<>();

    public ScanService(
            StocksService stocksService,
            MarketService marketService,
            CandidateDiscoveryService candidateDiscoveryService,
            CeoCommandInterpreter ceoCommandInterpreter,
            IntradayOpportunityBuilder opportunityBuilder,
            CeoRankingService ceoRankingService,
            ScanPersistenceService scanPersistenceService,
            MarketDataProvider marketDataProvider,
            AiRunContext aiRunContext,
            AiCallBudgetService aiCallBudgetService,
            AiReasoningService aiReasoningService,
            @Value("${app.market-data-provider}") String dataProvider
    ) {
        this.stocksService = stocksService;
        this.marketService = marketService;
        this.candidateDiscoveryService = candidateDiscoveryService;
        this.ceoCommandInterpreter = ceoCommandInterpreter;
        this.opportunityBuilder = opportunityBuilder;
        this.ceoRankingService = ceoRankingService;
        this.scanPersistenceService = scanPersistenceService;
        this.marketDataProvider = marketDataProvider;
        this.aiRunContext = aiRunContext;
        this.aiCallBudgetService = aiCallBudgetService;
        this.aiReasoningService = aiReasoningService;
        this.dataProvider = dataProvider;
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
        progress.accept(new ScanProgressUpdate(15, "Loading scan universe."));
        List<Stock> stocks = stocksService.listStocks(Math.max(MIN_SCAN_UNIVERSE_SIZE, limit));
        progress.accept(new ScanProgressUpdate(25, "Discovering candidate stocks."));
        CandidateDiscoveryResult discoveryResult = candidateDiscoveryService.discoverWithAudit(stocks, (candidateProgress, message) -> {
            int mappedProgress = 25 + Math.max(0, Math.min(100, candidateProgress)) * 40 / 100;
            progress.accept(new ScanProgressUpdate(mappedProgress, message));
        });
        List<Candidate> candidates = discoveryResult.candidates();
        progress.accept(new ScanProgressUpdate(65, "Running agent analysis for " + candidates.size() + " candidates."));

        List<StockOpportunity> unranked;
        marketDataProvider.prepareIntradayScan(stocks);
        try {
            unranked = new ArrayList<>();
            int totalCandidates = Math.max(1, candidates.size());
            for (int index = 0; index < candidates.size(); index++) {
                Candidate candidate = candidates.get(index);
                unranked.add(opportunityBuilder.build(candidate, index, context, now));
                int mappedProgress = 65 + (index + 1) * 23 / totalCandidates;
                progress.accept(new ScanProgressUpdate(
                        mappedProgress,
                        "Agent analysis completed " + (index + 1) + "/" + candidates.size() + " candidates."
                ));
            }
        } finally {
            marketDataProvider.finishIntradayScan();
        }

        progress.accept(new ScanProgressUpdate(90, "Ranking opportunities."));
        List<StockOpportunity> opportunities = ceoRankingService.rank(unranked, limit);
        List<ScanOrchestrationStep> orchestrationSteps = orchestrationSteps(
                intent,
                candidates.size(),
                unranked.size(),
                opportunities.size()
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
                orchestrationSteps,
                null,
                DISCLAIMER
        );
        String ceoSummary = aiReasoningService.summarizeScan(baseResult).orElse(null);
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

    private List<ScanOrchestrationStep> orchestrationSteps(
            ScanCommandIntent intent,
            int candidateCount,
            int analyzedCount,
            int rankedCount
    ) {
        return List.of(
                new ScanOrchestrationStep(
                        1,
                        "CEO Agent",
                        intent.aiEnhanced() ? "ai-interpreted" : "deterministic",
                        intent.explanation()
                ),
                new ScanOrchestrationStep(
                        2,
                        "Candidate Discovery Agents",
                        "completed",
                        "Discovered " + candidateCount + " candidate stock setup(s) from technical, volume, news, research, social, sector, and unusual-activity paths."
                ),
                new ScanOrchestrationStep(
                        3,
                        "Specialist Agents",
                        "completed",
                        "Analyzed " + analyzedCount + " candidate setup(s) through market, technical, volume, risk, research, news, social, and QA agents."
                ),
                new ScanOrchestrationStep(
                        4,
                        "CEO Ranking Agent",
                        "completed",
                        "Ranked final top " + rankedCount + " opportunity row(s) by confidence, QA status, risk, and liquidity."
                )
        );
    }
}
