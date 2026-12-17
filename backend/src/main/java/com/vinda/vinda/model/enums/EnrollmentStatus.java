package com.vinda.vinda.model.enums;

public enum EnrollmentStatus {
    ACTIVE,
    PENDING_PAYMENT,
    EXPIRED,
    CANCELLED;

    public boolean isTerminal() {
        return this == EXPIRED || this == CANCELLED;
    }
}
