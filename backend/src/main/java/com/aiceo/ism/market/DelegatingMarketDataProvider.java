package com.aiceo.ism.market;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import com.aiceo.ism.stocks.Stock;

@Primary
@Component
public class DelegatingMarketDataProvider implements MarketDataProvider {
    private static final Duration LIVE_SNAPSHOT_CACHE_TTL = Duration.ofSeconds(30);

    private final String activeProvider;
    private final boolean allowTestDataProvider;
    private final TestDataMarketDataProvider testDataProvider;
    private final ZerodhaMarketDataProvider zerodhaProvider;
    private final ZerodhaAuthConfig zerodhaAuthConfig;
    private final BrokerSessionRepository brokerSessionRepository;
    private final ConcurrentMap<String, CachedSnapshot> liveSnapshotCache = new ConcurrentHashMap<>();
    private final ThreadLocal<String> lastOperationSourceStatus = ThreadLocal.withInitial(() -> "unavailable");

    public DelegatingMarketDataProvider(
            @Value("${app.market-data-provider:zerodha}") String activeProvider,
            @Value("${app.market-data.allow-test-data-provider:false}") boolean allowTestDataProvider,
            TestDataMarketDataProvider testDataProvider,
            ZerodhaMarketDataProvider zerodhaProvider,
            ZerodhaAuthConfig zerodhaAuthConfig,
            BrokerSessionRepository brokerSessionRepository
    ) {
        this.activeProvider = normalizeProvider(activeProvider);
        this.allowTestDataProvider = allowTestDataProvider;
        this.testDataProvider = testDataProvider;
        this.zerodhaProvider = zerodhaProvider;
        this.zerodhaAuthConfig = zerodhaAuthConfig;
        this.brokerSessionRepository = brokerSessionRepository;
    }

    @Override
    public List<Stock> listStocks() {
        if (useTestDataProvider()) {
            lastOperationSourceStatus.set("test-data");
            return testDataProvider.listStocks();
        }
        requireZerodhaReady();

        List<Stock> liveStocks = zerodhaProvider.listStocks();
        if (liveStocks.isEmpty()) {
            lastOperationSourceStatus.set("unavailable");
            throw new IllegalStateException("Zerodha instrument universe is empty. Sync instruments before scanning.");
        }
        lastOperationSourceStatus.set("live");
        return liveStocks;
    }

    @Override
    public List<Stock> listStocks(int limit) {
        int normalizedLimit = Math.max(1, limit);
        if (useTestDataProvider()) {
            lastOperationSourceStatus.set("test-data");
            return testDataProvider.listStocks(normalizedLimit);
        }
        requireZerodhaReady();

        List<Stock> liveStocks = zerodhaProvider.listStocks(normalizedLimit);
        if (liveStocks.isEmpty()) {
            lastOperationSourceStatus.set("unavailable");
            throw new IllegalStateException("Zerodha instrument universe is empty. Sync instruments before scanning.");
        }
        lastOperationSourceStatus.set("live");
        return liveStocks;
    }

    @Override
    public void prepareIntradayScan(List<Stock> stocks) {
        if (!useTestDataProvider()) {
            requireZerodhaReady();
            zerodhaProvider.prepareIntradayScan(stocks);
        }
    }

    @Override
    public void finishIntradayScan() {
        zerodhaProvider.finishIntradayScan();
    }

    @Override
    public MarketContext marketContext() {
        if (useTestDataProvider()) {
            lastOperationSourceStatus.set("test-data");
            return testDataProvider.marketContext();
        }
        requireZerodhaReady();

        MarketContext context = zerodhaProvider.marketContext();
        lastOperationSourceStatus.set("live");
        return context;
    }

    @Override
    public IntradaySnapshot intradaySnapshot(String symbol) {
        return intradaySnapshot(symbol, false);
    }

    @Override
    public IntradaySnapshot intradaySnapshot(Stock stock) {
        return intradaySnapshot(stock, false);
    }

    public IntradaySnapshot intradaySnapshot(String symbol, boolean forceRefresh) {
        return intradaySnapshot(new Stock(symbol, symbol, "Unknown"), forceRefresh);
    }

    public IntradaySnapshot intradaySnapshot(Stock stock, boolean forceRefresh) {
        if (useTestDataProvider()) {
            lastOperationSourceStatus.set("test-data");
            return testDataProvider.intradaySnapshot(stock == null ? null : stock.symbol());
        }
        requireZerodhaReady();

        String key = cacheKey(stock);
        CachedSnapshot cachedSnapshot = liveSnapshotCache.get(key);
        if (!forceRefresh && cachedSnapshot != null && !cachedSnapshot.expired()) {
            lastOperationSourceStatus.set(cachedSnapshot.sourceStatus());
            return cachedSnapshot.snapshot();
        }

        IntradaySnapshot liveSnapshot = zerodhaProvider.intradaySnapshot(stock);
        String sourceStatus = zerodhaProvider.sourceStatus();
        liveSnapshotCache.put(key, new CachedSnapshot(liveSnapshot, sourceStatus, OffsetDateTime.now().plus(LIVE_SNAPSHOT_CACHE_TTL)));
        lastOperationSourceStatus.set(sourceStatus);
        return liveSnapshot;
    }

    @Override
    public IntradaySnapshot fastIntradaySnapshot(Stock stock) {
        if (useTestDataProvider()) {
            lastOperationSourceStatus.set("test-data");
            return testDataProvider.intradaySnapshot(stock == null ? null : stock.symbol());
        }
        requireZerodhaReady();

        IntradaySnapshot liveSnapshot = zerodhaProvider.fastIntradaySnapshot(stock);
        String sourceStatus = zerodhaProvider.sourceStatus();
        lastOperationSourceStatus.set(sourceStatus);
        return liveSnapshot;
    }

    @Override
    public String sourceStatus() {
        return lastOperationSourceStatus.get();
    }

    private boolean useTestDataProvider() {
        return allowTestDataProvider && activeProvider.equals("test-data");
    }

    private void requireZerodhaReady() {
        if (!activeProvider.equals("zerodha")) {
            lastOperationSourceStatus.set("unavailable");
            throw new IllegalStateException("Only Zerodha is enabled for real scans. Configure app.market-data-provider=zerodha.");
        }
        if (!zerodhaAuthConfig.configured()) {
            lastOperationSourceStatus.set("unavailable");
            throw new IllegalStateException("Zerodha API credentials are not configured.");
        }
        if (!brokerSessionRepository.exists("zerodha")) {
            lastOperationSourceStatus.set("unavailable");
            throw new IllegalStateException("Zerodha login/session is not active.");
        }
    }

    private String normalizeProvider(String provider) {
        if (provider == null || provider.isBlank()) {
            return "zerodha";
        }
        return provider.trim().toLowerCase(Locale.ROOT);
    }

    private String normalizeSymbol(String symbol) {
        if (symbol == null || symbol.isBlank()) {
            return "RELIANCE";
        }
        return symbol.trim().toUpperCase(Locale.ROOT);
    }

    private String cacheKey(Stock stock) {
        String exchange = stock == null || stock.exchange() == null || stock.exchange().isBlank()
                ? "NSE"
                : stock.exchange().trim().toUpperCase(Locale.ROOT);
        return exchange + ":" + normalizeSymbol(stock == null ? null : stock.symbol());
    }

    private record CachedSnapshot(IntradaySnapshot snapshot, String sourceStatus, OffsetDateTime expiresAt) {
        boolean expired() {
            return OffsetDateTime.now().isAfter(expiresAt);
        }
    }
}
