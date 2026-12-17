package com.vinda.vinda.controller;

import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.dto.notification.ProfessionalInvitationDTO;
import com.vinda.vinda.model.dto.owner.InviteProfessionalDTO;
import com.vinda.vinda.model.dto.common.PageResponseDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.service.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import com.vinda.vinda.config.SecurityRoles;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * Controlador REST para operaciones de Owner.
 * 
 * Endpoints:
 * - POST /api/owner/companies/{companyId}/invite-professional - Enviar invitación
 * - GET /api/owner/companies/{companyId}/invitations - Listar invitaciones
 * - DELETE /api/owner/companies/{companyId}/invitations/{invitationId} - Cancelar invitación
 * - GET /api/owner/companies/{companyId}/professionals/{professionalId}/appointments - Ver appointments de un profesional
 * 
 * Todos los endpoints requieren rol OWNER y ownership de la empresa.
 */
@Slf4j
@RestController
@RequestMapping("/api/owner/companies")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
public class OwnerController {

    private final ProfessionalInvitationService invitationService;
    private final CompanyService companyService;
    private final UserAccountService userAccountService;
    private final AccessControlService accessControlService;
    private final AppointmentService appointmentService;
    private final ProfessionalProfileService professionalProfileService;
    private final com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository assignmentRepository;
    private final com.vinda.vinda.service.ScheduleManagementService scheduleManagementService;
    private final UserCompanyContextService userCompanyContextService;

    @GetMapping
    public ResponseEntity<List<java.util.Map<String, Object>>> getMyCompanies(Authentication authentication) {
        UserAccount user = userAccountService.findByEmail(authentication.getName());
        var companies = userCompanyContextService.getCompaniesByRole(user, com.vinda.vinda.model.enums.UserRole.OWNER);
        var result = companies.stream().map(c -> {
            var map = new java.util.LinkedHashMap<String, Object>();
            map.put("id", c.getId());
            map.put("name", c.getName());
            map.put("isActive", c.getIsActive());
            return (java.util.Map<String, Object>) map;
        }).toList();
        return ResponseEntity.ok(result);
    }

