package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

@Slf4j
@Component("creditExpiringStrategy")
public class CreditExpiringStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing CREDIT_EXPIRING for user {}", PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String companyName = String.valueOf(data.getOrDefault("companyName", ""));
        String expirationDate = String.valueOf(data.getOrDefault("expirationDate", ""));
        return String.format("Tus créditos en %s vencen el %s. Aprovechalos antes de que expiren.", companyName, expirationDate);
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
        return "⏳ Créditos por vencer";
    }

    @Override
    public Integer getExpirationDays() {
        return 5;
    }
}
