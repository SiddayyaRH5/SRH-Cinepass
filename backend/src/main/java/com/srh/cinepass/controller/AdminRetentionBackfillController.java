package com.srh.cinepass.controller;

import com.srh.cinepass.dto.AutomationRunView;
import com.srh.cinepass.entity.AutomationRun;
import com.srh.cinepass.service.RetentionBackfillService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Administrator-only staged snapshot backfill controls.
 *
 * <p>The backfill only writes immutable history. It never deletes a live
 * show or movie row and never detaches a booking, so it can be reviewed while
 * the permanent retention activation flags stay off.</p>
 *
 * <p>The execution endpoint requires an explicit operator confirmation. The
 * permanent deletion job remains the only component that removes catalogue
 * rows, and it stays disabled until the staged activation flags are approved.</p>
 */
@RestController
@RequestMapping("/api/admin/retention/backfill")
public class AdminRetentionBackfillController {

    private final RetentionBackfillService backfillService;

    public AdminRetentionBackfillController(RetentionBackfillService backfillService) {
        this.backfillService = backfillService;
    }

    @GetMapping("/status")
    public ResponseEntity<RetentionBackfillService.BackfillStatus> status() {
        return ResponseEntity.ok(backfillService.status());
    }

    /**
     * Read-only dry run. No snapshot is written and no row is deleted.
     */
    @GetMapping("/preview")
    public ResponseEntity<?> preview(
            @RequestParam(name = "limit", defaultValue = "100") int limit) {
        return ResponseEntity.ok(backfillService.preview(limit));
    }

    /**
     * Explicitly confirmed snapshot backfill. Requires
     * {@code {"confirm": true} body} and an administrator session.
     */
    @PostMapping("/execute")
    public ResponseEntity<?> execute(@RequestBody(required = false) BackfillExecuteRequest request) {

        boolean confirmed = request != null && Boolean.TRUE.equals(request.confirm());

        if (!confirmed) {
            return ResponseEntity.badRequest()
                    .body(java.util.Map.of("message", "confirm must be true to run the snapshot backfill"));
        }

        return ResponseEntity.ok(backfillService.runBackfill());
    }

    @GetMapping("/runs")
    public ResponseEntity<List<AutomationRunView>> runs() {
        List<AutomationRun> runs = backfillService.recentBackfillRuns();
        return ResponseEntity.ok(runs.stream().map(AutomationRunView::from).toList());
    }

    /**
     * The execution endpoint requires an explicit operator confirmation.
     */
    public record BackfillExecuteRequest(Boolean confirm) {
    }
}
