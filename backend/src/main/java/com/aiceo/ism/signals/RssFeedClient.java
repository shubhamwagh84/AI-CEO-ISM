package com.aiceo.ism.signals;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

import javax.xml.parsers.DocumentBuilderFactory;

import org.springframework.stereotype.Component;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

@Component
public class RssFeedClient {
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(6))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    public List<RssSourceItem> fetch(String feedUrl, int limit) {
        if (feedUrl == null || feedUrl.isBlank()) {
            return List.of();
        }
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(feedUrl))
                    .timeout(Duration.ofSeconds(10))
                    .header("User-Agent", "AI-CEO-ISM/1.0")
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                return List.of();
            }
            return parse(response.body(), Math.max(1, limit));
        } catch (Exception exception) {
            return List.of();
        }
    }

    private List<RssSourceItem> parse(String xml, int limit) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setExpandEntityReferences(false);

        Element root = factory.newDocumentBuilder()
                .parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)))
                .getDocumentElement();
        NodeList items = root.getElementsByTagName("item");
        List<RssSourceItem> parsed = new ArrayList<>();
        for (int index = 0; index < items.getLength() && parsed.size() < limit; index++) {
            Element item = (Element) items.item(index);
            parsed.add(new RssSourceItem(
                    text(item, "title", "Untitled source item"),
                    sourceName(text(item, "source", "Public RSS")),
                    text(item, "link", ""),
                    publishedAt(text(item, "pubDate", "")),
                    cleanup(text(item, "description", ""))
            ));
        }
        return parsed;
    }

    private String text(Element element, String tagName, String fallback) {
        NodeList nodes = element.getElementsByTagName(tagName);
        if (nodes.getLength() == 0 || nodes.item(0).getTextContent() == null) {
            return fallback;
        }
        String value = nodes.item(0).getTextContent().trim();
        return value.isBlank() ? fallback : value;
    }

    private String sourceName(String value) {
        String cleaned = cleanup(value);
        return cleaned.isBlank() ? "Public RSS" : cleaned;
    }

    private String cleanup(String value) {
        return value == null
                ? ""
                : value.replaceAll("<[^>]*>", " ")
                        .replace("&nbsp;", " ")
                        .replaceAll("\\s+", " ")
                        .trim();
    }

    private OffsetDateTime publishedAt(String value) {
        if (value == null || value.isBlank()) {
            return OffsetDateTime.now();
        }
        try {
            return ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toOffsetDateTime();
        } catch (DateTimeParseException exception) {
            return OffsetDateTime.now(ZoneId.of("Asia/Kolkata"));
        }
    }
}
