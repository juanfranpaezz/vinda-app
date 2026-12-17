package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

@Slf4j
@Component("scheduleChangedStrategy")
public class ScheduleChangedStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing SCHEDULE_CHANGED for user {}", PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String professionalName = String.valueOf(data.getOrDefault("professionalName", "Tu profesional"));
        return String.format("%s modificó su agenda. Algunos turnos pueden haber cambiado.", professionalName);
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        return "/client/appointments";
    }

    @Override
    public boolean requiresAction() {
        return false;
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        return "Cambio en la agenda";
    }

    @Override
    public Integer getExpirationDays() {
        return 7;
    }
}
