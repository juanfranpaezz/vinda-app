package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

@Slf4j
@Component("fixedClassSessionCancelledStrategy")
public class FixedClassSessionCancelledStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing FIXED_CLASS_SESSION_CANCELLED for user {}", PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String className = String.valueOf(data.getOrDefault("className", ""));
        String date = String.valueOf(data.getOrDefault("date", ""));
        return String.format("Tu sesión de %s del %s fue cancelada por ausencia del profesional sin suplente.", className, date);
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        return "/client/fixed-classes";
    }

    @Override
    public boolean requiresAction() {
        return false;
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        return "📅 Sesión cancelada";
    }

    @Override
    public Integer getExpirationDays() {
        return 5;
    }
}
