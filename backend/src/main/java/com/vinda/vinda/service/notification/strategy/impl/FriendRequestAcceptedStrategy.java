package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

@Slf4j
@Component("friendRequestAcceptedStrategy")
public class FriendRequestAcceptedStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing FRIEND_REQUEST_ACCEPTED for user {}", PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String name = String.valueOf(data.getOrDefault("accepterName", "Alguien"));
        return String.format("¡%s aceptó tu solicitud de amistad en VINDA!", name);
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        return "/client/friends";
    }

    @Override
    public boolean requiresAction() {
        return false;
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        String name = String.valueOf(data.getOrDefault("accepterName", "Alguien"));
        return "Solicitud aceptada — " + name;
    }

    @Override
    public Integer getExpirationDays() {
        return null;
    }
}
