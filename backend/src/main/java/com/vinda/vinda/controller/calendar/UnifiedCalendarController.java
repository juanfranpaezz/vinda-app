package com.vinda.vinda.controller.calendar;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.InvalidEntityException;
import com.vinda.vinda.model.dto.calendar.CompanyCalendarViewDTO;
import com.vinda.vinda.model.dto.calendar.UnifiedCalendarEventDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.service.AccessControlService;
import com.vinda.vinda.service.CompanyService;
import com.vinda.vinda.service.ProfessionalProfileService;
import com.vinda.vinda.service.UnifiedCalendarService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.utils.SecurityUtils;
import com.vinda.vinda.config.SecurityRoles;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * Controlador para calendarios unificados.
 * 
 * Endpoints:
 * - GET /api/calendar/professional/unified: Calendario unificado de profesional
 * - GET /api/calendar/company/{companyId}/owner: Calendario de empresa (dueño)
 * - GET /api/calendar/company/{companyId}/supervisor: Calendario de empresa (supervisor)
 * 
 * Aplica Single Responsibility Principle - solo maneja endpoints de calendario.
 * Aplica Separation of Concerns - delega lógica de negocio a servicios.
 */
@Slf4j
@RestController
@RequestMapping("/api/calendar")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
public class UnifiedCalendarController {

    private final UnifiedCalendarService unifiedCalendarService;
    private final ProfessionalProfileService professionalProfileService;
    private final CompanyService companyService;
    private final UserAccountService userAccountService;
    private final AccessControlService accessControlService;
    private final SecurityUtils securityUtils;

    /**
     * Obtiene el calendario unificado de un profesional.
     * Incluye turnos donde actúa como profesional y como cliente.
     * 
     * @param startDate Fecha de inicio (opcional, por defecto: hoy)
     * @param endDate Fecha de fin (opcional, por defecto: hoy + 30 días)
     * @return Lista de eventos del calendario unificado
     */
    @GetMapping("/professional/unified")
    public ResponseEntity<List<UnifiedCalendarEventDTO>> getProfessionalUnifiedCalendar(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        log.info("Getting unified calendar for professional");

        try {
            // Obtener usuario autenticado
            Long userId = securityUtils.getCurrentUserId();
            if (userId == null) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
            }

            UserAccount userAccount = userAccountService.findById(userId);

            // Verificar que tenga ProfessionalProfile (indica que es profesional)
            // Todos los usuarios son CLIENT, pero los profesionales tienen ProfessionalProfile
            ProfessionalProfile professional;
            try {
                professional = professionalProfileService.findByUserAccount(userAccount);
            } catch (com.vinda.vinda.exception.EntityNotFoundException e) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
            }

            // Valores por defecto para fechas
            if (startDate == null) {
                startDate = LocalDate.now();
            }
            if (endDate == null) {
                endDate = startDate.plusDays(30);
            }

            // Validar rango de fechas
            if (endDate.isBefore(startDate)) {
                throw new InvalidEntityException("Calendar", 
                        "endDate must be after or equal to startDate");
            }

            // Obtener calendario unificado
            List<UnifiedCalendarEventDTO> events = unifiedCalendarService.getProfessionalUnifiedCalendar(
                    professional, startDate, endDate);

