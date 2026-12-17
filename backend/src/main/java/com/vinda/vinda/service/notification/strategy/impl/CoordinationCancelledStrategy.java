package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

@Slf4j
@Component("coordinationCancelledStrategy")
public class CoordinationCancelledStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.debug("COORDINATION_CANCELLED");
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String name = String.valueOf(data.getOrDefault("creatorName", "El organizador"));
        return name + " canceló la coordinación de horarios.";
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        return "/client/coordination";
    }

    @Override
    public boolean requiresAction() {
        return false;
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        return "Coordinación cancelada";
    }

    @Override
    public Integer getExpirationDays() {
        return 14;
    }
}
