package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import java.util.Map;

@Slf4j
@Component("coordinationConfirmedStrategy")
public class CoordinationConfirmedStrategy implements NotificationStrategy {
    @Override public void process(Notification n) { }
    @Override public String formatMessage(Map<String, Object> data) {
        return "El grupo confirmó un horario. Ya está en tu agenda.";
    }
    @Override public String getActionUrl(Map<String, Object> data) { return "/client/agenda"; }
    @Override public boolean requiresAction() { return false; }
    @Override public String generateTitle(Map<String, Object> data) { return "Horario confirmado"; }
    @Override public Integer getExpirationDays() { return 30; }
}
