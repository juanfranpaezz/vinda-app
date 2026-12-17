package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.walkin.WalkInBookingRequestDTO;
import com.vinda.vinda.model.dto.walkin.WalkInClientCreateDTO;
import com.vinda.vinda.model.dto.walkin.WalkInClientResponseDTO;
import com.vinda.vinda.model.dto.walkin.WalkInLinkRequestDTO;
import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.entity.WalkInClient;

import java.util.List;

public interface WalkInClientService {

    WalkInClientResponseDTO create(WalkInClientCreateDTO dto, Long companyId, Long createdByUserId);

    WalkInClientResponseDTO getById(Long id, Long companyId);

    List<WalkInClientResponseDTO> search(Long companyId, String query);

    List<WalkInClientResponseDTO> listAll(Long companyId);

    WalkInClientResponseDTO update(Long id, Long companyId, WalkInClientCreateDTO dto);

    AppointmentResponseDTO bookAppointment(WalkInBookingRequestDTO dto, Long companyId, Long bookedByUserId);

    List<WalkInClientResponseDTO> findMatchesForRegistration(String email, String phone);

    void linkWalkIns(WalkInLinkRequestDTO dto, Long clientProfileId);
}
