package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

@Slf4j
@Component("friendRequestReceivedStrategy")
public class FriendRequestReceivedStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing FRIEND_REQUEST_RECEIVED for user {}", PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String name = String.valueOf(data.getOrDefault("senderName", "Alguien"));
        return String.format("%s quiere ser tu amigo/a en VINDA. Revisá solicitudes en \"Amigos\".", name);
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        return "/client/friends?tab=requests";
    }

    @Override
    public boolean requiresAction() {
        return true;
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        String name = String.valueOf(data.getOrDefault("senderName", "Alguien"));
        return "Nueva solicitud de amistad de " + name;
    }

    @Override
    public Integer getExpirationDays() {
        return 30;
    }
}
