package com.aiceo.ism.signals;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.aiceo.ism.ai.AiReasoningService;
import com.aiceo.ism.settings.AppSettingsService;
import com.aiceo.ism.stocks.Stock;
import com.aiceo.ism.stocks.StocksService;

@Service
public class MarketNewsIntelligenceService {
    private static final String SOURCE_TYPE = "market-news";
    private static final String PROVIDER = "google-rss";
    private static final List<NewsTypeRule> NEWS_TYPE_RULES = List.of(
            new NewsTypeRule("RESULT", "Quarter Result", List.of("quarter", "q1", "q2", "q3", "q4", "results", "earnings", "profit", "revenue", "ebitda", "margin", "eps")),
            new NewsTypeRule("REGULATORY", "Regulatory", List.of("rbi", "sebi", "regulator", "regulatory", "penalty", "fine", "approval", "license", "ban")),
            new NewsTypeRule("LEGAL", "Legal / Court", List.of("court", "tribunal", "nclt", "case", "lawsuit", "settlement", "tax demand", "notice")),
            new NewsTypeRule("ORDER_WIN", "Order / Contract Win", List.of("order", "contract", "deal", "wins", "bags", "project", "tender", "work order", "award")),
            new NewsTypeRule("BROKERAGE", "Brokerage / Analyst", List.of("brokerage", "analyst", "upgrade", "downgrade", "target price", "rating", "buy call", "sell call")),
            new NewsTypeRule("BULK_BLOCK_DEAL", "Bulk / Block Deal", List.of("bulk deal", "block deal", "stake sale", "stake buy", "fii", "dii", "promoter")),
            new NewsTypeRule("CORPORATE_ACTION", "Corporate Action", List.of("dividend", "bonus", "split", "buyback", "rights issue", "record date", "qip")),
            new NewsTypeRule("MNA", "Merger / Acquisition", List.of("merger", "acquisition", "acquires", "takeover", "demerger", "joint venture")),
            new NewsTypeRule("SECTOR", "Sector / Macro", List.of("sector", "policy", "budget", "crude", "rupee", "interest rate", "inflation", "nifty", "sensex"))
    );
    private static final Set<String> POSITIVE_WORDS = Set.of(
            "gain", "gains", "rises", "surges", "wins", "order", "profit", "beats", "upgrade",
            "positive", "growth", "approval", "launch", "record", "expansion", "partnership", "rally"
    );
    private static final Set<String> NEGATIVE_WORDS = Set.of(
            "fall", "falls", "drops", "loss", "probe", "penalty", "downgrade", "negative",
            "weak", "misses", "fraud", "default", "delay", "decline", "concern", "cuts", "crash"
    );

    private final RssFeedClient rssFeedClient;
    private final MarketNewsRepository marketNewsRepository;
    private final SignalIngestionRunRepository runRepository;
    private final AppSettingsService appSettingsService;
    private final StocksService stocksService;
    private final AiReasoningService aiReasoningService;
    private final String newsFeedUrlTemplate;
    private final boolean enabled;
    private final int fixedDelayMinutes;
    private final int universeLimit;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public MarketNewsIntelligenceService(
            RssFeedClient rssFeedClient,
            MarketNewsRepository marketNewsRepository,
            SignalIngestionRunRepository runRepository,
            AppSettingsService appSettingsService,
            StocksService stocksService,
            AiReasoningService aiReasoningService,
            @Value("${app.signals.news-rss-url-template:https://news.google.com/rss/search?q={query}&hl=en-IN&gl=IN&ceid=IN:en}") String newsFeedUrlTemplate,
            @Value("${app.signals.market-news-ingestion.enabled:true}") boolean enabled,
            @Value("${app.signals.market-news-ingestion.fixed-delay-minutes:15}") int fixedDelayMinutes,
            @Value("${app.signals.market-news-ingestion.universe-limit:200}") int universeLimit
    ) {
        this.rssFeedClient = rssFeedClient;
        this.marketNewsRepository = marketNewsRepository;
        this.runRepository = runRepository;
        this.appSettingsService = appSettingsService;
        this.stocksService = stocksService;
        this.aiReasoningService = aiReasoningService;
        this.newsFeedUrlTemplate = newsFeedUrlTemplate;
        this.enabled = enabled;
        this.fixedDelayMinutes = Math.max(5, fixedDelayMinutes);
        this.universeLimit = Math.max(25, universeLimit);
    }

