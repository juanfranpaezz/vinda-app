package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

@Slf4j
@Component("fixedClassCancelledNonpaymentStrategy")
public class FixedClassCancelledNonpaymentStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing FIXED_CLASS_CANCELLED_NONPAYMENT for user {}", PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String className = String.valueOf(data.getOrDefault("className", ""));
        return String.format("Tu inscripción a %s fue cancelada por falta de pago. Contactá con la empresa para reactivarla.", className);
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
        return "⚠️ Clase fija cancelada";
    }

    @Override
    public Integer getExpirationDays() {
        return 7;
    }
}
