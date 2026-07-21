package com.aiceo.ism.signals;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.aiceo.ism.ai.AiReasoningService;
import com.aiceo.ism.deals.InstitutionalDealService;
import com.aiceo.ism.market.IntradaySnapshot;
import com.aiceo.ism.market.MarketDataProvider;
import com.aiceo.ism.market.ZerodhaHistoricalCandleService;
import com.aiceo.ism.marketmovers.MarketMoverCategoryResult;
import com.aiceo.ism.marketmovers.MarketMoverItem;
import com.aiceo.ism.marketmovers.MarketMoversService;
import com.aiceo.ism.stocks.Stock;
import com.aiceo.ism.stocks.StockCandle;
import com.aiceo.ism.stocks.StockCandlesResponse;

@Service
public class TrendingNewsService {
    private static final int DEFAULT_LIMIT = 80;

    private final InstitutionalDealService institutionalDealService;
    private final MarketMoversService marketMoversService;
    private final MarketNewsIntelligenceService marketNewsIntelligenceService;
    private final AiReasoningService aiReasoningService;
    private final MarketDataProvider marketDataProvider;
    private final ZerodhaHistoricalCandleService historicalCandleService;
    private final JdbcTemplate jdbcTemplate;

    public TrendingNewsService(
            InstitutionalDealService institutionalDealService,
            MarketMoversService marketMoversService,
            MarketNewsIntelligenceService marketNewsIntelligenceService,
            AiReasoningService aiReasoningService,
            MarketDataProvider marketDataProvider,
            ZerodhaHistoricalCandleService historicalCandleService,
            JdbcTemplate jdbcTemplate
    ) {
        this.institutionalDealService = institutionalDealService;
        this.marketMoversService = marketMoversService;
        this.marketNewsIntelligenceService = marketNewsIntelligenceService;
        this.aiReasoningService = aiReasoningService;
        this.marketDataProvider = marketDataProvider;
        this.historicalCandleService = historicalCandleService;
        this.jdbcTemplate = jdbcTemplate;
    }

    public TrendingNewsDashboardResponse dashboard(Integer limit, String manualSymbolsCsv, String oiSymbolsCsv, String sourceCodesCsv) {
        int normalizedLimit = limit == null || limit <= 0 ? DEFAULT_LIMIT : Math.min(150, limit);
        List<TrendingNewsSourceGroup> groups = sourceGroups(manualSymbolsCsv, oiSymbolsCsv, sourceCodesCsv);
        LinkedHashSet<String> uniqueSymbols = new LinkedHashSet<>();
        for (TrendingNewsSourceGroup group : groups) {
            uniqueSymbols.addAll(group.symbols());
        }
        List<String> symbols = uniqueSymbols.stream().limit(normalizedLimit).toList();
        String symbolsCsv = String.join(",", symbols);
        NewsDashboardResponse dashboard = marketNewsIntelligenceService.dashboard(normalizedLimit, symbolsCsv);
        List<StockNewsAiBrief> aiBriefs = stockNewsBriefs(dashboard, groups);
        MarketNewsRecommendationResponse recommendations = recommendations(dashboard, groups);
        String sourceStatus = dashboard.sourceStatus();
        String summary = symbols.isEmpty()
                ? "No trending symbols found yet. Upload deals, refresh movers, run OI analysis, or add manual symbols."
                : "Built a trending news universe from deals, OI, movers, volume, positions, and manual symbols; checked news for " + symbols.size() + " stock(s).";
        return new TrendingNewsDashboardResponse(
                OffsetDateTime.now(),
                sourceStatus,
                summary,
                symbols.size(),
                symbols,
                groups,
                aiBriefs,
                dashboard,
                recommendations
        );
    }