    @Scheduled(fixedDelayString = "#{${app.signals.market-news-ingestion.fixed-delay-minutes:15} * 60000}")
    public void scheduledRun() {
        if (runtimeEnabled()) {
            run("scheduled");
        }
    }

    public SignalIngestionRun run(String triggerType) {
        OffsetDateTime startedAt = OffsetDateTime.now();
        String runId = UUID.randomUUID().toString();
        SignalIngestionRun started = new SignalIngestionRun(runId, SOURCE_TYPE, cleanTrigger(triggerType), "running",
                startedAt, null, 0, 0, "Market news ingestion started.", null);
        runRepository.insertStarted(started);
        if (!running.compareAndSet(false, true)) {
            runRepository.complete(runId, "skipped", OffsetDateTime.now(), 0, 0,
                    "Another market news ingestion run is already active.", null);
            return runRepository.latest(SOURCE_TYPE).orElse(started);
        }
        try {
            List<Stock> stocks = stocksService.listStocks(runtimeUniverseLimit());
            int ingested = ingest(stocks);
            String message = "Checked Google RSS market queries and stored " + ingested + " new market news item(s).";
            runRepository.complete(runId, "success", OffsetDateTime.now(), stocks.size(), ingested, message, null);
            return runRepository.latest(SOURCE_TYPE).orElse(started);
        } catch (Exception exception) {
            runRepository.complete(runId, "failed", OffsetDateTime.now(), 0, 0,
                    "Market news ingestion failed.", exception.getMessage());
            return runRepository.latest(SOURCE_TYPE).orElse(started);
        } finally {
            running.set(false);
        }
    }