            log.info("Returning {} events for professional id: {}", events.size(), professional.getId());
            return ResponseEntity.ok(events);

        } catch (EntityNotFoundException e) {
            log.warn("Entity not found: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        } catch (InvalidEntityException e) {
            log.warn("Invalid request: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).build();
        } catch (Exception e) {
            log.error("Error getting unified calendar", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    /**
     * Obtiene el calendario de una empresa (vista de dueño).
     * Solo accesible para dueños de la empresa.
     * 
     * @param companyId ID de la empresa
     * @param startDate Fecha de inicio (opcional, por defecto: hoy)
     * @param endDate Fecha de fin (opcional, por defecto: hoy + 30 días)
     * @return Lista de eventos del calendario de empresa
     */
    @GetMapping("/company/{companyId}/owner")
    public ResponseEntity<List<CompanyCalendarViewDTO>> getOwnerCompanyCalendar(
            @PathVariable Long companyId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        log.info("Getting owner company calendar for company id: {}", companyId);

        try {
            // Obtener usuario autenticado
            Long userId = securityUtils.getCurrentUserId();
            if (userId == null) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
            }

            UserAccount userAccount = userAccountService.findById(userId);

            // Obtener empresa
            Company company = companyService.findById(companyId);

            // ✅ FIX: Usar AccessControlService para validar ownership
            try {
                accessControlService.validateOwnership(userAccount, company);
            } catch (com.vinda.vinda.exception.UnauthorizedException e) {
                log.warn("User {} is not owner of company {}: {}", userId, companyId, e.getMessage());
                return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
            }

            // Valores por defecto para fechas
            if (startDate == null) {
                startDate = LocalDate.now();
            }
            if (endDate == null) {
                endDate = startDate.plusDays(30);
            }

            // Validar rango de fechas
            if (endDate.isBefore(startDate)) {
                throw new InvalidEntityException("Calendar", 
                        "endDate must be after or equal to startDate");
            }

            // Obtener calendario de empresa
            List<CompanyCalendarViewDTO> events = unifiedCalendarService.getOwnerCompanyCalendar(
                    company, startDate, endDate);

            log.info("Returning {} events for company id: {}", events.size(), companyId);
            return ResponseEntity.ok(events);

        } catch (EntityNotFoundException e) {
            log.warn("Entity not found: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        } catch (InvalidEntityException e) {
            log.warn("Invalid request: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).build();
        } catch (Exception e) {
            log.error("Error getting owner company calendar", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    /**
     * Obtiene el calendario de una empresa (vista de supervisor).
     * Accesible para supervisores y dueños de la empresa.
     * 
     * @param companyId ID de la empresa
     * @param startDate Fecha de inicio (opcional, por defecto: hoy)
     * @param endDate Fecha de fin (opcional, por defecto: hoy + 30 días)
     * @return Lista de eventos del calendario de empresa
     */
    @GetMapping("/company/{companyId}/supervisor")
    public ResponseEntity<List<CompanyCalendarViewDTO>> getSupervisorCompanyCalendar(
            @PathVariable Long companyId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        log.info("Getting supervisor company calendar for company id: {}", companyId);

        try {
            // Obtener usuario autenticado
            Long userId = securityUtils.getCurrentUserId();
            if (userId == null) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
            }

            UserAccount userAccount = userAccountService.findById(userId);

            // Obtener empresa
            Company company = companyService.findById(companyId);

            // ✅ FIX: Usar AccessControlService para validar rol SUPERVISOR o OWNER
            try {
                accessControlService.validateAnyRoleInCompany(userAccount, company, 
                        UserRole.SUPERVISOR, UserRole.OWNER);
            } catch (com.vinda.vinda.exception.UnauthorizedException e) {
                log.warn("User {} is not supervisor or owner of company {}: {}", 
                        userId, companyId, e.getMessage());
                return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
            }

            // Valores por defecto para fechas
            if (startDate == null) {
                startDate = LocalDate.now();
            }
            if (endDate == null) {
                endDate = startDate.plusDays(30);
            }

            // Validar rango de fechas
            if (endDate.isBefore(startDate)) {
                throw new InvalidEntityException("Calendar", 
                        "endDate must be after or equal to startDate");
            }

            // Obtener calendario de empresa
            List<CompanyCalendarViewDTO> events = unifiedCalendarService.getSupervisorCompanyCalendar(
                    company, startDate, endDate);

            log.info("Returning {} events for company id: {}", events.size(), companyId);
            return ResponseEntity.ok(events);

        } catch (EntityNotFoundException e) {
            log.warn("Entity not found: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        } catch (InvalidEntityException e) {
            log.warn("Invalid request: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).build();
        } catch (Exception e) {
            log.error("Error getting supervisor company calendar", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }
}