    private List<TrendingNewsSourceGroup> sourceGroups(String manualSymbolsCsv, String oiSymbolsCsv, String sourceCodesCsv) {
        Set<String> selectedSources = parseSourceCodes(sourceCodesCsv);
        List<TrendingNewsSourceGroup> groups = new ArrayList<>();
        addIfSelected(groups, selectedSources, group("bulk-deals", "Bulk Deals", "Latest uploaded bulk deal symbols.", institutionalDealService.latestSymbols("BULK_DEAL")));
        addIfSelected(groups, selectedSources, group("block-deals", "Block Deals", "Latest uploaded block deal symbols.", institutionalDealService.latestSymbols("BLOCK_DEAL")));
        addIfSelected(groups, selectedSources, group("oi", "OI Trending", "Symbols from today's OI analysis page.", parseSymbols(oiSymbolsCsv)));
        addIfSelected(groups, selectedSources, group("top-gainers", "Top Gainers", "Groww top gainers currently in focus.", marketMoverSymbols("top-gainers")));
        addIfSelected(groups, selectedSources, group("top-losers", "Top Losers", "Groww top losers currently in focus.", marketMoverSymbols("top-losers")));
        addIfSelected(groups, selectedSources, group("volume-shockers", "Volume Shockers", "Groww volume shocker stocks.", marketMoverSymbols("volume-shockers")));
        addIfSelected(groups, selectedSources, group("top-volume", "Top By Volume", "Groww highest-volume stocks.", marketMoverSymbols("top-volume")));
        addIfSelected(groups, selectedSources, group("positions", "Open Positions", "Stocks currently tracked in Positions.", openPositionSymbols()));
        groups.add(group("manual", "Manual Watchlist", "Symbols entered directly on News page.", parseSymbols(manualSymbolsCsv)));
        return groups.stream().filter(group -> group.count() > 0).toList();
    }

    private void addIfSelected(List<TrendingNewsSourceGroup> groups, Set<String> selectedSources, TrendingNewsSourceGroup group) {
        if (selectedSources.isEmpty() || selectedSources.contains(group.code())) {
            groups.add(group);
        }
    }

