package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.FixedClassWaitlist;
import com.vinda.vinda.model.entity.UserAccount;

import java.time.LocalDate;
import java.util.List;

/**
 * Service interface for fixed class waitlist operations.
 */
public interface FixedClassWaitlistService {

    FixedClassWaitlist joinWaitlist(UserAccount user, Long scheduleSetId, LocalDate desiredPeriodStart);

    void leaveWaitlist(Long waitlistId, UserAccount user);

    List<FixedClassWaitlist> getUserWaitlists(Long userId);

    List<FixedClassWaitlist> getScheduleSetWaitlist(Long scheduleSetId);

    boolean isAvailableForEnrollment(Long scheduleSetId, LocalDate periodStart);
}
