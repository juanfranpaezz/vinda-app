package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import java.util.Map;

@Slf4j
@Component("coordinationInviteStrategy")
public class CoordinationInviteStrategy implements NotificationStrategy {
    @Override public void process(Notification n) { }
    @Override public String formatMessage(Map<String, Object> data) {
        return String.valueOf(data.getOrDefault("creatorName", "Alguien")) + " te invitó a coordinar horarios.";
    }
    @Override public String getActionUrl(Map<String, Object> data) {
        Object sid = data.get("sessionId");
        return sid != null ? "/client/coordination/" + sid : "/client/coordination";
    }
    @Override public boolean requiresAction() { return true; }
    @Override public String generateTitle(Map<String, Object> data) { return "Coordinar horarios"; }
    @Override public Integer getExpirationDays() { return 7; }
}
