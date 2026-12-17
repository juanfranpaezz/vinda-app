package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

@Slf4j
@Component("professionalSubstitutedStrategy")
public class ProfessionalSubstitutedStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing PROFESSIONAL_SUBSTITUTED for user {}", PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String date = String.valueOf(data.getOrDefault("date", ""));
        String className = String.valueOf(data.getOrDefault("className", ""));
        String substituteName = String.valueOf(data.getOrDefault("substituteName", ""));
        String originalName = String.valueOf(data.getOrDefault("originalName", ""));
        return String.format("Tu sesión del %s de %s será atendida por %s en lugar de %s.", date, className, substituteName, originalName);
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        return "/client/appointments";
    }

    @Override
    public boolean requiresAction() {
        return false;
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        return "🔄 Cambio de profesional";
    }

    @Override
    public Integer getExpirationDays() {
        return 5;
    }
}
