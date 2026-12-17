package com.vinda.vinda.model.enums;

/**
 * Estado del vínculo de amistad entre dos usuarios (registro canónico user_a &lt; user_b).
 */
public enum FriendshipStatus {
    PENDING,
    ACCEPTED,
    REJECTED,
    REMOVED,
    BLOCKED
}