    private Set<String> parseSourceCodes(String sourceCodesCsv) {
        if (sourceCodesCsv == null || sourceCodesCsv.isBlank() || "all".equalsIgnoreCase(sourceCodesCsv.trim())) {
            return Set.of();
        }
        return java.util.Arrays.stream(sourceCodesCsv.split(","))
                .map(value -> value.trim().toLowerCase(Locale.ROOT))
                .filter(value -> !value.isBlank())
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private TrendingNewsSourceGroup group(String code, String label, String summary, List<String> symbols) {
        List<String> unique = symbols.stream()
                .map(this::normalizeSymbol)
                .filter(symbol -> !symbol.isBlank())
                .distinct()
                .toList();
        return new TrendingNewsSourceGroup(code, label, summary, unique.size(), unique);
    }

    private List<String> marketMoverSymbols(String category) {
        try {
            MarketMoverCategoryResult result = marketMoversService.category(category, false);
            return result.items().stream()
                    .map(MarketMoverItem::matchedSymbol)
                    .filter(symbol -> symbol != null && !symbol.isBlank())
                    .toList();
        } catch (RuntimeException exception) {
            return List.of();
        }
    }

    private List<String> openPositionSymbols() {
        try {
            return jdbcTemplate.queryForList("""
                    SELECT DISTINCT symbol
                    FROM open_positions
                    WHERE status = 'OPEN'
                    ORDER BY symbol
                    """, String.class);
        } catch (RuntimeException exception) {
            return List.of();
        }
    }

    private List<String> parseSymbols(String symbolsCsv) {
        if (symbolsCsv == null || symbolsCsv.isBlank()) {
            return List.of();
        }
        return java.util.Arrays.stream(symbolsCsv.split(","))
                .map(this::normalizeSymbol)
                .filter(symbol -> !symbol.isBlank())
                .toList();
    }

    private String normalizeSymbol(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        if (normalized.contains(":")) {
            normalized = normalized.substring(normalized.indexOf(':') + 1);
        }
        return normalized.replace(".NS", "").replace("-EQ", "").replace(" ", "");
    }

    private MarketNewsRecommendationResponse recommendations(
            NewsDashboardResponse dashboard,
            List<TrendingNewsSourceGroup> groups
    ) {
        Map<String, List<String>> sourceLabelsBySymbol = sourceLabelsBySymbol(groups);
        List<MarketNewsRecommendation> rows = dashboard.rows().stream()
                .collect(Collectors.groupingBy(NewsDashboardResponse.NewsDashboardRow::symbol, LinkedHashMap::new, Collectors.toList()))
                .entrySet().stream()
                .map(entry -> recommendation(entry.getValue(), sourceLabelsBySymbol.getOrDefault(entry.getKey(), List.of())))
                .sorted(Comparator.comparingInt(MarketNewsRecommendation::confidence).reversed()
                        .thenComparing(MarketNewsRecommendation::latestPublishedAt, Comparator.reverseOrder()))
                .limit(40)
                .toList();
        return new MarketNewsRecommendationResponse(
                OffsetDateTime.now(),
                "trending-" + dashboard.sourceStatus(),
                rows.isEmpty()
                        ? "No symbol-matched news found for the current trending universe."
                        : "Recommendations combine trending-source evidence with latest stored and targeted Google RSS news.",
                dashboard.rows().size(),
                rows
        );
    }

    private Map<String, List<String>> sourceLabelsBySymbol(List<TrendingNewsSourceGroup> groups) {
        Map<String, List<String>> result = new LinkedHashMap<>();
        for (TrendingNewsSourceGroup group : groups) {
            for (String symbol : group.symbols()) {
                result.computeIfAbsent(symbol, ignored -> new ArrayList<>()).add(group.label());
            }
        }
        return result;
    }

    private List<StockNewsAiBrief> stockNewsBriefs(NewsDashboardResponse dashboard, List<TrendingNewsSourceGroup> groups) {
        Map<String, List<String>> sourceLabelsBySymbol = sourceLabelsBySymbol(groups);
        return dashboard.rows().stream()
                .collect(Collectors.groupingBy(NewsDashboardResponse.NewsDashboardRow::symbol, LinkedHashMap::new, Collectors.toList()))
                .entrySet().stream()
                .map(entry -> stockNewsBrief(entry.getValue(), sourceLabelsBySymbol.getOrDefault(entry.getKey(), List.of())))
                .sorted(Comparator.comparing(StockNewsAiBrief::latestPublishedAt, Comparator.reverseOrder())
                        .thenComparing(Comparator.comparingInt(StockNewsAiBrief::confidence).reversed()))
                .limit(40)
                .toList();
    }

    private StockNewsAiBrief stockNewsBrief(List<NewsDashboardResponse.NewsDashboardRow> rows, List<String> sourceLabels) {
        List<NewsDashboardResponse.NewsDashboardRow> sortedRows = rows.stream()
                .sorted(Comparator.comparing(NewsDashboardResponse.NewsDashboardRow::publishedAt, Comparator.reverseOrder())
                        .thenComparing(NewsDashboardResponse.NewsDashboardRow::confidence, Comparator.reverseOrder()))
                .toList();
        NewsDashboardResponse.NewsDashboardRow top = sortedRows.stream()
                .max(Comparator.comparingInt(NewsDashboardResponse.NewsDashboardRow::confidence))
                .orElse(sortedRows.get(0));
        List<String> sourceNames = sortedRows.stream()
                .map(NewsDashboardResponse.NewsDashboardRow::sourceName)
                .filter(value -> value != null && !value.isBlank())
                .distinct()
                .limit(8)
                .toList();
        List<String> sourceUrls = sortedRows.stream()
                .map(NewsDashboardResponse.NewsDashboardRow::sourceUrl)
                .filter(value -> value != null && !value.isBlank())
                .distinct()
                .limit(8)
                .toList();
        List<String> bulletSummary = sortedRows.stream()
                .map(row -> row.sourceName() + ": " + row.headline())
                .distinct()
                .limit(5)
                .toList();
        List<String> positiveBulletSummary = sentimentBullets(sortedRows, "Positive");
        List<String> negativeBulletSummary = sentimentBullets(sortedRows, "Negative");
        long positive = sortedRows.stream().filter(row -> "Positive".equalsIgnoreCase(row.impact())).count();
        long negative = sortedRows.stream().filter(row -> "Negative".equalsIgnoreCase(row.impact())).count();
        String sourceContext = sourceLabels.isEmpty() ? "news-only stock" : "stock also appears in " + String.join(", ", new LinkedHashSet<>(sourceLabels));
        String bearishReason = bearishReason(sortedRows);
        String bullishReason = bullishReason(sortedRows);
        String marketQuestionContext = marketQuestionContext(top.symbol(), top.companyName(), top.sector());
        String prediction = prediction(positive, negative, top.confidence());
        int confidence = Math.min(94, Math.max(45, top.confidence() + Math.min(10, sortedRows.size() * 2) + Math.min(8, sourceLabels.size() * 2)));
        String finalSummary = fallbackFinalSummary(top.symbol(), sourceContext, positive, negative, top.summary());
        StockNewsAiBrief fallback = new StockNewsAiBrief(
                top.symbol(),
                top.companyName(),
                top.sector(),
                sourceUrls.isEmpty() ? sourceNames.size() : sourceUrls.size(),
                sourceNames,
                bulletSummary,
                positiveBulletSummary,
                negativeBulletSummary,
                bearishReason,
                bullishReason,
                previousTradingDayMove(marketQuestionContext),
                previousTradingDayReason(marketQuestionContext),
                prediction,
                finalSummary,
                shortHeadline(top.symbol(), positive, negative, top.headline()),
                confidence,
                sortedRows.stream().map(NewsDashboardResponse.NewsDashboardRow::publishedAt).max(Comparator.naturalOrder()).orElse(top.publishedAt()),
                top.sourceStatus(),
                sourceUrls
        );
        return aiReasoningService.summarizeStockNewsBrief(top.symbol(), top.companyName(), top.sector(), sortedRows, sourceLabels, fallback, marketQuestionContext)
                .orElse(fallback);
    }

    private String marketQuestionContext(String symbol, String companyName, String sector) {
        StringBuilder context = new StringBuilder();
        try {
            IntradaySnapshot snapshot = marketDataProvider.fastIntradaySnapshot(new Stock(symbol, companyName, sector));
            double dayChangePercent = percent(snapshot.currentPrice() - snapshot.previousClose(), snapshot.previousClose());
            double openGapPercent = percent(snapshot.open() - snapshot.previousClose(), snapshot.previousClose());
            context.append("Zerodha quote/snapshot: current Rs ").append(round(snapshot.currentPrice()))
                    .append(", previous close Rs ").append(round(snapshot.previousClose()))
                    .append(", today change ").append(signed(dayChangePercent)).append("%")
                    .append(", open Rs ").append(round(snapshot.open()))
                    .append(", high Rs ").append(round(snapshot.high()))
                    .append(", low Rs ").append(round(snapshot.low()))
                    .append(", open gap ").append(signed(openGapPercent)).append("%")
                    .append(", volume ").append(snapshot.volume())
                    .append(", relative volume ").append(round(snapshot.relativeVolume())).append("x")
                    .append(", VWAP Rs ").append(round(snapshot.vwap()))
                    .append(", EMA9 Rs ").append(round(snapshot.ema9()))
                    .append(", EMA20 Rs ").append(round(snapshot.ema20()))
                    .append(", RSI ").append(round(snapshot.rsi()))
                    .append(", source ").append(marketDataProvider.sourceStatus()).append(". ");
        } catch (RuntimeException exception) {
            context.append("Zerodha quote/snapshot unavailable: ").append(exception.getMessage()).append(". ");
        }
        try {
            StockCandlesResponse daily = historicalCandleService.dailyPriceCandles(symbol, "NSE", 20);
            List<StockCandle> candles = daily.candles().stream()
                    .sorted(Comparator.comparing(StockCandle::time))
                    .toList();
            if (candles.size() >= 2) {
                StockCandle previousTradingDay = candles.get(candles.size() - 1);
                StockCandle dayBefore = candles.get(candles.size() - 2);
                double intradayMove = percent(previousTradingDay.close() - previousTradingDay.open(), previousTradingDay.open());
                double closeToCloseMove = percent(previousTradingDay.close() - dayBefore.close(), dayBefore.close());
                context.append("Zerodha previous trading day daily candle: date ")
                        .append(previousTradingDay.time().toLocalDate())
                        .append(", open Rs ").append(round(previousTradingDay.open()))
                        .append(", high Rs ").append(round(previousTradingDay.high()))
                        .append(", low Rs ").append(round(previousTradingDay.low()))
                        .append(", close Rs ").append(round(previousTradingDay.close()))
                        .append(", volume ").append(previousTradingDay.volume())
                        .append(", intraday move ").append(signed(intradayMove)).append("%")
                        .append(", close-to-close move vs prior day ").append(signed(closeToCloseMove)).append("%")
                        .append(", source ").append(daily.sourceStatus()).append(".");
            } else {
                context.append("Zerodha previous trading day daily candle unavailable; source ").append(daily.sourceStatus()).append(".");
            }
        } catch (RuntimeException exception) {
            context.append(" Zerodha previous trading day daily candle unavailable: ").append(exception.getMessage()).append(".");
        }
        return context.toString();
    }

    private String previousTradingDayMove(String marketQuestionContext) {
        int index = marketQuestionContext.indexOf("Zerodha previous trading day daily candle:");
        if (index < 0) {
            return "Unavailable from Zerodha";
        }
        return marketQuestionContext.substring(index);
    }

    private String previousTradingDayReason(String marketQuestionContext) {
        if (marketQuestionContext.contains("close-to-close move vs prior day")) {
            return "Based on Zerodha daily OHLC; AI can explain the movement using this verified price context and the separate news summary.";
        }
        return "Zerodha daily OHLC was unavailable, so previous trading-day movement cannot be verified.";
    }

    private double percent(double numerator, double denominator) {
        if (denominator == 0 || Double.isNaN(denominator) || Double.isInfinite(denominator)) {
            return 0;
        }
        return numerator / denominator * 100;
    }

    private String signed(double value) {
        return (value >= 0 ? "+" : "") + round(value);
    }

    private double round(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return 0;
        }
        return Math.round(value * 100.0) / 100.0;
    }

