package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Strategy for new appointment notifications directed to the assigned PROFESSIONAL.
 *
 * Expected data keys:
 * - appointmentId    : Long
 * - clientName       : String
 * - serviceName      : String (optional)
 * - appointmentDate  : String  (dd/MM/yyyy)
 * - startTime        : String  (HH:mm)
 */
@Slf4j
@Component("newAppointmentForProfessionalStrategy")
public class NewAppointmentForProfessionalStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing NEW_APPOINTMENT_FOR_PROFESSIONAL for professional {}",
                PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String clientName  = String.valueOf(data.getOrDefault("clientName", "un cliente"));
        String serviceName = (String) data.get("serviceName");
        String date        = String.valueOf(data.getOrDefault("appointmentDate", ""));
        String time        = String.valueOf(data.getOrDefault("startTime", ""));

        String serviceText = (serviceName != null && !serviceName.isBlank())
                ? " para " + serviceName : "";

        return String.format("Nuevo turno: %s%s el %s a las %s.",
                clientName, serviceText, date, time);
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        return "/dashboard";
    }

    @Override
    public boolean requiresAction() {
        return false;
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        return "Nuevo turno reservado";
    }

    @Override
    public Integer getExpirationDays() {
        return 3;
    }
}
