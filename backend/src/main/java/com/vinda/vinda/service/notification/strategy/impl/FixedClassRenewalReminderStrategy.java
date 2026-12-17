package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

@Slf4j
@Component("fixedClassRenewalReminderStrategy")
public class FixedClassRenewalReminderStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing FIXED_CLASS_RENEWAL_REMINDER for user {}", PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String className = String.valueOf(data.getOrDefault("className", ""));
        String endDate = String.valueOf(data.getOrDefault("endDate", ""));
        return String.format("Tu período en %s termina el %s. Si querés continuar, asegurate de tener el pago al día.", className, endDate);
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
        return "🔄 Renovación de clase fija";
    }

    @Override
    public Integer getExpirationDays() {
        return 7;
    }
}
