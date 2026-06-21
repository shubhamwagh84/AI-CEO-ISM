package com.aiceo.ism.market;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.HexFormat;
import java.util.Map;

import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

@Component
public class ZerodhaTokenExchangeClient {
    private final ZerodhaAuthConfig config;
    private final ObjectMapper objectMapper;
    private final RestTemplate restTemplate = new RestTemplate();

    public ZerodhaTokenExchangeClient(ZerodhaAuthConfig config, ObjectMapper objectMapper) {
        this.config = config;
        this.objectMapper = objectMapper;
    }

    public ZerodhaTokenExchangeResult exchange(String requestToken) {
        String checksum = checksum(requestToken);
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("api_key", config.apiKey());
        form.add("request_token", requestToken);
        form.add("checksum", checksum);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        headers.set("X-Kite-Version", "3");

        try {
            ResponseEntity<Map> response = restTemplate.postForEntity(
                    config.apiBaseUrl() + "/session/token",
                    new HttpEntity<>(form, headers),
                    Map.class
            );
            String rawResponse = sanitizedJson(response.getBody());
            if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
                return new ZerodhaTokenExchangeResult(false, null, rawResponse, "Kite token API did not return success.");
            }

            Object dataObject = response.getBody().get("data");
            if (!(dataObject instanceof Map<?, ?> data)) {
                return new ZerodhaTokenExchangeResult(false, null, rawResponse, "Kite token API response did not include data.");
            }

            String accessToken = text(data.get("access_token"));
            if (accessToken.isBlank()) {
                return new ZerodhaTokenExchangeResult(false, null, rawResponse, "Kite token API response did not include access token.");
            }

            ZerodhaSessionData sessionData = new ZerodhaSessionData(
                    accessToken,
                    text(data.get("public_token")),
                    text(data.get("user_id")),
                    text(data.get("user_name")),
                    text(data.get("broker"))
            );
            return new ZerodhaTokenExchangeResult(true, sessionData, rawResponse, "");
        } catch (RestClientException exception) {
            return new ZerodhaTokenExchangeResult(false, null, "", exception.getMessage());
        }
    }

    String checksum(String requestToken) {
        try {
            String value = config.apiKey() + requestToken + config.apiSecret();
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to generate Zerodha checksum", exception);
        }
    }

    private String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            return "{}";
        }
    }

    private String sanitizedJson(Map<?, ?> responseBody) {
        if (responseBody == null) {
            return "{}";
        }
        Map<Object, Object> sanitized = new LinkedHashMap<>(responseBody);
        Object dataObject = sanitized.get("data");
        if (dataObject instanceof Map<?, ?> data) {
            Map<Object, Object> sanitizedData = new LinkedHashMap<>(data);
            sanitizedData.remove("access_token");
            sanitizedData.remove("enctoken");
            sanitizedData.remove("refresh_token");
            sanitized.put("data", sanitizedData);
        }
        return toJson(sanitized);
    }
}
