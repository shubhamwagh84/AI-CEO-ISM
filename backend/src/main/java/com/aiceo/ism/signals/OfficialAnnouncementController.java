package com.aiceo.ism.signals;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.aiceo.ism.auth.AuthService;

@RestController
@RequestMapping("/api/research/announcements")
public class OfficialAnnouncementController {
    private final OfficialAnnouncementService announcementService;
    private final OfficialAnnouncementIngestionService ingestionService;
    private final AuthService authService;

    public OfficialAnnouncementController(
            OfficialAnnouncementService announcementService,
            OfficialAnnouncementIngestionService ingestionService,
            AuthService authService
    ) {
        this.announcementService = announcementService;
        this.ingestionService = ingestionService;
        this.authService = authService;
    }

    @GetMapping("/{symbol}")
    List<OfficialAnnouncement> recent(@PathVariable("symbol") String symbol) {
        return announcementService.recent(symbol, 20);
    }

    @PostMapping
    OfficialAnnouncement ingestManual(
            @RequestHeader("Authorization") String authorization,
            @Valid @RequestBody ManualAnnouncementBody request
    ) {
        authService.requireAdmin(authorization);
        return announcementService.ingestManual(new OfficialAnnouncementService.ManualAnnouncementRequest(
                request.symbol(),
                request.title(),
                request.sourceName(),
                request.sourceUrl(),
                request.publishedAt(),
                request.category(),
                request.summary(),
                request.sourceStatus()
        ));
    }

    @PostMapping("/{symbol}/ingest-configured-feed")
    List<OfficialAnnouncement> ingestConfiguredFeed(
            @RequestHeader("Authorization") String authorization,
            @PathVariable("symbol") String symbol
    ) {
        authService.requireAdmin(authorization);
        return announcementService.ingestConfiguredFeed(symbol);
    }

    @PostMapping("/ingestion/run")
    SignalIngestionRun runIngestion(@RequestHeader("Authorization") String authorization) {
        authService.requireAdmin(authorization);
        return ingestionService.run("manual");
    }

    @GetMapping("/ingestion/status")
    OfficialAnnouncementIngestionService.IngestionStatus ingestionStatus(
            @RequestHeader("Authorization") String authorization
    ) {
        authService.requireAdmin(authorization);
        return ingestionService.status();
    }

    @DeleteMapping("/{announcementId}")
    void delete(
            @RequestHeader("Authorization") String authorization,
            @PathVariable("announcementId") String announcementId
    ) {
        authService.requireAdmin(authorization);
        announcementService.delete(announcementId);
    }

    public record ManualAnnouncementBody(
            @NotBlank String symbol,
            @NotBlank String title,
            String sourceName,
            String sourceUrl,
            java.time.OffsetDateTime publishedAt,
            String category,
            String summary,
            String sourceStatus
    ) {
    }
}
