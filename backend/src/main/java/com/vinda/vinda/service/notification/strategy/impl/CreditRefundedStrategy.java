package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

@Slf4j
@Component("creditRefundedStrategy")
public class CreditRefundedStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing CREDIT_REFUNDED for user {}", PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String amount = String.valueOf(data.getOrDefault("amount", ""));
        String companyName = String.valueOf(data.getOrDefault("companyName", ""));
        return String.format("Se devolvieron %s créditos a tu cuenta en %s por cancelación del turno.", amount, companyName);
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
        return "💰 Créditos devueltos";
    }

    @Override
    public Integer getExpirationDays() {
        return 7;
    }
}