    private List<String> sentimentBullets(List<NewsDashboardResponse.NewsDashboardRow> rows, String impact) {
        List<String> bullets = rows.stream()
                .filter(row -> impact.equalsIgnoreCase(row.impact()))
                .map(row -> row.sourceName() + ": " + row.headline())
                .distinct()
                .limit(5)
                .toList();
        if (!bullets.isEmpty()) {
            return bullets;
        }
        String label = "Positive".equalsIgnoreCase(impact) ? "positive" : "negative";
        return List.of("No clear " + label + " news point was found in the matched RSS rows.");
    }

    private String bearishReason(List<NewsDashboardResponse.NewsDashboardRow> rows) {
        return rows.stream()
                .filter(row -> "Negative".equalsIgnoreCase(row.impact()))
                .findFirst()
                .map(row -> "Price can fall if traders react to this negative/weak catalyst: " + row.headline())
                .orElse("No clear bearish catalyst was found in the supplied RSS rows; downside risk is mainly stale news, weak follow-through, or broader market pressure.");
    }

    private String bullishReason(List<NewsDashboardResponse.NewsDashboardRow> rows) {
        return rows.stream()
                .filter(row -> "Positive".equalsIgnoreCase(row.impact()))
                .findFirst()
                .map(row -> "Price can gain if traders react to this positive catalyst: " + row.headline())
                .orElse("No clear bullish catalyst was found in the supplied RSS rows; upside needs price/volume confirmation or a fresh positive headline.");
    }

