package com.aiceo.ism.signals;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.aiceo.ism.ai.AiCompletion;
import com.aiceo.ism.ai.AiPrompt;
import com.aiceo.ism.ai.AiProvider;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@Service
public class DailyNewsAiAnalysisService {
    private static final String PROMPT_VERSION = "daily-news-ai-analysis-v2";
    private static final int MAX_ARTICLE_CHARS = 12000;

    private final JdbcTemplate jdbcTemplate;
    private final AiProvider aiProvider;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(12))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    public DailyNewsAiAnalysisService(JdbcTemplate jdbcTemplate, AiProvider aiProvider, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.aiProvider = aiProvider;
        this.objectMapper = objectMapper;
        ensureSchema();
    }

    private void ensureSchema() {
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS daily_news_ai_analysis (
                    pulse_id VARCHAR(80) PRIMARY KEY,
                    status VARCHAR(40) NOT NULL,
                    provider VARCHAR(80) NOT NULL,
                    model VARCHAR(120) NOT NULL,
                    prompt_version VARCHAR(80) NOT NULL,
                    market_relevant BOOLEAN NOT NULL,
                    relevance_category VARCHAR(80) NOT NULL,
                    relevance_reason CLOB NOT NULL,
                    positive_percent INT NOT NULL,
                    negative_percent INT NOT NULL,
                    neutral_percent INT NOT NULL,
                    sentiment_label VARCHAR(80) NOT NULL,
                    market_impact CLOB NOT NULL,
                    summary CLOB NOT NULL,
                    trading_view CLOB NOT NULL,
                    past_similar_news_view CLOB NOT NULL,
                    impacted_stocks_json CLOB NOT NULL,
                    key_drivers_json CLOB NOT NULL,
                    risks_json CLOB NOT NULL,
                    similar_past_events_json CLOB NOT NULL,
                    confidence INT NOT NULL,
                    article_text_available BOOLEAN NOT NULL,
                    raw_json CLOB NOT NULL,
                    error_message CLOB,
                    requested_at TIMESTAMP WITH TIME ZONE NOT NULL,
                    completed_at TIMESTAMP WITH TIME ZONE
                )
                """);
        jdbcTemplate.execute("ALTER TABLE daily_news_ai_analysis ADD COLUMN IF NOT EXISTS market_relevant BOOLEAN DEFAULT TRUE");
        jdbcTemplate.execute("ALTER TABLE daily_news_ai_analysis ADD COLUMN IF NOT EXISTS relevance_category VARCHAR(80) DEFAULT 'UNKNOWN'");
        jdbcTemplate.execute("ALTER TABLE daily_news_ai_analysis ADD COLUMN IF NOT EXISTS relevance_reason CLOB DEFAULT ''");
        jdbcTemplate.execute("UPDATE daily_news_ai_analysis SET market_relevant = TRUE WHERE market_relevant IS NULL");
        jdbcTemplate.execute("UPDATE daily_news_ai_analysis SET relevance_category = 'UNKNOWN' WHERE relevance_category IS NULL OR relevance_category = ''");
        jdbcTemplate.execute("UPDATE daily_news_ai_analysis SET relevance_reason = '' WHERE relevance_reason IS NULL");
        jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_daily_news_ai_status ON daily_news_ai_analysis (status)");
        jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_daily_news_ai_relevant ON daily_news_ai_analysis (market_relevant)");
        jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_daily_news_ai_requested ON daily_news_ai_analysis (requested_at DESC)");
    }

    public DailyNewsAiAnalysis get(String pulseId) {
        Optional<DailyNewsAiAnalysis> existing = findAnalysis(pulseId);
        return existing.orElseGet(() -> pending(pulseId));
    }

    public DailyNewsAiAnalysis analyze(String pulseId, boolean force) {
        if (!force) {
            Optional<DailyNewsAiAnalysis> existing = findAnalysis(pulseId);
            if (existing.isPresent()
                    && "DONE".equalsIgnoreCase(existing.get().status())
                    && PROMPT_VERSION.equals(existing.get().promptVersion())) {
                return existing.get();
            }
        }

        DailyNewsItem item = findNewsItem(pulseId)
                .orElseThrow(() -> new IllegalArgumentException("Daily news item was not found."));
        OffsetDateTime requestedAt = OffsetDateTime.now();
        saveRunning(pulseId, requestedAt);

        if (!aiProvider.available()) {
            String error = "AI provider is not available. Configure " + aiProvider.providerName() + " before running news analysis.";
            saveFailure(pulseId, error, requestedAt);
            return get(pulseId);
        }

        ArticleText articleText = fetchArticleText(item.url());
        String system = """
                You are an expert Indian equity-market news analyst for an intraday and swing-trading research application.
                Analyze the supplied news as AI judgment, not as deterministic rules.
                Return strict JSON only. Do not include markdown.
                Use your market knowledge for similar past news, but clearly express uncertainty when the comparison is approximate.
                Do not promise profit. Do not make a trade recommendation unless you describe the evidence and risk.
                Sentiment percentages must be integers from 0 to 100 and must sum to 100.
                First classify whether this news has a direct or reasonable indirect impact on Indian listed stocks, sectors, indices, F&O, commodities, currency, rates, regulation, earnings, orders, deals, IPOs, banks/NBFCs, or market sentiment.
                If it is public/general news with no clear stock-market impact, set marketRelevant false, relevanceCategory "NOT_MARKET_RELATED", impactedStocks [], and keep trading commentary short.
                Schema:
                {
                  "marketRelevant": true,
                  "relevanceCategory": "STOCK_RELATED|SECTOR_RELATED|MARKET_RELATED|MACRO_MARKET_RELATED|NOT_MARKET_RELATED",
                  "relevanceReason": "why this should be shown or hidden in a stock-market news application",
                  "positivePercent": 0,
                  "negativePercent": 0,
                  "neutralPercent": 0,
                  "sentimentLabel": "Positive|Negative|Neutral|Mixed",
                  "marketImpact": "short market impact summary",
                  "summary": "clear full-news summary",
                  "tradingView": "how traders may interpret this news, including time horizon and caution",
                  "pastSimilarNewsView": "similar past news and how market usually treated it",
                  "impactedStocks": [{"symbol":"NSE symbol or UNKNOWN","companyName":"company","impact":"Positive|Negative|Neutral|Mixed","confidence":0,"reason":"why"}],
                  "keyDrivers": ["..."],
                  "risks": ["..."],
                  "similarPastEvents": [{"event":"past event/news type","stocks":"stocks or sector","marketReaction":"up/down/ignored/delayed/volatile","lesson":"what to learn"}],
                  "confidence": 0
                }
                """;
        String user = """
                News source: Zerodha Pulse
                Pulse ID: %s
                Publisher: %s
                Published time text: %s
                Relative age text: %s
                Title: %s
                Pulse summary: %s
                Source URL: %s
                Full article text available: %s
                Full article text:
                %s

                Analysis instructions:
                - Read the full article text when available; otherwise use title and Pulse summary with lower confidence.
                - Before sentiment, decide whether this belongs in a stock-market application.
                - Mark marketRelevant false for general public news, social/legal/public-policy stories, global politics, sports, entertainment, lifestyle, or unrelated events unless there is a clear listed-stock, sector, index, or market impact.
                - Identify all Indian listed stocks or sectors that may be impacted.
                - Give positive, negative, and neutral percentages for the news impact.
                - Explain whether the news is likely fresh, already priced, event risk, regulatory risk, earnings/order/deal/corporate-action related, macro, or sector-wide.
                - For similar past news, use AI market memory and say when the match is approximate.
                - Return JSON only.
                """.formatted(
                item.pulseId(),
                item.publisher(),
                item.publishedAtText(),
                item.ageText(),
                item.title(),
                item.description(),
                item.url(),
                articleText.available() ? "yes" : "no",
                articleText.text()
        );

        AiCompletion completion = aiProvider.complete(new AiPrompt("Daily News AI Analyst", system, user));
        if (!completion.success()) {
            saveFailure(pulseId, completion.errorMessage(), requestedAt);
            return get(pulseId);
        }

        try {
            JsonNode node = objectMapper.readTree(stripJsonFence(completion.outputText()));
            saveSuccess(pulseId, node, completion, articleText.available(), requestedAt);
        } catch (Exception exception) {
            saveFailure(pulseId, "AI returned invalid JSON: " + safeMessage(exception), requestedAt);
        }
        return get(pulseId);
    }

    public DailyNewsAiAnalysis reject(String pulseId) {
        DailyNewsItem item = findNewsItem(pulseId)
                .orElseThrow(() -> new IllegalArgumentException("Daily news item was not found."));
        OffsetDateTime now = OffsetDateTime.now();
        String reason = "Manually rejected by user as not related to stock or market impact.";
        String summary = item.title() == null || item.title().isBlank()
                ? reason
                : "Rejected: " + item.title();
        jdbcTemplate.update("""
                MERGE INTO daily_news_ai_analysis (
                    pulse_id, status, provider, model, prompt_version, positive_percent, negative_percent,
                    market_relevant, relevance_category, relevance_reason,
                    neutral_percent, sentiment_label, market_impact, summary, trading_view, past_similar_news_view,
                    impacted_stocks_json, key_drivers_json, risks_json, similar_past_events_json, confidence,
                    article_text_available, raw_json, error_message, requested_at, completed_at
                )
                KEY (pulse_id)
                VALUES (?, 'DONE', 'manual', 'manual', ?, 0, 0, FALSE, 'MANUAL_REJECTED', ?, 100, 'Rejected', '', ?, '', '', '[]', '[]', '[]', '[]', 100, FALSE, ?, NULL, ?, ?)
                """,
                pulseId,
                PROMPT_VERSION,
                reason,
                summary,
                manualRejectJson(pulseId, reason),
                now,
                now
        );
        return get(pulseId);
    }

    private Optional<DailyNewsItem> findNewsItem(String pulseId) {
        List<DailyNewsItem> items = jdbcTemplate.query("""
                SELECT pulse_id, title, url, description, publisher, published_at_text, age_text,
                       published_at, first_seen_at, last_seen_at
                FROM daily_news_items
                WHERE pulse_id = ?
                LIMIT 1
                """,
                (resultSet, rowNumber) -> new DailyNewsItem(
                        resultSet.getString("pulse_id"),
                        resultSet.getString("title"),
                        resultSet.getString("url"),
                        resultSet.getString("description"),
                        resultSet.getString("publisher"),
                        resultSet.getString("published_at_text"),
                        resultSet.getString("age_text"),
                        resultSet.getObject("published_at", OffsetDateTime.class),
                        resultSet.getObject("first_seen_at", OffsetDateTime.class),
                        resultSet.getObject("last_seen_at", OffsetDateTime.class),
                        analysisStatus(resultSet.getString("pulse_id"))
                ),
                pulseId
        );
        return items.stream().findFirst();
    }

    private Optional<DailyNewsAiAnalysis> findAnalysis(String pulseId) {
        List<DailyNewsAiAnalysis> rows = jdbcTemplate.query("""
                SELECT *
                FROM daily_news_ai_analysis
                WHERE pulse_id = ?
                LIMIT 1
                """, (resultSet, rowNumber) -> mapAnalysis(resultSet), pulseId);
        return rows.stream().findFirst();
    }

    private DailyNewsAiAnalysis mapAnalysis(ResultSet resultSet) throws SQLException {
        return new DailyNewsAiAnalysis(
                resultSet.getString("pulse_id"),
                resultSet.getString("status"),
                resultSet.getString("provider"),
                resultSet.getString("model"),
                resultSet.getString("prompt_version"),
                resultSet.getBoolean("market_relevant"),
                resultSet.getString("relevance_category"),
                resultSet.getString("relevance_reason"),
                resultSet.getInt("positive_percent"),
                resultSet.getInt("negative_percent"),
                resultSet.getInt("neutral_percent"),
                resultSet.getString("sentiment_label"),
                resultSet.getString("market_impact"),
                resultSet.getString("summary"),
                resultSet.getString("trading_view"),
                resultSet.getString("past_similar_news_view"),
                listFromJson(resultSet.getString("impacted_stocks_json"), new TypeReference<List<DailyNewsImpactedStock>>() {}),
                listFromJson(resultSet.getString("key_drivers_json"), new TypeReference<List<String>>() {}),
                listFromJson(resultSet.getString("risks_json"), new TypeReference<List<String>>() {}),
                listFromJson(resultSet.getString("similar_past_events_json"), new TypeReference<List<DailyNewsSimilarEvent>>() {}),
                resultSet.getInt("confidence"),
                resultSet.getBoolean("article_text_available"),
                resultSet.getString("error_message"),
                resultSet.getObject("requested_at", OffsetDateTime.class),
                resultSet.getObject("completed_at", OffsetDateTime.class)
        );
    }

    private void saveRunning(String pulseId, OffsetDateTime requestedAt) {
        jdbcTemplate.update("""
                MERGE INTO daily_news_ai_analysis (
                    pulse_id, status, provider, model, prompt_version, positive_percent, negative_percent,
                    market_relevant, relevance_category, relevance_reason,
                    neutral_percent, sentiment_label, market_impact, summary, trading_view, past_similar_news_view,
                    impacted_stocks_json, key_drivers_json, risks_json, similar_past_events_json, confidence,
                    article_text_available, raw_json, error_message, requested_at, completed_at
                )
                KEY (pulse_id)
                VALUES (?, 'RUNNING', ?, ?, ?, 0, 0, TRUE, 'UNKNOWN', '', 0, 'Pending', '', '', '', '', '[]', '[]', '[]', '[]', 0, FALSE, '{}', NULL, ?, NULL)
                """,
                pulseId,
                aiProvider.providerName(),
                aiProvider.model(),
                PROMPT_VERSION,
                requestedAt
        );
    }

    private void saveSuccess(String pulseId, JsonNode node, AiCompletion completion, boolean articleTextAvailable, OffsetDateTime requestedAt) {
        int positive = clamp(intValue(node, "positivePercent", 0));
        int negative = clamp(intValue(node, "negativePercent", 0));
        int neutral = clamp(100 - positive - negative);
        if (positive + negative > 100) {
            int total = positive + negative + Math.max(0, neutral);
            positive = Math.round((positive * 100.0f) / total);
            negative = Math.round((negative * 100.0f) / total);
            neutral = Math.max(0, 100 - positive - negative);
        }
        boolean marketRelevant = booleanValue(node, "marketRelevant", !compactJson(node.get("impactedStocks")).equals("[]"));
        jdbcTemplate.update("""
                UPDATE daily_news_ai_analysis
                SET status = 'DONE', provider = ?, model = ?, prompt_version = ?,
                    market_relevant = ?, relevance_category = ?, relevance_reason = ?,
                    positive_percent = ?, negative_percent = ?, neutral_percent = ?, sentiment_label = ?,
                    market_impact = ?, summary = ?, trading_view = ?, past_similar_news_view = ?,
                    impacted_stocks_json = ?, key_drivers_json = ?, risks_json = ?, similar_past_events_json = ?,
                    confidence = ?, article_text_available = ?, raw_json = ?, error_message = NULL, completed_at = ?
                WHERE pulse_id = ?
                """,
                completion.provider(),
                completion.model(),
                PROMPT_VERSION,
                marketRelevant,
                textValue(node, "relevanceCategory", marketRelevant ? "MARKET_RELATED" : "NOT_MARKET_RELATED"),
                textValue(node, "relevanceReason", ""),
                positive,
                negative,
                neutral,
                textValue(node, "sentimentLabel", "Mixed"),
                textValue(node, "marketImpact", ""),
                textValue(node, "summary", ""),
                textValue(node, "tradingView", ""),
                textValue(node, "pastSimilarNewsView", ""),
                compactJson(node.get("impactedStocks")),
                compactJson(node.get("keyDrivers")),
                compactJson(node.get("risks")),
                compactJson(node.get("similarPastEvents")),
                clamp(intValue(node, "confidence", 50)),
                articleTextAvailable,
                node.toString(),
                OffsetDateTime.now(),
                pulseId
        );
    }

    private void saveFailure(String pulseId, String errorMessage, OffsetDateTime requestedAt) {
        jdbcTemplate.update("""
                MERGE INTO daily_news_ai_analysis (
                    pulse_id, status, provider, model, prompt_version, positive_percent, negative_percent,
                    market_relevant, relevance_category, relevance_reason,
                    neutral_percent, sentiment_label, market_impact, summary, trading_view, past_similar_news_view,
                    impacted_stocks_json, key_drivers_json, risks_json, similar_past_events_json, confidence,
                    article_text_available, raw_json, error_message, requested_at, completed_at
                )
                KEY (pulse_id)
                VALUES (?, 'FAILED', ?, ?, ?, 0, 0, TRUE, 'UNKNOWN', '', 0, 'Failed', '', '', '', '', '[]', '[]', '[]', '[]', 0, FALSE, '{}', ?, ?, ?)
                """,
                pulseId,
                aiProvider.providerName(),
                aiProvider.model(),
                PROMPT_VERSION,
                safeMessage(errorMessage),
                requestedAt,
                OffsetDateTime.now()
        );
    }

    private DailyNewsAiAnalysis pending(String pulseId) {
        return new DailyNewsAiAnalysis(
                pulseId,
                "PENDING",
                aiProvider.providerName(),
                aiProvider.model(),
                PROMPT_VERSION,
                true,
                "UNKNOWN",
                "",
                0,
                0,
                0,
                "Pending",
                "",
                "",
                "",
                "",
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                0,
                false,
                null,
                null,
                null
        );
    }

    public String analysisStatus(String pulseId) {
        List<String> statuses = jdbcTemplate.queryForList(
                "SELECT status FROM daily_news_ai_analysis WHERE pulse_id = ? LIMIT 1",
                String.class,
                pulseId
        );
        return statuses.isEmpty() ? "PENDING" : statuses.get(0);
    }

    private ArticleText fetchArticleText(String url) {
        if (url == null || url.isBlank()) {
            return new ArticleText(false, "");
        }
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(15))
                .header("User-Agent", "Mozilla/5.0 AI-CEO-ISM news analyst")
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .GET()
                .build();
        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                return new ArticleText(false, "");
            }
            Document document = Jsoup.parse(response.body(), url);
            List<String> paragraphs = new ArrayList<>();
            for (Element element : document.select("article p, main p, .article p, .story p, p")) {
                String text = clean(element.text());
                if (text.length() >= 40) {
                    paragraphs.add(text);
                }
                if (String.join("\n", paragraphs).length() > MAX_ARTICLE_CHARS) {
                    break;
                }
            }
            String text = clean(String.join("\n", paragraphs));
            if (text.length() > MAX_ARTICLE_CHARS) {
                text = text.substring(0, MAX_ARTICLE_CHARS);
            }
            return new ArticleText(!text.isBlank(), text);
        } catch (IOException exception) {
            return new ArticleText(false, "");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return new ArticleText(false, "");
        } catch (Exception exception) {
            return new ArticleText(false, "");
        }
    }

    private String textValue(JsonNode node, String fieldName, String fallback) {
        JsonNode value = node == null ? null : node.get(fieldName);
        return value == null || value.isNull() ? fallback : value.asText(fallback);
    }

    private int intValue(JsonNode node, String fieldName, int fallback) {
        JsonNode value = node == null ? null : node.get(fieldName);
        return value == null || !value.isNumber() ? fallback : value.asInt(fallback);
    }

    private boolean booleanValue(JsonNode node, String fieldName, boolean fallback) {
        JsonNode value = node == null ? null : node.get(fieldName);
        return value == null || !value.isBoolean() ? fallback : value.asBoolean(fallback);
    }

    private int clamp(int value) {
        return Math.max(0, Math.min(100, value));
    }

    private String compactJson(JsonNode node) {
        if (node == null || node.isNull()) {
            return "[]";
        }
        return node.toString();
    }

    private String manualRejectJson(String pulseId, String reason) {
        try {
            return objectMapper.writeValueAsString(java.util.Map.of(
                    "pulseId", pulseId,
                    "marketRelevant", false,
                    "relevanceCategory", "MANUAL_REJECTED",
                    "relevanceReason", reason
            ));
        } catch (Exception exception) {
            return "{\"marketRelevant\":false,\"relevanceCategory\":\"MANUAL_REJECTED\"}";
        }
    }

    private <T> List<T> listFromJson(String json, TypeReference<List<T>> typeReference) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, typeReference);
        } catch (Exception exception) {
            return List.of();
        }
    }

    private String stripJsonFence(String value) {
        if (value == null) {
            return "{}";
        }
        String trimmed = value.trim();
        if (trimmed.startsWith("```")) {
            int firstNewline = trimmed.indexOf('\n');
            int lastFence = trimmed.lastIndexOf("```");
            if (firstNewline >= 0 && lastFence > firstNewline) {
                return trimmed.substring(firstNewline + 1, lastFence).trim();
            }
        }
        return trimmed;
    }

    private String clean(String value) {
        return value == null ? "" : value.replace('\u00a0', ' ').trim().replaceAll("\\s+", " ");
    }

    private String safeMessage(Exception exception) {
        return safeMessage(exception.getMessage());
    }

    private String safeMessage(String message) {
        if (message == null || message.isBlank()) {
            return "AI news analysis failed.";
        }
        String clean = message.trim();
        return clean.length() > 1000 ? clean.substring(0, 1000) : clean;
    }

    private record ArticleText(boolean available, String text) {
    }
}
