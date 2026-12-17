package com.vinda.vinda.controller;

import com.vinda.vinda.monitoring.SyntheticHealthService;
import com.vinda.vinda.monitoring.SyntheticHealthService.SyntheticHealthResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public synthetic health endpoint for external monitoring tools (e.g. UptimeRobot).
 *
 * GET /api/health/synthetic
 *   - 200 if all checks UP
 *   - 503 if any check DOWN
 *
 * No authentication required — designed for external monitors.
 * Rate-limited by the existing rate-limit filter on /api/** if applicable.
 *
 * UptimeRobot config:
 *   URL:     https://vinda.app/api/health/synthetic
 *   Keyword: "UP"
 *   Interval: 5 minutes
 */
@Slf4j
@RestController
@RequestMapping("/api/health")
@RequiredArgsConstructor
public class SyntheticHealthController {

    private final SyntheticHealthService syntheticHealthService;

    @GetMapping("/synthetic")
    public ResponseEntity<SyntheticHealthResult> synthetic() {
        SyntheticHealthResult result = syntheticHealthService.runChecks();
        log.info("[SyntheticHealth] status={} totalMs={}", result.status(), result.totalLatencyMs());

        HttpStatus status = "UP".equals(result.status())
                ? HttpStatus.OK
                : HttpStatus.SERVICE_UNAVAILABLE;

        return ResponseEntity.status(status).body(result);
    }
}
