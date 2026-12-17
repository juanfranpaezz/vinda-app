package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

@Slf4j
@Component("coordinationCounterStrategy")
public class CoordinationCounterStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.debug("COORDINATION_COUNTER");
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String name = String.valueOf(data.getOrDefault("proposerName", "Alguien"));
        return name + " contrapropuso otro horario.";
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
        return "Contrapropuesta de horario";
    }

    @Override
    public Integer getExpirationDays() {
        return 7;
    }
}
