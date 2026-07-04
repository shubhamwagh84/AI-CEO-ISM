package com.aiceo.ism;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ApiFlowTest {
    @LocalServerPort
    int port;

    @Autowired
    TestRestTemplate restTemplate;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    @Order(1)
    void scanResultsRequireToken() {
        ResponseEntity<Map> response = restTemplate.getForEntity(url("/api/scan/results"), Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @Order(2)
    void loginWorksForSeededAdmin() {
        ResponseEntity<Map> response = login();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsKey("token");
        Map<?, ?> user = (Map<?, ?>) response.getBody().get("user");
        assertThat(user.get("email")).isEqualTo("admin@aiceo.local");

        String token = (String) response.getBody().get("token");
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        ResponseEntity<Map> profileResponse = restTemplate.exchange(
                url("/api/auth/me"),
                HttpMethod.GET,
                new HttpEntity<>(null, headers),
                Map.class
        );

        assertThat(profileResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(profileResponse.getBody()).containsEntry("email", "admin@aiceo.local");

        ResponseEntity<Map> providerStatusResponse = restTemplate.exchange(
                url("/api/providers/market-data/status"),
                HttpMethod.GET,
                new HttpEntity<>(null, headers),
                Map.class
        );

        assertThat(providerStatusResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(providerStatusResponse.getBody()).containsEntry("activeProvider", "test-data");
        assertThat(providerStatusResponse.getBody()).containsEntry("zerodhaConfigured", false);
        assertThat(providerStatusResponse.getBody()).containsEntry("zerodhaLoginReady", false);
        assertThat(providerStatusResponse.getBody()).containsEntry("zerodhaSessionActive", false);
        assertThat(providerStatusResponse.getBody()).containsKey("zerodhaRedirectUrl");

        ResponseEntity<Map> zerodhaLoginResponse = restTemplate.exchange(
                url("/api/auth/zerodha/login"),
                HttpMethod.GET,
                new HttpEntity<>(null, headers),
                Map.class
        );

        assertThat(zerodhaLoginResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(zerodhaLoginResponse.getBody()).containsEntry("configured", false);
        assertThat(zerodhaLoginResponse.getBody()).containsEntry("loginUrl", "");

        ResponseEntity<Map> zerodhaCallbackResponse = restTemplate.getForEntity(
                url("/api/auth/zerodha/callback?status=success&request_token=test-token"),
                Map.class
        );

        assertThat(zerodhaCallbackResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(zerodhaCallbackResponse.getBody()).containsEntry("status", "not_configured");
        assertThat(zerodhaCallbackResponse.getBody()).containsEntry("tokenExchangeImplemented", false);

        ResponseEntity<Map> quoteResponse = restTemplate.exchange(
                url("/api/providers/market-data/zerodha/quote?symbol=RELIANCE"),
                HttpMethod.GET,
                new HttpEntity<>(null, headers),
                Map.class
        );

        assertThat(quoteResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(quoteResponse.getBody()).containsEntry("instrumentKey", "NSE:RELIANCE");
        assertThat(quoteResponse.getBody()).containsEntry("status", "unavailable");

        ResponseEntity<Map> instrumentStatusResponse = restTemplate.exchange(
                url("/api/providers/market-data/zerodha/instruments/status?exchange=NSE"),
                HttpMethod.GET,
                new HttpEntity<>(null, headers),
                Map.class
        );

        assertThat(instrumentStatusResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(instrumentStatusResponse.getBody()).containsEntry("exchange", "NSE");
        assertThat(instrumentStatusResponse.getBody()).containsEntry("status", "empty");

        ResponseEntity<Map> zerodhaCandlesResponse = restTemplate.exchange(
                url("/api/providers/market-data/zerodha/candles?symbol=RELIANCE&interval=5m"),
                HttpMethod.GET,
                new HttpEntity<>(null, headers),
                Map.class
        );

        assertThat(zerodhaCandlesResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(zerodhaCandlesResponse.getBody()).containsEntry("symbol", "RELIANCE");
        assertThat(zerodhaCandlesResponse.getBody()).containsEntry("sourceStatus", "unavailable");
    }

    @Test
    @Order(3)
    void latestScanStartsEmpty() {
        ResponseEntity<Map> response = restTemplate.exchange(
                url("/api/scan/results"),
                HttpMethod.GET,
                authorizedEntity(null),
                Map.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("status", "empty");
        assertThat((List<?>) response.getBody().get("opportunities")).isEmpty();
    }

    @Test
    @Order(4)
    void commandParsingRespectsTopLimit() {
        ResponseEntity<Map> response = restTemplate.exchange(
                url("/api/scan/intraday"),
                HttpMethod.POST,
                authorizedEntity(Map.of("command", "CEO, give me top 12 intraday opportunities")),
                Map.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(((List<?>) response.getBody().get("opportunities"))).hasSize(12);
        Map<?, ?> metadata = (Map<?, ?>) response.getBody().get("metadata");
        assertThat(metadata.get("resultLimit")).isEqualTo(12);
    }

    @Test
    @Order(5)
    void candidateDiscoveryMergesMultipleSources() {
        ResponseEntity<Map> response = restTemplate.exchange(
                url("/api/scan/intraday"),
                HttpMethod.POST,
                authorizedEntity(Map.of("command", "CEO, give me top 500 intraday opportunities")),
                Map.class
        );

        List<Map<String, Object>> opportunities = (List<Map<String, Object>>) response.getBody().get("opportunities");
        boolean hasCandidateSources = opportunities.stream()
                .allMatch(item -> item.get("candidateSources") instanceof List<?> sources && !sources.isEmpty());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(opportunities).hasSize(80);
        assertThat(hasCandidateSources).isTrue();
    }

    @Test
    @Order(6)
    void scanHistoryShowsLatestRunsFirst() {
        restTemplate.exchange(
                url("/api/scan/intraday"),
                HttpMethod.POST,
                authorizedEntity(Map.of("command", "CEO, give me top 7 intraday opportunities")),
                Map.class
        );

        ResponseEntity<List> response = restTemplate.exchange(
                url("/api/scan/history"),
                HttpMethod.GET,
                authorizedEntity(null),
                List.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotEmpty();
        Map<?, ?> latest = (Map<?, ?>) response.getBody().get(0);
        assertThat(latest.get("command")).isEqualTo("CEO, give me top 7 intraday opportunities");
        assertThat(latest.get("resultLimit")).isEqualTo(7);
        assertThat(latest.get("resultCount")).isEqualTo(7);
        assertThat(latest.get("lastUpdated")).isNotNull();
        String scanId = (String) latest.get("scanId");

        ResponseEntity<Map> detailResponse = restTemplate.exchange(
                url("/api/scan/history/" + scanId),
                HttpMethod.GET,
                authorizedEntity(null),
                Map.class
        );

        assertThat(detailResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(((List<?>) detailResponse.getBody().get("opportunities"))).hasSize(7);
        Map<?, ?> detailMetadata = (Map<?, ?>) detailResponse.getBody().get("metadata");
        assertThat(detailMetadata.get("resultLimit")).isEqualTo(7);

        Integer opportunityRows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM scan_opportunities WHERE scan_id = ?",
                Integer.class,
                scanId
        );
        Integer agentRows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM opportunity_agents WHERE scan_id = ?",
                Integer.class,
                scanId
        );
        String candidateSourcesJson = jdbcTemplate.queryForObject(
                "SELECT candidate_sources_json FROM scan_opportunities WHERE scan_id = ? ORDER BY rank LIMIT 1",
                String.class,
                scanId
        );

        assertThat(opportunityRows).isEqualTo(7);
        assertThat(agentRows).isEqualTo(63);
        assertThat(candidateSourcesJson).contains("[");

        List<Map<String, Object>> detailOpportunities = (List<Map<String, Object>>) detailResponse.getBody().get("opportunities");
        String firstSymbol = (String) detailOpportunities.get(0).get("symbol");
        ResponseEntity<Map> historyResponse = restTemplate.exchange(
                url("/api/stocks/" + firstSymbol + "/history"),
                HttpMethod.GET,
                authorizedEntity(null),
                Map.class
        );

        assertThat(historyResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(historyResponse.getBody().get("symbol")).isEqualTo(firstSymbol);
        assertThat((Integer) historyResponse.getBody().get("appearances")).isGreaterThanOrEqualTo(1);
        assertThat((List<?>) historyResponse.getBody().get("recentAppearances")).isNotEmpty();

        ResponseEntity<Map> newsResponse = restTemplate.exchange(
                url("/api/news/" + firstSymbol),
                HttpMethod.GET,
                authorizedEntity(null),
                Map.class
        );
        assertThat(newsResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(newsResponse.getBody()).containsEntry("symbol", firstSymbol);
        assertThat(newsResponse.getBody()).containsKey("sourceStatus");
        assertThat(newsResponse.getBody()).containsKey("items");

        ResponseEntity<Map> researchResponse = restTemplate.exchange(
                url("/api/research/" + firstSymbol),
                HttpMethod.GET,
                authorizedEntity(null),
                Map.class
        );
        assertThat(researchResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(researchResponse.getBody()).containsEntry("symbol", firstSymbol);
        assertThat((List<?>) researchResponse.getBody().get("items")).isNotEmpty();

        ResponseEntity<Map> verificationResponse = restTemplate.exchange(
                url("/api/scan/verification/latest"),
                HttpMethod.GET,
                authorizedEntity(null),
                Map.class
        );
        assertThat(verificationResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(verificationResponse.getBody()).containsEntry("scanId", scanId);
        assertThat(verificationResponse.getBody()).containsKey("checks");

        ResponseEntity<Map> modesResponse = restTemplate.exchange(
                url("/api/scan/modes"),
                HttpMethod.GET,
                authorizedEntity(null),
                Map.class
        );
        assertThat(modesResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat((List<?>) modesResponse.getBody().get("modes")).hasSize(3);

        ResponseEntity<Map> candlesResponse = restTemplate.exchange(
                url("/api/stocks/" + firstSymbol + "/candles?interval=5m"),
                HttpMethod.GET,
                authorizedEntity(null),
                Map.class
        );
        assertThat(candlesResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(candlesResponse.getBody()).containsEntry("symbol", firstSymbol);
        assertThat(candlesResponse.getBody()).containsEntry("interval", "5m");
        assertThat(candlesResponse.getBody()).containsKey("sourceStatus");
        assertThat(candlesResponse.getBody()).containsKey("candles");

        ResponseEntity<List> summaryResponse = restTemplate.exchange(
                url("/api/stocks/history/summary"),
                HttpMethod.GET,
                authorizedEntity(null),
                List.class
        );
        assertThat(summaryResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(summaryResponse.getBody()).isNotEmpty();
        Map<?, ?> firstSummary = (Map<?, ?>) summaryResponse.getBody().get(0);
        assertThat(firstSummary.containsKey("symbol")).isTrue();
        assertThat(firstSummary.containsKey("appearances")).isTrue();
        assertThat(firstSummary.containsKey("latestAction")).isTrue();
        assertThat(firstSummary.containsKey("averageConfidence")).isTrue();
        assertThat(firstSummary.containsKey("actionSplit")).isTrue();

        ResponseEntity<List> agentSummaryResponse = restTemplate.exchange(
                url("/api/agents/summary"),
                HttpMethod.GET,
                authorizedEntity(null),
                List.class
        );
        assertThat(agentSummaryResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(agentSummaryResponse.getBody()).hasSize(11);
        Map<?, ?> firstAgent = (Map<?, ?>) agentSummaryResponse.getBody().get(0);
        assertThat(firstAgent.get("agentName")).isEqualTo("CEO Agent");
        assertThat(firstAgent.containsKey("status")).isTrue();
        assertThat(firstAgent.containsKey("sourceStatus")).isTrue();
        assertThat(firstAgent.containsKey("latestSummary")).isTrue();
    }

    @Test
    @Order(7)
    void adminCanManageUsersAndViewerCannot() {
        ResponseEntity<Map> createdResponse = restTemplate.exchange(
                url("/api/admin/users"),
                HttpMethod.POST,
                authorizedEntity(Map.of(
                        "name", "Test Operator",
                        "email", "test.operator@aiceo.local",
                        "mobile", "7777777777",
                        "role", "VIEWER",
                        "passkey", "111111"
                )),
                Map.class
        );

        assertThat(createdResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        String userId = (String) createdResponse.getBody().get("id");
        assertThat(createdResponse.getBody()).containsEntry("email", "test.operator@aiceo.local");

        ResponseEntity<Map> resetResponse = restTemplate.exchange(
                url("/api/admin/users/" + userId + "/passkey"),
                HttpMethod.POST,
                authorizedEntity(Map.of("passkey", "222222")),
                Map.class
        );
        assertThat(resetResponse.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<Map> managedUserLogin = restTemplate.postForEntity(
                url("/api/auth/login"),
                Map.of("identity", "test.operator@aiceo.local", "passkey", "222222"),
                Map.class
        );
        assertThat(managedUserLogin.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<Map> inactiveResponse = restTemplate.exchange(
                url("/api/admin/users/" + userId + "/status"),
                HttpMethod.POST,
                authorizedEntity(Map.of("status", "INACTIVE")),
                Map.class
        );
        assertThat(inactiveResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(inactiveResponse.getBody()).containsEntry("status", "INACTIVE");

        String viewerToken = (String) viewerLogin().getBody().get("token");
        HttpHeaders viewerHeaders = new HttpHeaders();
        viewerHeaders.setBearerAuth(viewerToken);
        ResponseEntity<Map> viewerAdminResponse = restTemplate.exchange(
                url("/api/admin/users"),
                HttpMethod.GET,
                new HttpEntity<>(null, viewerHeaders),
                Map.class
        );
        assertThat(viewerAdminResponse.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    private ResponseEntity<Map> login() {
        return restTemplate.postForEntity(
                url("/api/auth/login"),
                Map.of("identity", "admin", "passkey", "123456"),
                Map.class
        );
    }

    private ResponseEntity<Map> viewerLogin() {
        return restTemplate.postForEntity(
                url("/api/auth/login"),
                Map.of("identity", "viewer", "passkey", "654321"),
                Map.class
        );
    }

    private HttpEntity<?> authorizedEntity(Object body) {
        String token = (String) login().getBody().get("token");
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return new HttpEntity<>(body, headers);
    }

    private String url(String path) {
        return "http://127.0.0.1:" + port + path;
    }
}
