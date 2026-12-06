package com.srh.cinepass.controller;

import com.srh.cinepass.service.ExpiredShowCleanupService;
import com.srh.cinepass.service.ShowService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Administrator-only inspection endpoints for the show retention job.
 *
 * <p>Archived shows are never presented as deleted: they still exist with
 * their original id and historical relationships. The preview endpoint is
 * read-only and is safe to call while the destructive job is disabled.</p>
 */
@RestController
@RequestMapping("/api/admin/shows")
public class AdminShowRetentionController {

    private final ShowService showService;
    private final ExpiredShowCleanupService retentionService;

    public AdminShowRetentionController(
            ShowService showService,
            ExpiredShowCleanupService retentionService) {

        this.showService = showService;
        this.retentionService = retentionService;
    }

    @GetMapping("/archived")
    public ResponseEntity<?> archivedShows() {
        return ResponseEntity.ok(showService.getArchivedShows());
    }

    @GetMapping("/retention")
    public ResponseEntity<?> retentionStatus() {
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("enabled", retentionService.isEnabled());
        status.put("retentionDays", retentionService.getRetentionDays());
        status.put("batchSize", retentionService.getBatchSize());
        status.put("lastRunAt", retentionService.getLastRunAt().orElse(null));
        return ResponseEntity.ok(status);
    }

    /**
     * Read-only dry run. Returns the bounded candidate sample and why each
     * candidate is or is not eligible. No snapshot is written and no row is
     * deleted.
     */
    @GetMapping("/retention/preview")
    public ResponseEntity<?> retentionPreview(
            @RequestParam(name = "limit", defaultValue = "100") int limit) {
        return ResponseEntity.ok(retentionService.preview(limit));
    }
}
