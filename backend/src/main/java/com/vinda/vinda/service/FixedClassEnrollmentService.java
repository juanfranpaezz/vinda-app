package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.FixedClassEnrollment;
import com.vinda.vinda.model.entity.UserAccount;

import java.time.LocalDate;
import java.util.List;

/**
 * Service interface for fixed class enrollment operations.
 */
public interface FixedClassEnrollmentService {

    FixedClassEnrollment enroll(UserAccount client, Long scheduleSetId, boolean autoRenew, boolean isTrial);

    FixedClassEnrollment cancelEnrollment(Long enrollmentId, UserAccount requestedBy);

    FixedClassEnrollment markAsPaid(Long enrollmentId);

    List<FixedClassEnrollment> getClientEnrollments(Long clientId, Long companyId);

    List<FixedClassEnrollment> getAllClientEnrollments(Long clientId);

    List<FixedClassEnrollment> getScheduleSetEnrollments(Long scheduleSetId);

    long getActiveEnrollmentCount(Long scheduleSetId, LocalDate date);

    FixedClassEnrollment renewEnrollment(FixedClassEnrollment previous);
}