    /**
     * Invita a un profesional a la empresa.
     * 
     * Validaciones automáticas (en servicio):
     * - Email existe
     * - Usuario no está ya en la empresa
     * - No tiene invitación PENDING
     * - Rate limiting
     * 
     * @param companyId ID de la empresa
     * @param dto Datos de la invitación
     * @param authentication Usuario autenticado (owner)
     * @return Invitación creada (201 Created)
     */
    // H#7: companyId en path → SpEL scoped (defense-in-depth contra tenant-confusion; service-layer también valida via validateOwnership)
    @PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR_FOR_COMPANY)
    @PostMapping("/{companyId}/invite-professional")
    public ResponseEntity<ProfessionalInvitationDTO> inviteProfessional(
            @PathVariable Long companyId,
            @Valid @RequestBody InviteProfessionalDTO dto,
            Authentication authentication
    ) {
        UserAccount owner = userAccountService.findByEmail(authentication.getName());
        Company company = companyService.findById(companyId);
        
        // ✅ FIX: Usar AccessControlService para validar ownership (usa UserRoleAssignment)
        // Q-O3=C: SUPERVISOR tiene mismos permisos que OWNER — aceptar ambos roles
        accessControlService.validateAnyRoleInCompany(owner, company, com.vinda.vinda.model.enums.UserRole.OWNER, com.vinda.vinda.model.enums.UserRole.SUPERVISOR);
        
        ProfessionalInvitationDTO invitation = invitationService.inviteProfessional(company, owner, dto);
        
        return ResponseEntity.status(HttpStatus.CREATED).body(invitation);
    }

    /**
     * Lista todas las invitaciones de una empresa.
     * 
     * @param companyId ID de la empresa
     * @param authentication Usuario autenticado (owner)
     * @param pending true para solo pendientes
     * @return Lista de invitaciones
     */
    // H#7: companyId en path → SpEL scoped
    @PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR_FOR_COMPANY)
    @GetMapping("/{companyId}/invitations")
    public ResponseEntity<List<ProfessionalInvitationDTO>> getCompanyInvitations(
            @PathVariable Long companyId,
            Authentication authentication,
            @RequestParam(required = false, defaultValue = "false") boolean pending
    ) {
        UserAccount owner = userAccountService.findByEmail(authentication.getName());
        Company company = companyService.findById(companyId);
        
        // ✅ FIX: Usar AccessControlService para validar ownership (usa UserRoleAssignment)
        // Q-O3=C: SUPERVISOR tiene mismos permisos que OWNER — aceptar ambos roles
        accessControlService.validateAnyRoleInCompany(owner, company, com.vinda.vinda.model.enums.UserRole.OWNER, com.vinda.vinda.model.enums.UserRole.SUPERVISOR);
        
        List<ProfessionalInvitationDTO> invitations = pending
                ? invitationService.getCompanyPendingInvitations(company)
                : invitationService.getCompanyInvitations(company);
        
        return ResponseEntity.ok(invitations);
    }

    /**
     * Cancela una invitación pendiente.
     * 
     * @param companyId ID de la empresa
     * @param invitationId ID de la invitación
     * @param authentication Usuario autenticado (owner)
     * @return 204 No Content
     */
    // H#7: companyId en path → SpEL scoped
    @PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR_FOR_COMPANY)
    @DeleteMapping("/{companyId}/invitations/{invitationId}")
    public ResponseEntity<Void> cancelInvitation(
            @PathVariable Long companyId,
            @PathVariable Long invitationId,
            Authentication authentication
    ) {
        UserAccount owner = userAccountService.findByEmail(authentication.getName());
        Company company = companyService.findById(companyId);
        
        // ✅ FIX: Usar AccessControlService para validar ownership (usa UserRoleAssignment)
        // Q-O3=C: SUPERVISOR tiene mismos permisos que OWNER — aceptar ambos roles
        accessControlService.validateAnyRoleInCompany(owner, company, com.vinda.vinda.model.enums.UserRole.OWNER, com.vinda.vinda.model.enums.UserRole.SUPERVISOR);
        
        invitationService.cancelInvitation(invitationId, owner);
        
        return ResponseEntity.noContent().build();
    }
    
    /**
     * Obtiene los appointments de un profesional en la empresa del owner.
     * 
     * Uso típico: Owner abre el perfil de un profesional y ve su agenda/horarios.
     * 
     * Validaciones:
     * - Owner debe ser owner de la empresa
     * - Profesional debe estar asignado a la empresa
     * 
     * @param companyId ID de la empresa
     * @param professionalId ID del profesional
     * @param startDate Fecha de inicio (opcional, default: hoy)
     * @param endDate Fecha de fin (opcional, default: +3 meses)
     * @param status Estado de appointments (opcional: AVAILABLE, CONFIRMED, etc.)
     * @param page Número de página (default: 0)
     * @param size Tamaño de página (default: 20, max: 100)
     * @param authentication Usuario autenticado (owner)
     * @return Página de appointments del profesional en la empresa
     */
    // H#7: companyId en path → SpEL scoped
    @PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR_FOR_COMPANY)
    @GetMapping("/{companyId}/professionals/{professionalId}/appointments")
    public ResponseEntity<PageResponseDTO<AppointmentResponseDTO>> getProfessionalAppointments(
            @PathVariable Long companyId,
            @PathVariable Long professionalId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Authentication authentication
    ) {
        log.info("Owner viewing appointments for professional {} in company {}", professionalId, companyId);
        
        // 1. Validar owner de la empresa
        UserAccount owner = userAccountService.findByEmail(authentication.getName());
        Company company = companyService.findById(companyId);
        // Q-O3=C: SUPERVISOR tiene mismos permisos que OWNER — aceptar ambos roles
        accessControlService.validateAnyRoleInCompany(owner, company, com.vinda.vinda.model.enums.UserRole.OWNER, com.vinda.vinda.model.enums.UserRole.SUPERVISOR);
        
        // 2. Obtener y validar profesional
        ProfessionalProfile professional = professionalProfileService.findById(professionalId);
        
        // 3. Verificar que el profesional esté asignado a esta empresa
        assignmentRepository.findByProfessionalAndCompanyAndIsActiveTrue(professional, company)
                .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException(
                        "Professional " + professionalId + " is not assigned to company " + companyId));
        
        // 4. Establecer rango de fechas por defecto
        if (startDate == null) {
            startDate = LocalDate.now();
        }
        if (endDate == null) {
            endDate = startDate.plusMonths(3);
        }
        
        // 5. Validar paginación
        if (page < 0) page = 0;
        if (size < 1) size = 20;
        if (size > 100) size = 100;
        
        Pageable pageable = PageRequest.of(page, size, Sort.by("date", "startTime").ascending());
        
        // 6. Obtener appointments del profesional en esta empresa
        Page<AppointmentResponseDTO> appointmentsPage = appointmentService
                .getAppointmentsByProfessionalAndCompanyAndDateRange(
                        professional, company, startDate, endDate, status, pageable);
        
        // 7. Construir response
        PageResponseDTO<AppointmentResponseDTO> response = PageResponseDTO
                .<AppointmentResponseDTO>builder()
                .content(appointmentsPage.getContent())
                .page(appointmentsPage.getNumber())
                .size(appointmentsPage.getSize())
                .totalElements(appointmentsPage.getTotalElements())
                .totalPages(appointmentsPage.getTotalPages())
                .first(appointmentsPage.isFirst())
                .last(appointmentsPage.isLast())
                .hasNext(appointmentsPage.hasNext())
                .hasPrevious(appointmentsPage.hasPrevious())
                .build();
        
        log.info("Returning {} appointments for professional {} in company {} (page {}/{})",
                appointmentsPage.getTotalElements(), professionalId, companyId,
                page + 1, appointmentsPage.getTotalPages());
        
        return ResponseEntity.ok(response);
    }
    
    /**
     * Obtiene los horarios completos de un profesional en la empresa del owner.
     * 
     * ✅ MISMO FORMATO QUE /api/professional/all-schedules
     * Retorna CompleteProfessionalScheduleDTO con:
     * - professionalSchedules: Horarios propios del profesional
     * - roomScheduleAssignments: Asignaciones a salas
     * - appointments: TODOS los appointments (disponibles + reservados)
     * - company: Info de la empresa
     * 
     * Uso típico: Owner abre el calendario de un profesional desde el listado.
     * 
     * @param companyId ID de la empresa
     * @param professionalId ID del profesional
     * @param startDate Fecha de inicio
     * @param endDate Fecha de fin
     * @param authentication Usuario autenticado (owner)
     * @return Lista con un solo CompleteProfessionalScheduleDTO (la empresa del owner)
     */
    // H#7: companyId en path → SpEL scoped
    @PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR_FOR_COMPANY)
    @GetMapping("/{companyId}/professionals/{professionalId}/schedules")
    public ResponseEntity<List<com.vinda.vinda.model.dto.schedule.CompleteProfessionalScheduleDTO>> getProfessionalSchedules(
            @PathVariable Long companyId,
            @PathVariable Long professionalId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            Authentication authentication
    ) {
        log.info("Owner viewing schedules for professional {} in company {} from {} to {}",
                professionalId, companyId, startDate, endDate);
        
        // 1. Validar owner de la empresa
        UserAccount owner = userAccountService.findByEmail(authentication.getName());
        Company company = companyService.findById(companyId);
        // Q-O3=C: SUPERVISOR tiene mismos permisos que OWNER — aceptar ambos roles
        accessControlService.validateAnyRoleInCompany(owner, company, com.vinda.vinda.model.enums.UserRole.OWNER, com.vinda.vinda.model.enums.UserRole.SUPERVISOR);
        
        // 2. Obtener y validar profesional
        ProfessionalProfile professional = professionalProfileService.findById(professionalId);
        
        // 3. Verificar que el profesional esté asignado a esta empresa
        assignmentRepository.findByProfessionalAndCompanyAndIsActiveTrue(professional, company)
                .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException(
                        "Professional " + professionalId + " is not assigned to company " + companyId));
        
        // 4. Obtener horarios completos (IGUAL que /api/professional/all-schedules con companyId)
        List<com.vinda.vinda.model.dto.schedule.CompleteProfessionalScheduleDTO> schedules =
                scheduleManagementService.getAllSchedulesForProfessional(
                        professional, startDate, endDate, companyId);
        
        log.info("Returning schedules for professional {} in company {} ({} companies)",
                professionalId, companyId, schedules.size());
        
        return ResponseEntity.ok(schedules);
    }
}
