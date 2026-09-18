package com.aiceo.ism.marketdepth;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.aiceo.ism.market.ZerodhaInstrument;
import com.aiceo.ism.market.ZerodhaInstrumentRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.annotation.PreDestroy;

@Service
public class MarketDepthService {
    private static final ZoneId INDIA_ZONE = ZoneId.of("Asia/Kolkata");
    private static final Duration STALE_AFTER = Duration.ofSeconds(15);

    private final DhanDepthConfig config;
    private final ZerodhaInstrumentRepository instrumentRepository;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final DhanDepthPacketDecoder decoder = new DhanDepthPacketDecoder();
    private final AtomicLong generation = new AtomicLong();
    private final Object lock = new Object();

    private volatile WebSocket socket;
    private volatile DepthState state;

    public MarketDepthService(
            DhanDepthConfig config,
            ZerodhaInstrumentRepository instrumentRepository,
            ObjectMapper objectMapper
    ) {
        this.config = config;
        this.instrumentRepository = instrumentRepository;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        this.state = DepthState.idle(config.configured());
    }

    public MarketDepthResponse current() {
        return response(state);
    }

    public MarketDepthResponse subscribe(String requestedSymbol) {
        if (!config.configured()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Dhan depth is not configured. Add DHAN_CLIENT_ID and DHAN_ACCESS_TOKEN to the backend environment.");
        }
        validateDhanEntitlement();
        String symbol = normalizeSymbol(requestedSymbol);
        ZerodhaInstrument instrument = instrumentRepository.find("NSE", symbol)
                .filter(item -> "EQ".equalsIgnoreCase(item.instrumentType()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "NSE equity not found. Sync Zerodha NSE instruments in Settings and try again."));
        String securityId = Optional.ofNullable(instrument.exchangeToken()).orElse("").trim();
        if (!securityId.matches("\\d+")) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "No valid NSE security ID is available for " + symbol + ".");
        }

        long connectionGeneration = generation.incrementAndGet();
        closeSocket();
        state = DepthState.connecting(symbol, instrument.name(), securityId);
        URI uri = URI.create(config.websocketUrl()
                + "?token=" + encode(config.accessToken())
                + "&clientId=" + encode(config.clientId())
                + "&authType=2");
        httpClient.newWebSocketBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .buildAsync(uri, new DepthWebSocketListener(connectionGeneration, symbol, instrument.name(), securityId))
                .exceptionally(error -> {
                    failIfCurrent(connectionGeneration, "Unable to connect to Dhan depth: " + rootMessage(error));
                    return null;
                });
        return response(state);
    }

    private void validateDhanEntitlement() {
        HttpRequest request = HttpRequest.newBuilder(URI.create("https://api.dhan.co/v2/profile"))
                .timeout(Duration.ofSeconds(15))
                .header("access-token", config.accessToken())
                .GET()
                .build();
        try {
            HttpResponse<String> profileResponse = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (profileResponse.statusCode() == 401 || profileResponse.statusCode() == 403) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Dhan access token is invalid or expired. Generate a new token in Dhan Web and restart the backend.");
            }
            if (profileResponse.statusCode() < 200 || profileResponse.statusCode() >= 300) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Unable to verify the Dhan account. Dhan profile returned HTTP " + profileResponse.statusCode() + ".");
            }

            JsonNode profile = objectMapper.readTree(profileResponse.body());
            String profileClientId = profile.path("dhanClientId").asText("").trim();
            if (!profileClientId.equals(config.clientId())) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "DHAN_CLIENT_ID does not match the configured Dhan access token.");
            }
            String dataPlan = profile.path("dataPlan").asText("").trim();
            if (!"active".equalsIgnoreCase(dataPlan)) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Dhan Data API plan is inactive. Activate the Data API subscription in Dhan Web before opening 200-level depth.");
            }
            String activeSegment = profile.path("activeSegment").asText("").trim();
            if (!activeSegment.toLowerCase().contains("equity")) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "The Equity segment is not active on this Dhan account.");
            }
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Dhan account verification was interrupted.", exception);
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Unable to verify Dhan account status: " + rootMessage(exception), exception);
        }
    }

    public MarketDepthResponse disconnect() {
        generation.incrementAndGet();
        closeSocket();
        state = DepthState.idle(config.configured());
        return response(state);
    }

    @PreDestroy
    void shutdown() {
        disconnect();
    }

    private void applyPacket(long connectionGeneration, DhanDepthPacketDecoder.DecodedPacket packet) {
        synchronized (lock) {
            if (generation.get() != connectionGeneration || !state.securityId().equals(Long.toString(packet.securityId()))) {
                return;
            }
            List<MarketDepthLevel> levels = toLevels(packet.levels());
            OffsetDateTime now = OffsetDateTime.now(INDIA_ZONE);
            if (packet.responseCode() == DhanDepthPacketDecoder.BID_CODE) {
                state = state.withBook(levels, state.asks(), now);
            } else if (packet.responseCode() == DhanDepthPacketDecoder.ASK_CODE) {
                state = state.withBook(state.bids(), levels, now);
            }
        }
    }

    private List<MarketDepthLevel> toLevels(List<DhanDepthPacketDecoder.DecodedLevel> decoded) {
        List<MarketDepthLevel> levels = new java.util.ArrayList<>(decoded.size());
        for (int i = 0; i < decoded.size(); i++) {
            DhanDepthPacketDecoder.DecodedLevel level = decoded.get(i);
            levels.add(new MarketDepthLevel(
                    i + 1,
                    level.price().setScale(2, RoundingMode.HALF_UP),
                    level.quantity(),
                    level.orders(),
                    level.price().multiply(BigDecimal.valueOf(level.quantity())).setScale(2, RoundingMode.HALF_UP)
            ));
        }
        return List.copyOf(levels);
    }

    private MarketDepthResponse response(DepthState snapshot) {
        MarketDepthSummary buySummary = summarize(snapshot.bids());
        MarketDepthSummary sellSummary = summarize(snapshot.asks());
        boolean stale = snapshot.lastUpdated() != null
                && Duration.between(snapshot.lastUpdated(), OffsetDateTime.now(INDIA_ZONE)).compareTo(STALE_AFTER) > 0;
        String status = stale && "LIVE".equals(snapshot.status()) ? "STALE" : snapshot.status();
        String message = stale ? "No depth update received in the last 15 seconds." : snapshot.message();
        BigDecimal quantityTotal = BigDecimal.valueOf(buySummary.totalQuantity())
                .add(BigDecimal.valueOf(sellSummary.totalQuantity()));
        BigDecimal imbalance = quantityTotal.signum() == 0 ? BigDecimal.ZERO
                : BigDecimal.valueOf(buySummary.totalQuantity() - sellSummary.totalQuantity())
                        .multiply(BigDecimal.valueOf(100))
                        .divide(quantityTotal, 2, RoundingMode.HALF_UP);
        return new MarketDepthResponse(
                "DhanHQ", status, message, snapshot.configured(), "NSE", snapshot.symbol(), snapshot.companyName(),
                snapshot.securityId(), snapshot.connectedAt(), snapshot.lastUpdated(), stale, imbalance,
                buySummary, sellSummary, snapshot.bids(), snapshot.asks()
        );
    }

    private MarketDepthSummary summarize(List<MarketDepthLevel> levels) {
        long quantity = 0;
        long orders = 0;
        BigDecimal value = BigDecimal.ZERO;
        for (MarketDepthLevel level : levels) {
            quantity += level.quantity();
            orders += level.orderCount();
            value = value.add(level.value());
        }
        return new MarketDepthSummary(levels.size(), quantity, orders, value.setScale(2, RoundingMode.HALF_UP));
    }

    private void failIfCurrent(long connectionGeneration, String message) {
        if (generation.get() == connectionGeneration) {
            state = state.failed(message);
        }
    }

    private void closeSocket() {
        WebSocket currentSocket = socket;
        socket = null;
        if (currentSocket != null) {
            try {
                currentSocket.sendText("{\"RequestCode\":12}", true);
                currentSocket.sendClose(WebSocket.NORMAL_CLOSURE, "Switching depth instrument");
            } catch (Exception ignored) {
            }
        }
    }

    private String normalizeSymbol(String symbol) {
        String normalized = symbol == null ? "" : symbol.trim().toUpperCase();
        if (normalized.isBlank() || !normalized.matches("[A-Z0-9&-]{1,30}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a valid NSE stock symbol.");
        }
        return normalized;
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private String rootMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null) {
            current = current.getCause();
        }
        return current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage();
    }

    private final class DepthWebSocketListener implements WebSocket.Listener {
        private final long connectionGeneration;
        private final String symbol;
        private final String companyName;
        private final String securityId;
        private final ByteArrayOutputStream binaryMessage = new ByteArrayOutputStream(7000);

        private DepthWebSocketListener(long connectionGeneration, String symbol, String companyName, String securityId) {
            this.connectionGeneration = connectionGeneration;
            this.symbol = symbol;
            this.companyName = companyName;
            this.securityId = securityId;
        }

        @Override
        public void onOpen(WebSocket webSocket) {
            if (generation.get() != connectionGeneration) {
                webSocket.abort();
                return;
            }
            socket = webSocket;
            state = DepthState.connected(symbol, companyName, securityId);
            webSocket.sendText("{\"RequestCode\":23,\"ExchangeSegment\":\"NSE_EQ\",\"SecurityId\":\""
                    + securityId + "\"}", true);
            webSocket.request(1);
        }

        @Override
        public CompletionStage<?> onBinary(WebSocket webSocket, ByteBuffer data, boolean last) {
            byte[] chunk = new byte[data.remaining()];
            data.get(chunk);
            synchronized (binaryMessage) {
                binaryMessage.writeBytes(chunk);
                if (last) {
                    byte[] message = binaryMessage.toByteArray();
                    binaryMessage.reset();
                    for (DhanDepthPacketDecoder.DecodedPacket packet : decoder.decode(message)) {
                        applyPacket(connectionGeneration, packet);
                    }
                }
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onPing(WebSocket webSocket, ByteBuffer message) {
            webSocket.request(1);
            return webSocket.sendPong(message);
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            failIfCurrent(connectionGeneration, "Dhan depth disconnected (" + statusCode + "). " + reason);
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            failIfCurrent(connectionGeneration, "Dhan depth error: " + rootMessage(error));
        }
    }

    private record DepthState(
            boolean configured,
            String status,
            String message,
            String symbol,
            String companyName,
            String securityId,
            OffsetDateTime connectedAt,
            OffsetDateTime lastUpdated,
            List<MarketDepthLevel> bids,
            List<MarketDepthLevel> asks
    ) {
        static DepthState idle(boolean configured) {
            return new DepthState(configured, configured ? "IDLE" : "NOT_CONFIGURED",
                    configured ? "Select an NSE stock to start live 200-level depth."
                            : "Add Dhan credentials to the backend environment.",
                    "", "", "", null, null, List.of(), List.of());
        }

        static DepthState connecting(String symbol, String companyName, String securityId) {
            return new DepthState(true, "CONNECTING", "Connecting to DhanHQ 200-level depth...",
                    symbol, companyName, securityId, null, null, List.of(), List.of());
        }

        static DepthState connected(String symbol, String companyName, String securityId) {
            return new DepthState(true, "CONNECTED", "Connected. Waiting for buy and sell depth packets...",
                    symbol, companyName, securityId, OffsetDateTime.now(INDIA_ZONE), null, List.of(), List.of());
        }

        DepthState withBook(List<MarketDepthLevel> bids, List<MarketDepthLevel> asks, OffsetDateTime updatedAt) {
            String nextStatus = bids.isEmpty() || asks.isEmpty() ? "CONNECTED" : "LIVE";
            String nextMessage = "LIVE".equals(nextStatus)
                    ? "Live DhanHQ market-by-price depth."
                    : "Connected. Waiting for both sides of the book...";
            return new DepthState(configured, nextStatus, nextMessage, symbol, companyName, securityId,
                    connectedAt, updatedAt, bids, asks);
        }

        DepthState failed(String errorMessage) {
            return new DepthState(configured, "ERROR", errorMessage, symbol, companyName, securityId,
                    connectedAt, lastUpdated, bids, asks);
        }
    }
}
