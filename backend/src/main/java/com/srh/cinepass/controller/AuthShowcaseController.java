package com.srh.cinepass.controller;

import com.srh.cinepass.dto.AuthShowcaseView;
import com.srh.cinepass.service.AuthShowcaseService;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

/**
 * Public, read-only movie showcase for the login and signup pages.
 *
 * <p>The payload is served from an in-memory snapshot that is refreshed by a
 * scheduler, so this endpoint never calls TMDB. A short public cache directive
 * lets a CDN absorb page-load bursts without hiding a scheduler refresh for
 * longer than five minutes.</p>
 */
@RestController
@RequestMapping("/api/showcase")
public class AuthShowcaseController {

    private final AuthShowcaseService showcaseService;

    public AuthShowcaseController(AuthShowcaseService showcaseService) {
        this.showcaseService = showcaseService;
    }

    @GetMapping("/featured")
    public ResponseEntity<AuthShowcaseView> featured() {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(5)).cachePublic())
                .body(showcaseService.getShowcase());
    }
}
