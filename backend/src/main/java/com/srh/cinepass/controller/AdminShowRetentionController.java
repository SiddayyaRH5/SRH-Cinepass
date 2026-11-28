package com.srh.cinepass.controller;

import com.srh.cinepass.entity.Show;
import com.srh.cinepass.service.ExpiredShowCleanupService;
import com.srh.cinepass.service.ShowService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Administrator-only inspection endpoints for the show retention job.
 *
 * <p>Archived shows are never presented as deleted: they still exist with
 * their original id and historical relationships.</p>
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
        return ResponseEntity.ok(Map.of(
                "enabled", retentionService.isEnabled(),
                "retentionDays", retentionService.getRetentionDays(),
                "batchSize", retentionService.getBatchSize(),
                "lastRunAt", retentionService.getLastRunAt().orElse(null)));
    }
}
