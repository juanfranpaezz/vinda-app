package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

@Slf4j
@Component("coordinationProposalStrategy")
public class CoordinationProposalStrategy implements NotificationStrategy {
    @Override
    public void process(Notification n) {
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        return String.valueOf(data.getOrDefault("proposerName", "Alguien")) + " propuso un horario.";
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        Object sid = data.get("sessionId");
        return sid != null ? "/client/coordination/" + sid : "/client/coordination";
    }

    @Override
    public boolean requiresAction() {
        return true;
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        return "Propuesta de horario";
    }

    @Override
    public Integer getExpirationDays() {
        return 7;
    }
}
