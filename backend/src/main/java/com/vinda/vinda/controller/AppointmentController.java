package com.vinda.vinda.controller;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.exception.UnauthorizedException;
import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.service.AppointmentService;
import com.vinda.vinda.service.ProfessionalProfileService;
import com.vinda.vinda.service.ClientProfileService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.mapper.AppointmentMapper;
import com.vinda.vinda.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * Controlador compartido para operaciones de turnos.
 * 
 * V14: Agregada validación multi-tenant robusta
 * - Valida que appointment.company pertenezca al usuario autenticado
 * - Previene data leakage entre empresas
 * 
 * ✅ FIX: Ahora valida que el usuario autenticado tenga acceso al turno.
 * Un usuario solo puede ver turnos donde es:
 * - El cliente del turno
 * - El profesional del turno
 * - Un owner/supervisor de la empresa del profesional
 */
@Slf4j
@RestController
@RequestMapping("/api/appointments")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
public class AppointmentController {

    private final AppointmentService appointmentService;
    private final ProfessionalProfileService professionalProfileService;
    private final ClientProfileService clientProfileService;
    private final UserAccountService userAccountService;
    private final SecurityUtils securityUtils;
    private final AppointmentMapper appointmentMapper;

    @GetMapping("/{id}")
    public ResponseEntity<AppointmentResponseDTO> getAppointment(
            @PathVariable Long id,
            @RequestParam(required = false) Long professionalId,
            @RequestParam(required = false) Long patientId) {
        
        // V14: Validar autenticación
        Long currentUserId = securityUtils.getCurrentUserId();
        if (currentUserId == null) {
            log.warn("Unauthenticated user attempted to access appointment {}", id);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        UserAccount userAccount = userAccountService.findById(currentUserId);
        
        // Obtener el turno primero para validar acceso
        Appointment appointment;
        try {
            appointment = appointmentService.findById(id);
        } catch (com.vinda.vinda.exception.EntityNotFoundException e) {
            log.warn("Appointment {} not found", id);
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        }

        // V14: Validar acceso multi-tenant
        boolean companyAccessGranted = false;
        if (appointment.getCompany() != null) {
            try {
                securityUtils.validateCompanyAccess(userAccount, appointment.getCompany());
                companyAccessGranted = true; // Owner / Supervisor / Professional de la empresa
            } catch (UnauthorizedException e) {
                // Sin acceso por company → verificar acceso directo como cliente/profesional
                boolean hasDirectAccess = validateDirectAccess(userAccount, appointment);
                if (!hasDirectAccess) {
                    log.warn("User {} attempted to access appointment {} without permission", 
                            currentUserId, id);
                    return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
            }
        } else {
            // Sin company (profesional independiente), validar acceso directo
            boolean hasDirectAccess = validateDirectAccess(userAccount, appointment);
            if (!hasDirectAccess) {
            log.warn("User {} attempted to access appointment {} without permission", 
                    currentUserId, id);
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
            }
        }
        
        // Si el acceso fue validado por company (owner/supervisor/profesional de la empresa),
        // retornar el DTO completo directamente — incluye clientNames, maxCapacity, companyId.
        if (companyAccessGranted) {
            return ResponseEntity.ok(appointmentMapper.toDTO(appointment));
        }

        // Acceso por relación directa (cliente o profesional del turno): usar getAppointmentById
        // que verifica la pertenencia antes de retornar.
        ProfessionalProfile professional = null;
        ClientProfile client = null;
        
        if (professionalId != null) {
            try {
                professional = professionalProfileService.findById(professionalId);
            } catch (com.vinda.vinda.exception.EntityNotFoundException e) {
                professional = null;
            }
        }
        
        if (patientId != null) {
            try {
                client = clientProfileService.findById(patientId);
            } catch (com.vinda.vinda.exception.EntityNotFoundException e) {
                client = null;
            }
        }

        // Fallback: intentar inferir professional/client del usuario autenticado
        if (professional == null && client == null) {
            try {
                professional = professionalProfileService.findByUserAccount(userAccount);
            } catch (com.vinda.vinda.exception.EntityNotFoundException e) {
                professional = null;
            }
            if (professional == null) {
                try {
                    client = clientProfileService.findByUserAccount(userAccount);
                } catch (com.vinda.vinda.exception.EntityNotFoundException e) {
                    client = null;
                }
            }
        }
        
        AppointmentResponseDTO appointmentDTO = appointmentService.getAppointmentById(
                id, professional, client);
        
        return ResponseEntity.ok(appointmentDTO);
    }
    
    /**
     * Valida acceso directo (como cliente o profesional del turno).
     * V14: Helper method para validación granular.
     */
    private boolean validateDirectAccess(UserAccount userAccount, Appointment appointment) {
        // Obtener ClientProfile del usuario (si existe)
        ClientProfile userClientProfile = null;
        try {
            userClientProfile = clientProfileService.findByUserAccount(userAccount);
        } catch (com.vinda.vinda.exception.EntityNotFoundException e) {
            // Usuario no tiene ClientProfile, continuar
        }
        
        // Obtener ProfessionalProfile del usuario (si existe)
        ProfessionalProfile userProfessionalProfile = null;
        try {
            userProfessionalProfile = professionalProfileService.findByUserAccount(userAccount);
        } catch (com.vinda.vinda.exception.EntityNotFoundException e) {
            // Usuario no tiene ProfessionalProfile, continuar
        }
        
        // Verificar si es cliente del turno
        if (userClientProfile != null && appointment.getClient() != null) {
            if (appointment.getClient().getId().equals(userClientProfile.getId())) {
                return true;
            }
        }
        
        // Verificar si es profesional del turno
        if (userProfessionalProfile != null && appointment.getProfessional() != null) {
            if (appointment.getProfessional().getId().equals(userProfessionalProfile.getId())) {
                return true;
            }
        }
        
        return false;
    }
}
