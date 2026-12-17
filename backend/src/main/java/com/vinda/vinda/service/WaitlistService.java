package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.waitlist.WaitlistResponseDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Waitlist;

import java.util.List;

/**
 * Service interface for waitlist operations.
 */
public interface WaitlistService {

    WaitlistResponseDTO joinWaitlist(Waitlist waitlist);

    List<WaitlistResponseDTO> getUserWaitlists(Long userId);

    List<WaitlistResponseDTO> getByCompanyId(Long companyId);

    void acceptOffer(Long waitlistId, Long userId);

    void rejectOffer(Long waitlistId, Long userId);

    void cancelWaitlist(Long waitlistId, Long userId);

    void notifyWaitlistForNewSlot(Appointment appointment);

    void notifyWaitlistAfterGeneration(Long roomId);

    void notifyWaitlistForCancellation(Appointment cancelledAppointment);
}