    public NewsDashboardResponse dashboard(Integer limit, String symbolsCsv) {
        refreshIfStale();
        OffsetDateTime generatedAt = OffsetDateTime.now();
        List<String> symbols = parseSymbols(symbolsCsv);
        if (!symbols.isEmpty()) {
            refreshForSymbols(symbols);
        }
        List<MarketNewsItem> news = symbols.isEmpty()
                ? marketNewsRepository.latestSince(generatedAt.minusHours(48), Math.max(100, normalizeLimit(limit) * 8))
                : marketNewsRepository.latestForSymbols(symbols, generatedAt.minusHours(48), Math.max(100, normalizeLimit(limit) * 8));
        List<NewsDashboardResponse.NewsDashboardRow> rows = news.stream()
                .map(this::toDashboardRow)
                .sorted(Comparator
                        .comparing(NewsDashboardResponse.NewsDashboardRow::publishedAt, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(NewsDashboardResponse.NewsDashboardRow::confidence, Comparator.reverseOrder()))
                .toList();
        List<NewsDashboardResponse.NewsStockChip> chips = chips(rows);
        List<NewsDashboardResponse.NewsTypeSummary> newsTypes = newsTypes(rows);
        String sourceStatus = rows.isEmpty() ? "unavailable" : rows.stream().anyMatch(row -> !"stale".equalsIgnoreCase(row.freshness()))
                ? PROVIDER
                : "stale-" + PROVIDER;
        String summary = rows.isEmpty()
                ? "No stored market news found for the selected filter. Use Refresh to collect latest Google RSS news."
                : "Stored " + rows.size() + " market news item(s). The dashboard keeps older context and highlights current intraday news first.";
        return new NewsDashboardResponse(generatedAt, sourceStatus, summary, chips.size(), rows.size(), newsTypes, chips, sections(rows), rows);
    }

    public int refreshForSymbols(List<String> symbols) {
        List<Stock> stocks = symbols.stream()
                .map(this::resolveStock)
                .toList();
        return ingestTargeted(stocks);
    }

    public MarketNewsRecommendationResponse recommendations() {
        refreshIfStale();
        OffsetDateTime now = OffsetDateTime.now();
        List<MarketNewsItem> latest = marketNewsRepository.latestSince(now.minusMinutes(15), 120);
        if (latest.isEmpty()) {
            latest = marketNewsRepository.latestSince(now.minusHours(6), 120);
        }
        List<MarketNewsItem> recommendationInput = latest;
        List<MarketNewsRecommendation> rows = aiReasoningService.recommendFromMarketNews(recommendationInput)
                .filter(items -> !items.isEmpty())
                .orElseGet(() -> deterministicRecommendations(recommendationInput));
        String sourceStatus = aiReasoningService.available() ? "ai-assisted-" + PROVIDER : "deterministic-" + PROVIDER;
        String summary = latest.isEmpty()
                ? "No fresh stored market news is available yet."
                : "Analyzed " + latest.size() + " stored news item(s) from the latest available market-news window.";
        return new MarketNewsRecommendationResponse(now, sourceStatus, summary, latest.size(), rows);
    }

    private void refreshIfStale() {
        OffsetDateTime latest = marketNewsRepository.latestCollectedAt().orElse(null);
        if (latest == null || latest.isBefore(OffsetDateTime.now().minusMinutes(runtimeDelayMinutes()))) {
            run("dashboard-refresh");
        }
    }

    private int ingest(List<Stock> stocks) {
        OffsetDateTime now = OffsetDateTime.now();
        int inserted = 0;
        for (String query : marketQueries()) {
            String feedUrl = expandTemplate(runtimeTemplate(), query);
            for (RssSourceItem item : rssFeedClient.fetch(feedUrl, 30)) {
                for (StockMatch match : matches(item, stocks)) {
                    inserted += marketNewsRepository.insertIgnore(toItem(item, match, now));
                }
            }
        }
        return inserted;
    }

    private int ingestTargeted(List<Stock> stocks) {
        OffsetDateTime now = OffsetDateTime.now();
        int inserted = 0;
        for (Stock stock : stocks) {
            for (String query : targetedQueries(stock)) {
                String feedUrl = expandTemplate(runtimeTemplate(), query);
                for (RssSourceItem item : rssFeedClient.fetch(feedUrl, 15)) {
                    for (StockMatch match : matches(item, List.of(stock))) {
                        if (!"MARKET".equals(match.symbol())) {
                            inserted += marketNewsRepository.insertIgnore(toItem(item, match, now));
                        }
                    }
                }
            }
        }
        return inserted;
    }

    private Stock resolveStock(String symbol) {
        String normalized = symbol == null ? "" : symbol.trim().toUpperCase(Locale.ROOT);
        if (normalized.isBlank()) {
            return new Stock("MARKET", "Market Wide", "Market");
        }
        return stocksService.searchStocks(normalized, 1).stream()
                .filter(stock -> stock.symbol().equalsIgnoreCase(normalized))
                .findFirst()
                .orElseGet(() -> new Stock(normalized, normalized, "Trending"));
    }

    private MarketNewsItem toItem(RssSourceItem item, StockMatch match, OffsetDateTime now) {
        String text = ((item.title() == null ? "" : item.title()) + " " + (item.summary() == null ? "" : item.summary())).toLowerCase(Locale.ROOT);
        NewsTypeRule type = newsType(text);
        String sentiment = sentiment(text);
        String impact = impact(sentiment);
        int importance = importance(type, sentiment, item.publishedAt(), now, match.symbol());
        return new MarketNewsItem(
                hash(item.sourceUrl() + "|" + item.title() + "|" + item.publishedAt() + "|" + match.symbol()),
                PROVIDER,
                match.symbol(),
                match.companyName(),
                match.sector(),
                clean(item.title(), "Untitled market news"),
                summary(item.summary(), item.title()),
                clean(item.sourceName(), "Google News"),
                clean(item.sourceUrl(), ""),
                item.publishedAt(),
                now,
                SignalFreshness.fromPublishedAt(item.publishedAt(), now),
                sentiment,
                type.code(),
                type.label(),
                impact,
                importance,
                "{}"
        );
    }

    private NewsDashboardResponse.NewsDashboardRow toDashboardRow(MarketNewsItem item) {
        String signal = signalLabel(item);
        return new NewsDashboardResponse.NewsDashboardRow(
                item.id(),
                item.symbol(),
                item.companyName(),
                item.sector(),
                item.title(),
                item.sourceName(),
                item.sourceUrl(),
                item.publishedAt(),
                item.freshness(),
                item.provider(),
                item.newsType(),
                item.newsTypeLabel(),
                item.impact(),
                signal,
                item.importance(),
                expertView(item),
                item.summary(),
                List.of(
                        item.symbol() + " has " + item.newsTypeLabel().toLowerCase(Locale.ROOT) + " news with " + item.impact().toLowerCase(Locale.ROOT) + " impact.",
                        "Freshness is " + item.freshness() + "; use only with live price and volume confirmation.",
                        item.summary()
                ),
                List.of("Public RSS can miss source nuance; open the source before acting.", "News impact can reverse if price and volume do not confirm."),
                "stale".equalsIgnoreCase(item.freshness()) ? "background" : section(item)
        );
    }

    private List<MarketNewsRecommendation> deterministicRecommendations(List<MarketNewsItem> items) {
        return items.stream()
                .collect(Collectors.groupingBy(MarketNewsItem::symbol, LinkedHashMap::new, Collectors.toList()))
                .entrySet().stream()
                .filter(entry -> !"MARKET".equals(entry.getKey()))
                .map(entry -> recommendation(entry.getValue()))
                .sorted(Comparator.comparingInt(MarketNewsRecommendation::confidence).reversed()
                        .thenComparing(MarketNewsRecommendation::latestPublishedAt, Comparator.reverseOrder()))
                .limit(25)
                .toList();
    }

    private MarketNewsRecommendation recommendation(List<MarketNewsItem> items) {
        MarketNewsItem top = items.stream().max(Comparator.comparingInt(MarketNewsItem::importance)).orElse(items.get(0));
        long positive = items.stream().filter(item -> "Positive".equalsIgnoreCase(item.sentiment())).count();
        long negative = items.stream().filter(item -> "Negative".equalsIgnoreCase(item.sentiment())).count();
        String sentiment = positive > negative ? "Bullish" : negative > positive ? "Bearish" : "Neutral";
        String action = "Bullish".equals(sentiment) ? "BUY WATCH" : "Bearish".equals(sentiment) ? "SELL/AVOID WATCH" : "WAIT";
        int confidence = Math.min(92, Math.max(45, top.importance() + (items.size() * 3)));
        return new MarketNewsRecommendation(
                top.symbol(),
                top.companyName(),
                top.sector(),
                top.summary(),
                top.newsTypeLabel(),
                sentiment,
                confidence >= 72 ? "High" : confidence >= 58 ? "Medium" : "Low",
                action,
                confidence,
                "Based on " + items.size() + " recent stored news item(s); confirm price, VWAP, and volume before entry.",
                items.size(),
                items.stream().map(MarketNewsItem::publishedAt).max(Comparator.naturalOrder()).orElse(top.publishedAt()),
                top.sourceUrl()
        );
    }

    private List<StockMatch> matches(RssSourceItem item, List<Stock> stocks) {
        String text = ((item.title() == null ? "" : item.title()) + " " + (item.summary() == null ? "" : item.summary()) + " " + item.sourceName()).toLowerCase(Locale.ROOT);
        List<StockMatch> matches = stocks.stream()
                .filter(stock -> text.contains(stock.symbol().toLowerCase(Locale.ROOT))
                        || (!stock.companyName().isBlank() && text.contains(stock.companyName().toLowerCase(Locale.ROOT))))
                .limit(4)
                .map(stock -> new StockMatch(stock.symbol(), stock.companyName(), stock.sector()))
                .toList();
        return matches.isEmpty() ? List.of(new StockMatch("MARKET", "Market Wide", "Market")) : matches;
    }

    private List<String> marketQueries() {
        return List.of("Indian stock market latest news NSE", "Nifty Sensex market news", "NSE company news results orders", "India business market stocks latest");
    }

    private List<String> targetedQueries(Stock stock) {
        String symbol = stock.symbol();
        String company = stock.companyName() == null || stock.companyName().isBlank() ? symbol : stock.companyName();
        return List.of(
                symbol + " stock news today NSE",
                company + " latest stock news",
                symbol + " results order deal rating news"
        );
    }

    private String runtimeTemplate() {
        return appSettingsService.textValue("signals.news-rss-url-template", newsFeedUrlTemplate);
    }

    private boolean runtimeEnabled() {
        String value = appSettingsService.textValue("signals.market-news-ingestion.enabled", String.valueOf(enabled));
        return "true".equalsIgnoreCase(value) || "yes".equalsIgnoreCase(value) || "1".equals(value);
    }

    private int runtimeDelayMinutes() {
        return appSettingsService.intValue("signals.market-news-ingestion.fixed-delay-minutes", fixedDelayMinutes);
    }

    private int runtimeUniverseLimit() {
        return appSettingsService.intValue("signals.market-news-ingestion.universe-limit", universeLimit);
    }

    private int normalizeLimit(Integer limit) {
        if (limit == null || limit <= 0) return 25;
        return Math.min(100, limit);
    }

    private List<String> parseSymbols(String symbolsCsv) {
        if (symbolsCsv == null || symbolsCsv.isBlank()) return List.of();
        return java.util.Arrays.stream(symbolsCsv.split(","))
                .map(String::trim)
                .filter(value -> !value.isBlank())
                .map(value -> value.toUpperCase(Locale.ROOT))
                .toList();
    }

    private String expandTemplate(String template, String query) {
        return template.replace("{query}", URLEncoder.encode(query, StandardCharsets.UTF_8))
                .replace("{symbol}", "")
                .replace("{company}", "");
    }

    private String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))).substring(0, 64);
        } catch (Exception exception) {
            return UUID.nameUUIDFromBytes(value.getBytes(StandardCharsets.UTF_8)).toString();
        }
    }

    private NewsTypeRule newsType(String text) {
        for (NewsTypeRule rule : NEWS_TYPE_RULES) {
            if (rule.keywords().stream().anyMatch(text::contains)) return rule;
        }
        return new NewsTypeRule("GENERAL", "General Market News", List.of());
    }

    private String sentiment(String text) {
        int score = 0;
        for (String word : POSITIVE_WORDS) if (containsWord(text, word)) score++;
        for (String word : NEGATIVE_WORDS) if (containsWord(text, word)) score--;
        if (score > 0) return "Positive";
        if (score < 0) return "Negative";
        return "Neutral";
    }

    private boolean containsWord(String text, String word) {
        return text.matches(".*\\b" + java.util.regex.Pattern.quote(word) + "\\b.*");
    }

    private String impact(String sentiment) {
        if ("Positive".equalsIgnoreCase(sentiment)) return "Positive";
        if ("Negative".equalsIgnoreCase(sentiment)) return "Negative";
        return "Neutral";
    }

    private int importance(NewsTypeRule type, String sentiment, OffsetDateTime publishedAt, OffsetDateTime now, String symbol) {
        int score = "MARKET".equals(symbol) ? 50 : 58;
        if (!"GENERAL".equals(type.code())) score += 12;
        if (!"Neutral".equals(sentiment)) score += 8;
        long minutes = Math.max(0, Duration.between(publishedAt, now).toMinutes());
        if (minutes <= 30) score += 12;
        else if (minutes <= 120) score += 7;
        else if (minutes <= 1440) score += 3;
        return Math.max(35, Math.min(92, score));
    }

    private String signalLabel(MarketNewsItem item) {
        if ("stale".equalsIgnoreCase(item.freshness())) return "WAIT";
        if ("Positive".equalsIgnoreCase(item.impact()) && item.importance() >= 65) return "BUY WATCH";
        if ("Negative".equalsIgnoreCase(item.impact()) && item.importance() >= 65) return "SELL WATCH";
        if ("Negative".equalsIgnoreCase(item.impact())) return "AVOID";
        return "WAIT";
    }

    private String section(MarketNewsItem item) {
        if (item.importance() >= 72 || List.of("RESULT", "REGULATORY", "LEGAL", "ORDER_WIN", "BROKERAGE", "BULK_BLOCK_DEAL").contains(item.newsType())) return "high-impact";
        if ("Positive".equalsIgnoreCase(item.impact())) return "buy-watch";
        if ("Negative".equalsIgnoreCase(item.impact())) return "sell-avoid";
        return "market-wide";
    }

    private String expertView(MarketNewsItem item) {
        if ("stale".equalsIgnoreCase(item.freshness())) return "Background only; confirm latest source before acting.";
        if (!"GENERAL".equals(item.newsType())) return item.newsTypeLabel() + " catalyst; confirm price and volume reaction.";
        return "Market context; wait for stock-specific confirmation.";
    }

    private String summary(String summary, String title) {
        String value = clean(summary, title);
        return value.length() > 260 ? value.substring(0, 257) + "..." : value;
    }

    private String clean(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private List<NewsDashboardResponse.NewsStockChip> chips(List<NewsDashboardResponse.NewsDashboardRow> rows) {
        return rows.stream()
                .collect(Collectors.groupingBy(NewsDashboardResponse.NewsDashboardRow::symbol, LinkedHashMap::new, Collectors.toList()))
                .entrySet().stream()
                .map(entry -> {
                    NewsDashboardResponse.NewsDashboardRow top = entry.getValue().stream().max(Comparator.comparingInt(NewsDashboardResponse.NewsDashboardRow::confidence)).orElse(entry.getValue().get(0));
                    return new NewsDashboardResponse.NewsStockChip(top.symbol(), top.companyName(), top.sector(), entry.getValue().size(), top.signal(), top.confidence(), top.headline());
                })
                .toList();
    }

    private List<NewsDashboardResponse.NewsTypeSummary> newsTypes(List<NewsDashboardResponse.NewsDashboardRow> rows) {
        return rows.stream()
                .collect(Collectors.groupingBy(NewsDashboardResponse.NewsDashboardRow::newsType, LinkedHashMap::new, Collectors.toList()))
                .entrySet().stream()
                .map(entry -> {
                    NewsDashboardResponse.NewsDashboardRow latest = entry.getValue().stream().max(Comparator.comparing(NewsDashboardResponse.NewsDashboardRow::publishedAt)).orElse(null);
                    return new NewsDashboardResponse.NewsTypeSummary(entry.getKey(), latest == null ? entry.getKey() : latest.newsTypeLabel(), entry.getValue().size(),
                            latest == null ? "" : latest.symbol(), latest == null ? "" : latest.headline(), latest == null ? null : latest.publishedAt());
                })
                .sorted(Comparator.comparing(NewsDashboardResponse.NewsTypeSummary::latestPublishedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    private List<NewsDashboardResponse.NewsDashboardSection> sections(List<NewsDashboardResponse.NewsDashboardRow> rows) {
        return List.of(
                dashboardSection("high-impact", "High Impact News", "Fresh/recent headlines with the strongest possible intraday relevance.", rows),
                dashboardSection("buy-watch", "Buy Opportunity News", "Positive catalyst candidates that still need chart confirmation.", rows),
                dashboardSection("sell-avoid", "Sell/Avoid News", "Negative catalyst candidates and caution flags.", rows),
                dashboardSection("market-wide", "Market-Wide / Neutral", "Neutral stock news and broader market context.", rows),
                dashboardSection("background", "Background / Already Priced", "Stale or lower-urgency news that should not drive immediate entries.", rows)
        );
    }

    private NewsDashboardResponse.NewsDashboardSection dashboardSection(String code, String label, String summary, List<NewsDashboardResponse.NewsDashboardRow> rows) {
        return new NewsDashboardResponse.NewsDashboardSection(code, label, summary,
                rows.stream().filter(row -> code.equals(row.section())).limit(8).toList());
    }

    private String cleanTrigger(String triggerType) {
        return triggerType == null || triggerType.isBlank() ? "manual" : triggerType.trim().toLowerCase(Locale.ROOT);
    }

    private record NewsTypeRule(String code, String label, List<String> keywords) {
    }

    private record StockMatch(String symbol, String companyName, String sector) {
    }
}
