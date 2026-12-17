package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Strategy para alertar al owner cuando recibe una calificación negativa (1-2 estrellas).
 *
 * Expected data keys:
 * - clientDisplayName : String   ("Juan P.")
 * - stars             : String   ("1" o "2")
 * - serviceName       : String   (opcional)
 * - reviewText        : String   (opcional)
 * - appointmentId     : Long
 */
@Slf4j
@Component("negativeReviewAlertStrategy")
public class NegativeReviewAlertStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing NEGATIVE_REVIEW_ALERT for owner {}",
                PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String client = String.valueOf(data.getOrDefault("clientDisplayName", "Un cliente"));
        String stars = String.valueOf(data.getOrDefault("stars", "1"));
        String service = (String) data.get("serviceName");

        String serviceText = (service != null && !service.isBlank())
                ? " por " + service : "";

        return String.format("%s dejó una calificación de %s estrella(s)%s. Podés revisar y responder.",
                client, stars, serviceText);
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        return "/owner/reviews";
    }

    @Override
    public boolean requiresAction() {
        return false;
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        return "Calificación baja recibida";
    }

    @Override
    public Integer getExpirationDays() {
        return 7;
    }
}
