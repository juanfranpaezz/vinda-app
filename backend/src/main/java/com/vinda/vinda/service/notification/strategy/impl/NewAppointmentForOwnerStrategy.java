package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Strategy for new appointment notifications directed to the company OWNER.
 *
 * Expected data keys:
 * - appointmentId      : Long
 * - clientName         : String
 * - professionalName   : String (optional)
 * - serviceName        : String (optional)
 * - appointmentDate    : String  (dd/MM/yyyy)
 * - startTime          : String  (HH:mm)
 */
@Slf4j
@Component("newAppointmentForOwnerStrategy")
public class NewAppointmentForOwnerStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing NEW_APPOINTMENT_FOR_OWNER for owner {}",
                PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String clientName      = String.valueOf(data.getOrDefault("clientName", "un cliente"));
        String professionalName = (String) data.get("professionalName");
        String serviceName     = (String) data.get("serviceName");
        String date            = String.valueOf(data.getOrDefault("appointmentDate", ""));
        String time            = String.valueOf(data.getOrDefault("startTime", ""));

        String serviceText = (serviceName != null && !serviceName.isBlank())
                ? " para " + serviceName : "";
        String profText = (professionalName != null && !professionalName.isBlank())
                ? " con " + professionalName : "";

        return String.format("Nuevo turno: %s%s%s el %s a las %s.",
                clientName, serviceText, profText, date, time);
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        return "/owner/agenda";
    }

    @Override
    public boolean requiresAction() {
        return false;
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        return "Nueva reserva recibida";
    }

    @Override
    public Integer getExpirationDays() {
        return 3;
    }
}
