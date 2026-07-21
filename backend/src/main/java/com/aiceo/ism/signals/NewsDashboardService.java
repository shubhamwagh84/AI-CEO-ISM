package com.aiceo.ism.signals;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import com.aiceo.ism.scan.OfficialNiftyUniverseService;
import com.aiceo.ism.stocks.Stock;
import com.aiceo.ism.stocks.StocksService;

@Service
public class NewsDashboardService {
    private static final int DEFAULT_LIMIT = 25;
    private static final int MAX_LIMIT = 60;
    private static final Set<String> POSITIVE_WORDS = Set.of(
            "gain", "gains", "rises", "surges", "wins", "order", "profit", "beats", "upgrade",
            "positive", "growth", "approval", "launch", "record", "expansion", "partnership"
    );
    private static final Set<String> NEGATIVE_WORDS = Set.of(
            "fall", "falls", "drops", "loss", "probe", "penalty", "downgrade", "negative",
            "weak", "misses", "fraud", "default", "delay", "decline", "concern", "cuts"
    );
    private static final List<NewsTypeRule> NEWS_TYPE_RULES = List.of(
            new NewsTypeRule("RESULT", "Quarter Result", List.of(
                    "quarter", "q1", "q2", "q3", "q4", "results", "earnings", "profit", "revenue", "ebitda", "margin", "eps"
            )),
            new NewsTypeRule("REGULATORY", "Regulatory", List.of(
                    "rbi", "sebi", "irdai", "trai", "cerc", "regulator", "regulatory", "penalty", "fine", "approval", "license", "ban"
            )),
            new NewsTypeRule("LEGAL", "Legal / Court", List.of(
                    "court", "supreme court", "tribunal", "nclt", "nclat", "case", "lawsuit", "settlement", "tax demand", "notice"
            )),
            new NewsTypeRule("ORDER_WIN", "Order / Contract Win", List.of(
                    "order", "contract", "deal", "wins", "bags", "project", "tender", "loi", "work order", "award"
            )),
            new NewsTypeRule("BROKERAGE", "Brokerage / Analyst", List.of(
                    "brokerage", "analyst", "upgrade", "downgrade", "target price", "rating", "buy call", "sell call", "neutral call"
            )),
            new NewsTypeRule("BULK_BLOCK_DEAL", "Bulk / Block Deal", List.of(
                    "bulk deal", "block deal", "stake sale", "stake buy", "fii", "dii", "institutional", "promoter selling", "promoter buys"
            )),
            new NewsTypeRule("CORPORATE_ACTION", "Corporate Action", List.of(
                    "dividend", "bonus", "split", "buyback", "rights issue", "record date", "ex-date", "fund raise", "qip"
            )),
            new NewsTypeRule("MANAGEMENT", "Management / Guidance", List.of(
                    "guidance", "outlook", "management", "ceo", "cfo", "resigns", "resignation", "appoints", "demand", "capacity"
            )),
            new NewsTypeRule("MNA", "Merger / Acquisition", List.of(
                    "merger", "acquisition", "acquires", "takeover", "demerger", "joint venture", "jv", "subsidiary"
            )),
            new NewsTypeRule("CREDIT_RATING", "Credit Rating", List.of(
                    "credit rating", "rating upgrade", "rating downgrade", "crisil", "icra", "care ratings", "india ratings"
            )),
            new NewsTypeRule("SECTOR", "Sector / Macro", List.of(
                    "sector", "policy", "budget", "import duty", "export duty", "crude", "rupee", "interest rate", "fed", "inflation"
            ))
    );

    private final NewsSignalService newsSignalService;
    private final OfficialNiftyUniverseService officialNiftyUniverseService;
    private final StocksService stocksService;

    public NewsDashboardService(
            NewsSignalService newsSignalService,
            OfficialNiftyUniverseService officialNiftyUniverseService,
            StocksService stocksService
    ) {
        this.newsSignalService = newsSignalService;
        this.officialNiftyUniverseService = officialNiftyUniverseService;
        this.stocksService = stocksService;
    }

