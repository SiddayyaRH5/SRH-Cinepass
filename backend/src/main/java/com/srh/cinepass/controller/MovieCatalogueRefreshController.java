package com.srh.cinepass.controller;

import com.srh.cinepass.service.MovieCatalogueSyncService;
import com.srh.cinepass.service.MovieCatalogueSyncService.SyncReport;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Administrator-only forced TMDB catalogue and trailer refresh. */
@RestController
@RequestMapping("/api/admin/movies")
public class MovieCatalogueRefreshController {
    private final MovieCatalogueSyncService catalogueSyncService;

    public MovieCatalogueRefreshController(MovieCatalogueSyncService catalogueSyncService) {
        this.catalogueSyncService = catalogueSyncService;
    }

    @PostMapping("/refresh")
    @CacheEvict(value = {"movies", "movie-details", "showtimes"}, allEntries = true)
    public ResponseEntity<SyncReport> refreshCatalogue() {
        return ResponseEntity.ok(catalogueSyncService.synchronizeFresh());
    }
}
