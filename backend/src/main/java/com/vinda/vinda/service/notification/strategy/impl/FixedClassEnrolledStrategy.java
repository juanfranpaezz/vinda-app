package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

@Slf4j
@Component("fixedClassEnrolledStrategy")
public class FixedClassEnrolledStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing FIXED_CLASS_ENROLLED for user {}", PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String className = String.valueOf(data.getOrDefault("className", ""));
        String professionalName = String.valueOf(data.getOrDefault("professionalName", ""));
        return String.format("Te inscribiste a %s con %s. Tus sesiones ya están reservadas.", className, professionalName);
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
        return "✅ Inscripción a clase fija";
    }

    @Override
    public Integer getExpirationDays() {
        return 7;
    }
}