    public NewsDashboardResponse dashboard(Integer limit, String symbolsCsv) {
        int normalizedLimit = normalizeLimit(limit);
        List<Stock> stocks = requestedStocks(symbolsCsv, normalizedLimit);
        OffsetDateTime generatedAt = OffsetDateTime.now();
        List<NewsDashboardResponse.NewsDashboardRow> rows = new ArrayList<>();

        for (Stock stock : stocks) {
            NewsSignalResponse signal = newsSignalService.signal(stock.symbol(), stock.companyName());
            for (SourceItem item : signal.items()) {
                rows.add(toRow(stock, signal, item));
            }
        }

        rows = rows.stream()
                .sorted(Comparator
                        .comparing(NewsDashboardResponse.NewsDashboardRow::publishedAt, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(NewsDashboardResponse.NewsDashboardRow::confidence, Comparator.reverseOrder()))
                .toList();

        List<NewsDashboardResponse.NewsStockChip> chips = chips(stocks, rows);
        List<NewsDashboardResponse.NewsDashboardSection> sections = sections(rows);
        List<NewsDashboardResponse.NewsTypeSummary> newsTypes = newsTypes(rows);
        String sourceStatus = rows.isEmpty() ? "unavailable" : rows.stream()
                .anyMatch(row -> "fresh".equalsIgnoreCase(row.freshness()) || "recent".equalsIgnoreCase(row.freshness()))
                ? "public-rss"
                : "stale-public-rss";
        String summary = rows.isEmpty()
                ? "No symbol-matched public RSS market news was collected for the selected stock universe."
                : "Collected " + rows.size() + " stock-wise news item(s) across " + chips.size() + " stock(s). Use this as catalyst context, then confirm price and volume before trade entry.";

        return new NewsDashboardResponse(
                generatedAt,
                sourceStatus,
                summary,
                stocks.size(),
                rows.size(),
                newsTypes,
                chips,
                sections,
                rows
        );
    }

    private List<Stock> requestedStocks(String symbolsCsv, int limit) {
        if (symbolsCsv != null && !symbolsCsv.isBlank()) {
            Map<String, Stock> unique = new LinkedHashMap<>();
            for (String rawSymbol : symbolsCsv.split(",")) {
                String symbol = rawSymbol.trim().toUpperCase(Locale.ROOT);
                if (symbol.isBlank()) {
                    continue;
                }
                Stock stock = stocksService.searchStocks(symbol, 1).stream()
                        .filter(match -> match.symbol().equalsIgnoreCase(symbol))
                        .findFirst()
                        .orElseGet(() -> new Stock(symbol, symbol, "Market"));
                unique.putIfAbsent(stock.symbol(), stock);
                if (unique.size() >= limit) {
                    break;
                }
            }
            return new ArrayList<>(unique.values());
        }
        return officialNiftyUniverseService.select(limit).stocks().stream()
                .limit(limit)
                .toList();
    }

    private NewsDashboardResponse.NewsDashboardRow toRow(Stock stock, NewsSignalResponse signal, SourceItem item) {
        String text = ((item.title() == null ? "" : item.title()) + " " + (item.summary() == null ? "" : item.summary())).toLowerCase(Locale.ROOT);
        int score = sentimentScore(text);
        String impact = impact(score, signal.sentiment());
        NewsTypeRule newsType = newsType(text);
        int confidence = confidence(score, item.freshness(), signal.sourceStatus());
        String signalLabel = signalLabel(impact, confidence, item.freshness());
        String section = section(newsType.code(), impact, confidence, item.freshness());
        String summary = item.summary() == null || item.summary().isBlank() ? signal.summary() : item.summary();

        return new NewsDashboardResponse.NewsDashboardRow(
                stock.symbol() + "-" + Math.abs(Objects.hash(item.title(), item.sourceUrl(), item.publishedAt())),
                stock.symbol(),
                stock.companyName(),
                stock.sector(),
                item.title(),
                item.sourceName(),
                item.sourceUrl(),
                item.publishedAt(),
                item.freshness(),
                item.sourceStatus(),
                newsType.code(),
                newsType.label(),
                impact,
                signalLabel,
                confidence,
                expertView(newsType, impact, item.freshness()),
                summary,
                keyPoints(stock, newsType, impact, summary, item.freshness()),
                risks(newsType, impact, item.freshness()),
                section
        );
    }

    private NewsTypeRule newsType(String text) {
        for (NewsTypeRule rule : NEWS_TYPE_RULES) {
            for (String keyword : rule.keywords()) {
                if (text.contains(keyword)) {
                    return rule;
                }
            }
        }
        return new NewsTypeRule("GENERAL", "General Stock News", List.of());
    }

    private int sentimentScore(String text) {
        int score = 0;
        for (String word : POSITIVE_WORDS) {
            if (containsWord(text, word)) {
                score++;
            }
        }
        for (String word : NEGATIVE_WORDS) {
            if (containsWord(text, word)) {
                score--;
            }
        }
        return score;
    }

    private boolean containsWord(String text, String word) {
        return text.matches(".*\\b" + java.util.regex.Pattern.quote(word) + "\\b.*");
    }

    private String impact(int score, String fallbackSentiment) {
        if (score > 0 || "Positive".equalsIgnoreCase(fallbackSentiment)) {
            return "Positive";
        }
        if (score < 0 || "Negative".equalsIgnoreCase(fallbackSentiment)) {
            return "Negative";
        }
        return "Neutral";
    }

    private int confidence(int score, String freshness, String sourceStatus) {
        int confidence = 52 + Math.min(18, Math.abs(score) * 7);
        if ("fresh".equalsIgnoreCase(freshness)) {
            confidence += 18;
        } else if ("recent".equalsIgnoreCase(freshness)) {
            confidence += 12;
        } else if ("stale".equalsIgnoreCase(freshness)) {
            confidence -= 18;
        }
        if ("public-rss".equalsIgnoreCase(sourceStatus)) {
            confidence += 6;
        }
        return Math.max(35, Math.min(88, confidence));
    }

    private String signalLabel(String impact, int confidence, String freshness) {
        if ("stale".equalsIgnoreCase(freshness)) {
            return "WAIT";
        }
        if ("Positive".equalsIgnoreCase(impact) && confidence >= 65) {
            return "BUY WATCH";
        }
        if ("Negative".equalsIgnoreCase(impact) && confidence >= 65) {
            return "SELL WATCH";
        }
        if ("Negative".equalsIgnoreCase(impact)) {
            return "AVOID";
        }
        return "WAIT";
    }

    private String section(String newsType, String impact, int confidence, String freshness) {
        if ("stale".equalsIgnoreCase(freshness)) {
            return "background";
        }
        if (List.of("RESULT", "REGULATORY", "LEGAL", "ORDER_WIN", "BROKERAGE", "BULK_BLOCK_DEAL").contains(newsType)) {
            return "high-impact";
        }
        if (confidence >= 72) {
            return "high-impact";
        }
        if ("Positive".equalsIgnoreCase(impact)) {
            return "buy-watch";
        }
        if ("Negative".equalsIgnoreCase(impact)) {
            return "sell-avoid";
        }
        return "market-wide";
    }

    private String expertView(NewsTypeRule newsType, String impact, String freshness) {
        if ("stale".equalsIgnoreCase(freshness)) {
            return "Background only; confirm latest source before acting.";
        }
        if ("RESULT".equals(newsType.code())) {
            return "Result catalyst; compare actual profit, revenue, margins, and guidance against market expectations.";
        }
        if ("ORDER_WIN".equals(newsType.code())) {
            return "Order-win catalyst; check order size versus market cap and confirm volume before entry.";
        }
        if ("BROKERAGE".equals(newsType.code())) {
            return "Analyst-view catalyst; useful for momentum, but confirm whether price already reacted.";
        }
        if ("REGULATORY".equals(newsType.code()) || "LEGAL".equals(newsType.code())) {
            return "Regulatory/legal catalyst; treat negative headlines as high-risk until details are confirmed.";
        }
        if ("BULK_BLOCK_DEAL".equals(newsType.code())) {
            return "Institutional activity catalyst; check buyer/seller quality and price action follow-through.";
        }
        if ("CORPORATE_ACTION".equals(newsType.code())) {
            return "Corporate-action catalyst; verify record date, size, and whether it is already priced in.";
        }
        if ("Positive".equalsIgnoreCase(impact)) {
            return "Bullish catalyst watch; confirm volume, VWAP, and breakout level.";
        }
        if ("Negative".equalsIgnoreCase(impact)) {
            return "Cautious to bearish; avoid long entry unless price action rejects the news.";
        }
        return "Neutral context; wait for market confirmation.";
    }

    private List<String> keyPoints(Stock stock, NewsTypeRule newsType, String impact, String summary, String freshness) {
        List<String> points = new ArrayList<>();
        points.add(stock.symbol() + " has a " + newsType.label().toLowerCase(Locale.ROOT) + " catalyst with " + impact.toLowerCase(Locale.ROOT) + " impact.");
        points.add("Freshness is " + freshness + ", so treat the signal according to intraday recency.");
        points.add(newsTypeIntradayReason(newsType.code()));
        if (summary != null && !summary.isBlank()) {
            points.add(summary);
        }
        points.add("Use with live price, volume spike, VWAP, and support/resistance confirmation.");
        return points;
    }

    private String newsTypeIntradayReason(String newsType) {
        return switch (newsType) {
            case "RESULT" -> "Results move intraday when numbers or guidance differ from market expectations.";
            case "ORDER_WIN" -> "Order wins matter when the order size is meaningful for future revenue.";
            case "BROKERAGE" -> "Brokerage changes can trigger momentum, especially in liquid large-cap stocks.";
            case "REGULATORY" -> "Regulatory updates can quickly change risk perception and valuation.";
            case "LEGAL" -> "Legal outcomes can create sudden gap-up or gap-down risk.";
            case "BULK_BLOCK_DEAL" -> "Large deals reveal institutional interest or supply pressure.";
            case "CORPORATE_ACTION" -> "Corporate actions can create event-driven demand but may already be priced.";
            case "MANAGEMENT" -> "Management guidance changes trader expectation for future growth or margins.";
            case "MNA" -> "M&A can reprice growth, debt, and ownership expectations quickly.";
            case "CREDIT_RATING" -> "Rating changes affect funding cost and balance-sheet confidence.";
            case "SECTOR" -> "Sector or macro news can move all related stocks together.";
            default -> "General headlines need stronger price and volume confirmation before intraday action.";
        };
    }

    private List<String> risks(NewsTypeRule newsType, String impact, String freshness) {
        List<String> risks = new ArrayList<>();
        if ("stale".equalsIgnoreCase(freshness)) {
            risks.add("Stale news can already be priced in.");
        }
        if ("Neutral".equalsIgnoreCase(impact)) {
            risks.add("Headline does not clearly show bullish or bearish direction.");
        }
        if ("BROKERAGE".equals(newsType.code())) {
            risks.add("Brokerage calls can be delayed versus market price reaction.");
        }
        if ("RESULT".equals(newsType.code())) {
            risks.add("Good or bad results can reverse if margin/guidance details conflict with the headline.");
        }
        if ("ORDER_WIN".equals(newsType.code())) {
            risks.add("Small orders may not materially change earnings even if the headline sounds positive.");
        }
        risks.add("Public RSS headlines may miss source nuance; open the source before taking large size.");
        risks.add("News impact can reverse quickly if index trend or volume does not confirm.");
        return risks;
    }

    private List<NewsDashboardResponse.NewsStockChip> chips(
            List<Stock> stocks,
            List<NewsDashboardResponse.NewsDashboardRow> rows
    ) {
        Map<String, List<NewsDashboardResponse.NewsDashboardRow>> bySymbol = rows.stream()
                .collect(Collectors.groupingBy(NewsDashboardResponse.NewsDashboardRow::symbol, LinkedHashMap::new, Collectors.toList()));
        List<NewsDashboardResponse.NewsStockChip> chips = new ArrayList<>();
        for (Stock stock : stocks) {
            List<NewsDashboardResponse.NewsDashboardRow> stockRows = bySymbol.getOrDefault(stock.symbol(), List.of());
            NewsDashboardResponse.NewsDashboardRow top = stockRows.stream()
                    .max(Comparator.comparing(NewsDashboardResponse.NewsDashboardRow::confidence))
                    .orElse(null);
            chips.add(new NewsDashboardResponse.NewsStockChip(
                    stock.symbol(),
                    stock.companyName(),
                    stock.sector(),
                    stockRows.size(),
                    top == null ? "NO NEWS" : top.signal(),
                    top == null ? 0 : top.confidence(),
                    top == null ? "No fresh stock-wise news found." : top.headline()
            ));
        }
        return chips;
    }

    private List<NewsDashboardResponse.NewsDashboardSection> sections(List<NewsDashboardResponse.NewsDashboardRow> rows) {
        return List.of(
                section("high-impact", "High Impact News", "Fresh/recent headlines with the strongest possible intraday relevance.", rows),
                section("buy-watch", "Buy Opportunity News", "Positive catalyst candidates that still need chart confirmation.", rows),
                section("sell-avoid", "Sell/Avoid News", "Negative catalyst candidates and caution flags.", rows),
                section("market-wide", "Market-Wide / Neutral", "Neutral stock news and broader context that may affect sentiment.", rows),
                section("background", "Background / Already Priced", "Stale or lower-urgency news that should not drive immediate entries.", rows)
        );
    }

    private List<NewsDashboardResponse.NewsTypeSummary> newsTypes(List<NewsDashboardResponse.NewsDashboardRow> rows) {
        Map<String, List<NewsDashboardResponse.NewsDashboardRow>> byType = rows.stream()
                .collect(Collectors.groupingBy(NewsDashboardResponse.NewsDashboardRow::newsType, LinkedHashMap::new, Collectors.toList()));
        return byType.entrySet().stream()
                .map(entry -> {
                    NewsDashboardResponse.NewsDashboardRow latest = entry.getValue().stream()
                            .max(Comparator.comparing(NewsDashboardResponse.NewsDashboardRow::publishedAt, Comparator.nullsLast(Comparator.naturalOrder())))
                            .orElse(null);
                    return new NewsDashboardResponse.NewsTypeSummary(
                            entry.getKey(),
                            latest == null ? newsTypeLabel(entry.getKey()) : latest.newsTypeLabel(),
                            entry.getValue().size(),
                            latest == null ? "" : latest.symbol(),
                            latest == null ? "" : latest.headline(),
                            latest == null ? null : latest.publishedAt()
                    );
                })
                .sorted(Comparator
                        .comparing(NewsDashboardResponse.NewsTypeSummary::latestPublishedAt, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(NewsDashboardResponse.NewsTypeSummary::count, Comparator.reverseOrder()))
                .toList();
    }

    private String newsTypeLabel(String code) {
        return NEWS_TYPE_RULES.stream()
                .filter(rule -> rule.code().equals(code))
                .map(NewsTypeRule::label)
                .findFirst()
                .orElse("General Stock News");
    }

    private NewsDashboardResponse.NewsDashboardSection section(
            String code,
            String label,
            String summary,
            List<NewsDashboardResponse.NewsDashboardRow> rows
    ) {
        return new NewsDashboardResponse.NewsDashboardSection(
                code,
                label,
                summary,
                rows.stream()
                        .filter(row -> code.equals(row.section()))
                        .limit(8)
                        .toList()
        );
    }

    private int normalizeLimit(Integer limit) {
        if (limit == null || limit <= 0) {
            return DEFAULT_LIMIT;
        }
        return Math.min(MAX_LIMIT, limit);
    }

    private record NewsTypeRule(String code, String label, List<String> keywords) {
    }
}