    private String prediction(long positive, long negative, int topConfidence) {
        if (positive > negative && topConfidence >= 65) {
            return "Bullish watch";
        }
        if (negative > positive && topConfidence >= 65) {
            return "Bearish watch";
        }
        if (positive != negative) {
            return positive > negative ? "Mild bullish watch" : "Mild bearish watch";
        }
        return "Neutral wait";
    }

    private String shortHeadline(String symbol, long positive, long negative, String fallbackHeadline) {
        if (positive > negative) {
            return symbol + " news flow leans positive";
        }
        if (negative > positive) {
            return symbol + " news flow flags caution";
        }
        return fallbackHeadline;
    }

    private String fallbackFinalSummary(String symbol, String sourceContext, long positive, long negative, String topSummary) {
        String bias = positive > negative
                ? "news flow is leaning constructive"
                : negative > positive
                ? "news flow is carrying caution"
                : "news flow is mixed";
        return symbol + " " + bias + " while " + sourceContext + ". " + topSummary
                + " Treat the setup as an intraday watchlist idea until price, volume, and risk confirmation agree.";
    }

    private MarketNewsRecommendation recommendation(List<NewsDashboardResponse.NewsDashboardRow> rows, List<String> sourceLabels) {
        NewsDashboardResponse.NewsDashboardRow top = rows.stream()
                .max(Comparator.comparingInt(NewsDashboardResponse.NewsDashboardRow::confidence))
                .orElse(rows.get(0));
        long positive = rows.stream().filter(row -> "Positive".equalsIgnoreCase(row.impact())).count();
        long negative = rows.stream().filter(row -> "Negative".equalsIgnoreCase(row.impact())).count();
        String sentiment = positive > negative ? "Bullish" : negative > positive ? "Bearish" : "Neutral";
        int sourceBoost = Math.min(12, sourceLabels.size() * 3);
        int confidence = Math.min(94, Math.max(45, top.confidence() + sourceBoost + Math.min(8, rows.size() * 2)));
        String action = action(sentiment, confidence, sourceLabels);
        String sources = sourceLabels.isEmpty() ? "Trending source: news only" : "Trending sources: " + String.join(", ", new LinkedHashSet<>(sourceLabels));
        return new MarketNewsRecommendation(
                top.symbol(),
                top.companyName(),
                top.sector(),
                top.summary(),
                top.newsTypeLabel(),
                sentiment,
                confidence >= 76 ? "High" : confidence >= 62 ? "Medium" : "Low",
                action,
                confidence,
                sources + ". News: " + top.expertView(),
                rows.size(),
                rows.stream().map(NewsDashboardResponse.NewsDashboardRow::publishedAt).max(Comparator.naturalOrder()).orElse(top.publishedAt()),
                top.sourceUrl()
        );
    }

    private String action(String sentiment, int confidence, List<String> sources) {
        Set<String> sourceSet = sources.stream().collect(Collectors.toSet());
        boolean strongTrending = sourceSet.stream().anyMatch(value -> value.contains("OI") || value.contains("Volume") || value.contains("Deals"));
        if ("Bullish".equals(sentiment) && confidence >= 68 && strongTrending) {
            return "BUY WATCH";
        }
        if ("Bearish".equals(sentiment) && confidence >= 68) {
            return "SELL/AVOID WATCH";
        }
        if ("Bullish".equals(sentiment)) {
            return "WAIT FOR BREAKOUT";
        }
        if ("Bearish".equals(sentiment)) {
            return "AVOID";
        }
        return "WAIT";
    }
}
