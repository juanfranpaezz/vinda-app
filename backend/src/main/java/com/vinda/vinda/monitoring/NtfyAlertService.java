package com.vinda.vinda.monitoring;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Sends push notifications to ntfy.sh for critical infrastructure alerts.
 *
 * ntfy.sh is free, open-source, and requires no account.
 * Install the ntfy app on your phone and subscribe to the topic.
 *
 * Configuration:
 *   NTFY_TOPIC env var = your private topic (e.g. "vinda-alerts-abc123")
 *   Leave empty to disable push alerts (logs only).
 *
 * Usage:
 *   ntfyAlertService.sendCritical("Service DOWN", "Backend container stopped");
 *   ntfyAlertService.sendWarning("High memory", "JVM heap at 85%");
 *
 * Priority levels (ntfy convention):
 *   urgent (5) — service down, crash loop, deploy failure
 *   high   (4) — auto-rollback, deploy warning
 *   default(3) — degraded performance, high memory
 */
@Slf4j
@Service
public class NtfyAlertService {

    private static final String NTFY_BASE_URL = "https://ntfy.sh";
    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    @Value("${vinda.alerts.ntfy.topic:}")
    private String ntfyTopic;

    @Value("${vinda.alerts.ntfy.url:https://ntfy.sh}")
    private String ntfyUrl;

    // -------------------------------------------------------------------------
    // Public API
    // -------------------------------------------------------------------------

    /**
     * Sends an URGENT alert (priority 5 — phone will ring).
     * Use for: service down, crash loop detected, deploy failure.
     */
    public void sendCritical(String title, String message) {
        send(title, message, "urgent", "rotating_light");
    }

    /**
     * Sends a HIGH priority alert (priority 4).
     * Use for: auto-rollback executed, deploy warning.
     */
    public void sendHigh(String title, String message) {
        send(title, message, "high", "warning");
    }

    /**
     * Sends a DEFAULT priority alert (priority 3).
     * Use for: degraded performance, high memory, high DB pool usage.
     */
    public void sendWarning(String title, String message) {
        send(title, message, "default", "bell");
    }

    // -------------------------------------------------------------------------
    // Internal
    // -------------------------------------------------------------------------

    private void send(String title, String message, String priority, String tags) {
        if (ntfyTopic == null || ntfyTopic.isBlank()) {
            log.info("[Ntfy] NTFY_TOPIC not configured — skipping push alert: [{}] {}", title, message);
            return;
        }

        String url = (ntfyUrl != null && !ntfyUrl.isBlank() ? ntfyUrl : NTFY_BASE_URL)
                + "/" + ntfyTopic.trim();

        try {
            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(TIMEOUT)
                    .build();

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(TIMEOUT)
                    .header("Title", sanitizeHeader(title))
                    .header("Priority", priority)
                    .header("Tags", tags)
                    .POST(HttpRequest.BodyPublishers.ofString(message))
                    .build();

            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                log.info("[Ntfy] Alert sent: [{}] {} (priority={})", title, message, priority);
            } else {
                log.warn("[Ntfy] Alert failed with status {}: {}", response.statusCode(), response.body());
            }
        } catch (Exception e) {
            // Never crash the app because of a notification failure
            log.warn("[Ntfy] Could not send alert '{}': {}", title, e.getMessage());
        }
    }

    /** Removes newlines and non-ASCII to avoid HTTP header injection. */
    private String sanitizeHeader(String value) {
        if (value == null) return "";
        return value.replaceAll("[\\r\\n]", " ").trim();
    }
}
