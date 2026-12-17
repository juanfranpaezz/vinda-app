package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

@Slf4j
@Component("fixedClassRenewedStrategy")
public class FixedClassRenewedStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing FIXED_CLASS_RENEWED for user {}", PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String className = String.valueOf(data.getOrDefault("className", ""));
        String newEndDate = String.valueOf(data.getOrDefault("newEndDate", ""));
        return String.format("Tu inscripción a %s se renovó automáticamente hasta el %s.", className, newEndDate);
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
        return "🔄 Clase fija renovada";
    }

    @Override
    public Integer getExpirationDays() {
        return 7;
    }
}
