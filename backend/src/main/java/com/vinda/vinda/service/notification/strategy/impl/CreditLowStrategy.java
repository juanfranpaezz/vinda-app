package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

@Slf4j
@Component("creditLowStrategy")
public class CreditLowStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing CREDIT_LOW for user {}", PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String remaining = String.valueOf(data.getOrDefault("remaining", ""));
        String companyName = String.valueOf(data.getOrDefault("companyName", ""));
        return String.format("Te quedan %s créditos en %s. Renovar tu paquete para seguir reservando.", remaining, companyName);
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        return "/client/credits";
    }

    @Override
    public boolean requiresAction() {
        return false;
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        return "⚠️ Créditos bajos";
    }

    @Override
    public Integer getExpirationDays() {
        return 7;
    }
}
