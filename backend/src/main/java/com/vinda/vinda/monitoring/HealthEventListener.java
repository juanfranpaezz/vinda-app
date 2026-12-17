package com.vinda.vinda.monitoring;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.availability.AvailabilityChangeEvent;
import org.springframework.boot.availability.LivenessState;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Listens to Spring Boot availability state changes and sends Ntfy alerts.
 *
 * Spring Boot publishes:
 *   - LivenessState.BROKEN    → app is in unrecoverable state, should be restarted
 *   - LivenessState.CORRECT   → app is live and healthy (recovery)
 *   - ReadinessState.REFUSING_TRAFFIC → app is not ready to accept requests
 *   - ReadinessState.ACCEPTING_TRAFFIC → app is ready (recovery)
 *
 * These events are triggered by:
 *   - The app itself when it detects an unrecoverable error
 *   - K8s/Docker health probes (via /actuator/health/liveness and /actuator/health/readiness)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class HealthEventListener {

    private final NtfyAlertService ntfyAlertService;

    @EventListener
    public void onLivenessChange(AvailabilityChangeEvent<LivenessState> event) {
        LivenessState state = event.getState();
        if (state == LivenessState.BROKEN) {
            log.error("[HealthEvent] Liveness state BROKEN — application needs restart");
            ntfyAlertService.sendCritical(
                    "VINDA: App BROKEN",
                    "LivenessState=BROKEN. La aplicacion necesita reiniciarse. " +
                    "Docker deberia haberla reiniciado automaticamente."
            );
        } else if (state == LivenessState.CORRECT) {
            log.info("[HealthEvent] Liveness state CORRECT — application recovered");
        }
    }

    @EventListener
    public void onReadinessChange(AvailabilityChangeEvent<ReadinessState> event) {
        ReadinessState state = event.getState();
        if (state == ReadinessState.REFUSING_TRAFFIC) {
            log.warn("[HealthEvent] Readiness state REFUSING_TRAFFIC — app is not ready");
            ntfyAlertService.sendHigh(
                    "VINDA: App no disponible",
                    "ReadinessState=REFUSING_TRAFFIC. La app no acepta requests. " +
                    "Revisar logs del backend."
            );
        } else if (state == ReadinessState.ACCEPTING_TRAFFIC) {
            log.info("[HealthEvent] Readiness state ACCEPTING_TRAFFIC — app ready");
        }
    }
}
