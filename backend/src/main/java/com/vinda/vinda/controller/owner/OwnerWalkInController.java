package com.vinda.vinda.controller.owner;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.dto.walkin.*;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import com.vinda.vinda.service.WalkInClientService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@RestController
@RequestMapping("/api/owner/walk-in")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
public class OwnerWalkInController {

    private final WalkInClientService walkInClientService;
    private final UserAccountService userAccountService;
    private final UserCompanyContextService userCompanyContextService;
    private final com.vinda.vinda.service.DynamicSlotsService dynamicSlotsService;
    private final com.vinda.vinda.service.AppointmentService appointmentService;
    private final com.vinda.vinda.service.ProfessionalProfileService professionalProfileService;
    private final com.vinda.vinda.repository.ServiceRepository serviceRepository;
    private final com.vinda.vinda.repository.BranchRepository branchRepository;
    private final com.vinda.vinda.repository.RoomRepository roomRepository;
    private final com.vinda.vinda.repository.WalkInClientRepository walkInClientRepository;

    @PostMapping("/clients")
    public ResponseEntity<WalkInClientResponseDTO> createWalkInClient(
            @Valid @RequestBody WalkInClientCreateDTO dto,
            Authentication authentication) {
        UserAccount user = getUser(authentication);
        Long companyId = getCompanyId(user);
        return ResponseEntity.ok(walkInClientService.create(dto, companyId, user.getId()));
    }

    @GetMapping("/clients")
    public ResponseEntity<List<WalkInClientResponseDTO>> listWalkInClients(
            @RequestParam(required = false) String q,
            Authentication authentication) {
        UserAccount user = getUser(authentication);
        Long companyId = getCompanyId(user);
        if (q != null && !q.isBlank()) {
            return ResponseEntity.ok(walkInClientService.search(companyId, q));
        }
        return ResponseEntity.ok(walkInClientService.listAll(companyId));
    }

    @GetMapping("/clients/{id}")
    public ResponseEntity<WalkInClientResponseDTO> getWalkInClient(
            @PathVariable Long id,
            Authentication authentication) {
        UserAccount user = getUser(authentication);
        Long companyId = getCompanyId(user);
        return ResponseEntity.ok(walkInClientService.getById(id, companyId));
    }

    @PutMapping("/clients/{id}")
    public ResponseEntity<WalkInClientResponseDTO> updateWalkInClient(
            @PathVariable Long id,
            @Valid @RequestBody WalkInClientCreateDTO dto,
            Authentication authentication) {
        UserAccount user = getUser(authentication);
        Long companyId = getCompanyId(user);
        return ResponseEntity.ok(walkInClientService.update(id, companyId, dto));
    }

    @GetMapping("/clients/search")
    public ResponseEntity<List<WalkInClientResponseDTO>> searchWalkInClients(
            @RequestParam String q,
            Authentication authentication) {
        UserAccount user = getUser(authentication);
        Long companyId = getCompanyId(user);
        return ResponseEntity.ok(walkInClientService.search(companyId, q));
    }

    @PostMapping("/book")
    public ResponseEntity<AppointmentResponseDTO> bookWalkIn(
            @Valid @RequestBody WalkInBookingRequestDTO dto,
            Authentication authentication) {
        UserAccount user = getUser(authentication);
        Long companyId = getCompanyId(user);
        return ResponseEntity.ok(walkInClientService.bookAppointment(dto, companyId, user.getId()));
    }

    @PostMapping("/book-dynamic")
    public ResponseEntity<AppointmentResponseDTO> bookDynamicWalkIn(
            @Valid @RequestBody com.vinda.vinda.model.dto.walkin.WalkInDynamicBookingRequestDTO dto,
            Authentication authentication) {
        UserAccount user = getUser(authentication);
        Long companyId = getCompanyId(user);

        if (dto.getProfessionalId() == null || dto.getServiceId() == null
                || dto.getBranchId() == null || dto.getDate() == null || dto.getTime() == null) {
            throw new IllegalArgumentException("professionalId, serviceId, branchId, date y time son obligatorios");
        }

        boolean isDynamic = dynamicSlotsService.isDynamicSlotsEnabled(dto.getProfessionalId(), companyId);
        if (!isDynamic) {
            throw new IllegalStateException("Slots dinámicos no están activos para este profesional");
        }

        int bufferMinutes = dynamicSlotsService.getBufferMinutes(dto.getProfessionalId(), companyId);

        com.vinda.vinda.model.entity.Service service = serviceRepository.findById(dto.getServiceId())
                .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException("Service", dto.getServiceId()));
        com.vinda.vinda.model.entity.Branch branch = branchRepository.findById(dto.getBranchId())
                .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException("Branch", dto.getBranchId()));
        com.vinda.vinda.model.entity.ProfessionalProfile professional =
                professionalProfileService.findById(dto.getProfessionalId());

        com.vinda.vinda.model.entity.Room room = roomRepository.findByBranchAndIsActiveTrue(branch).stream()
                .findFirst().orElse(null);

        return ResponseEntity.ok(appointmentService.createDynamicAppointment(
                professional, null, service, branch, room,
                dto.getDate(), dto.getTime(),
                bufferMinutes, com.vinda.vinda.model.enums.AppointmentActor.OWNER));
    }

    private UserAccount getUser(Authentication authentication) {
        String email = authentication.getName();
        return userAccountService.findByEmail(email);
    }

    private Long getCompanyId(UserAccount user) {
        Company company = userCompanyContextService.getOwnerCompany(user)
                .or(() -> userCompanyContextService.getCompaniesByRole(user, com.vinda.vinda.model.enums.UserRole.SUPERVISOR)
                        .stream().findFirst())
                .orElseThrow(() -> new IllegalStateException("No se encontró empresa asociada al usuario."));
        return company.getId();
    }
}
