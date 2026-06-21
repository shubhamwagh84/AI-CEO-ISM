package com.aiceo.ism.ai;

import java.util.List;
import java.util.Optional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.aiceo.ism.agents.IntradayAgentContext;
import com.aiceo.ism.candidates.Candidate;
import com.aiceo.ism.signals.NewsSignalResponse;
import com.aiceo.ism.signals.ResearchSignalResponse;
import com.aiceo.ism.signals.SourceItem;
import com.aiceo.ism.scan.ScanResult;
import com.aiceo.ism.scan.StockOpportunity;

@Service
public class AiReasoningService {
    private final AiProvider aiProvider;
    private final ObjectMapper objectMapper;
    private final AiAgentRunRepository aiAgentRunRepository;
    private final AiRunContext aiRunContext;
    private final AiCallBudgetService aiCallBudgetService;
    private final boolean ceoEnabled;
    private final boolean newsEnabled;
    private final boolean researchEnabled;
    private final boolean qaEnabled;

    public AiReasoningService(
            AiProvider aiProvider,
            ObjectMapper objectMapper,
            AiAgentRunRepository aiAgentRunRepository,
            AiRunContext aiRunContext,
            AiCallBudgetService aiCallBudgetService,
            @Value("${app.ai.ceo.enabled:true}") boolean ceoEnabled,
            @Value("${app.ai.news.enabled:true}") boolean newsEnabled,
            @Value("${app.ai.research.enabled:true}") boolean researchEnabled,
            @Value("${app.ai.qa.enabled:true}") boolean qaEnabled
    ) {
        this.aiProvider = aiProvider;
        this.objectMapper = objectMapper;
        this.aiAgentRunRepository = aiAgentRunRepository;
        this.aiRunContext = aiRunContext;
        this.aiCallBudgetService = aiCallBudgetService;
        this.ceoEnabled = ceoEnabled;
        this.newsEnabled = newsEnabled;
        this.researchEnabled = researchEnabled;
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
        String system = agentSystem("News Agent", "news headlines and snippets", "Positive, Negative, or Neutral");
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
        return completeJson("News Agent", candidate.stock().symbol(), "news-reasoning-v2", signal.summary(), system, user, 1)
                .map(this::analysisFromJson);
    }

    public Optional<AiAgentAnalysis> analyzeResearch(Candidate candidate, ResearchSignalResponse signal) {
        if (!researchEnabled || !available() || signal == null || signal.items().isEmpty()) {
            return Optional.empty();
        }
        String system = agentSystem("Research Agent", "official announcements, filings, company updates, and research evidence", "Positive, Negative, or Neutral");
        String user = """
                Stock: %s - %s
                Candidate reasons: %s
                Existing research bias: %s
                Existing source status: %s
                Existing summary: %s
                Intraday decision rule:
                - Official-ingested fresh/recent evidence is strongest.
                - Public RSS is supporting evidence only unless it points to official/company filings.
                - Official-link means verification link only, not a confirmed catalyst.
                - Stale/background filings must not improve an intraday setup.
                - Penalize negative items such as resignation, default, penalty, pledge, investigation, or weak results.
                Source items:
                %s
                Return JSON only.
                """.formatted(
                candidate.stock().symbol(),
                candidate.stock().companyName(),
                String.join("; ", candidate.reasons()),
                signal.researchBias(),
                signal.sourceStatus(),
                signal.summary(),
                sourceItems(signal.items())
        );
        return completeJson("Research Agent", candidate.stock().symbol(), "research-reasoning-v2", signal.summary(), system, user, 1)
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
                Mention market mood, strongest themes, QA cautions, and that this is not financial advice.
                Do not promise profit. Return strict JSON only: {"summary":"short user-facing summary"}
                """;
        String user = """
                Command: %s
                Market bias: %s
                Risk environment: %s
                Preferred side: %s
                Opportunities:
                %s
                Return JSON only.
                """.formatted(
                result.metadata().command(),
                result.marketContext() == null ? "-" : result.marketContext().marketBias(),
                result.marketContext() == null ? "-" : result.marketContext().riskEnvironment(),
                result.marketContext() == null ? "-" : result.marketContext().preferredSide(),
                opportunityLines(result.opportunities())
        );
        return completeJson("CEO Agent", null, "ceo-summary-v1", result.metadata().command(), system, user, 0)
                .map(node -> textValue(node, "summary", ""));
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
        if (!aiCallBudgetService.symbolAllowed(symbol)) {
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
                    "AI call skipped because per-scan symbol budget " + aiCallBudgetService.maxSymbolsPerScan() + " was reached."
            );
            return Optional.empty();
        }
        if (!aiCallBudgetService.tryAcquire(reservedCalls)) {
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
                    "AI call skipped because per-scan budget " + aiCallBudgetService.maxCallsPerScan() + " was reached"
                            + (reservedCalls > 0 ? " with " + reservedCalls + " call(s) reserved for CEO summary." : ".")
            );
            return Optional.empty();
        }
        AiCompletion completion = aiProvider.complete(new AiPrompt(agentName, system, user));
        if (!completion.success()) {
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
                    completion.errorMessage()
            );
            return Optional.empty();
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
            return Optional.of(node);
        } catch (Exception exception) {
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
            return Optional.empty();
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
        return trimmed;
    }
}
