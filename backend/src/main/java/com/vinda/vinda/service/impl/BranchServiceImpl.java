package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.InvalidEntityException;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalRoomAssignment;
import com.vinda.vinda.model.entity.Room;
import com.vinda.vinda.model.enums.EntitlementType;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.BranchRepository;
import com.vinda.vinda.repository.ProfessionalRoomAssignmentRepository;
import com.vinda.vinda.repository.RoomRepository;
import com.vinda.vinda.service.BranchService;
import com.vinda.vinda.service.EntitlementService;
import com.vinda.vinda.service.RoomService;
import com.vinda.vinda.utils.InputSanitizer;
import com.vinda.vinda.utils.LLMInputSanitizer;
import com.vinda.vinda.utils.MeetingUrlValidator;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Implementación del servicio para gestionar sucursales.
 * 
 * Aplica Single Responsibility Principle - solo maneja lógica de sucursales.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BranchServiceImpl implements BranchService {

    private final BranchRepository branchRepository;
    private final RoomRepository roomRepository;
    private final AppointmentRepository appointmentRepository;
    private final ProfessionalRoomAssignmentRepository assignmentRepository;
    private final EntityManager entityManager;
    private final RoomService roomService;
    // Pricing V4 D6.1 (2026-04-28) — gate de capacidad por plan: MAX_SUCURSALES
    // antes de crear. Sin esto, owner ESENCIAL crea infinitas sucursales (revenue leak).
    private final EntitlementService entitlementService;

    @Override
    @Transactional
    public Branch create(Company company, String name, String address, String phone, Boolean isVirtual, String timezone) {
        // Pricing V4 D6.1 (2026-04-28) — Gate ANTES de tocar inputs/persistencia.
        // ESENCIAL/ASISTENTE = 1 sucursal, SECRETARIA = 3, OFICINA = ilimitado.
        // Lanza BadRequestException con mensaje en español listo-para-UI si excede.
        entitlementService.enforce(company, EntitlementType.ADD_BRANCH);

        // Sanitize free-text fields to prevent Stored XSS
        name = InputSanitizer.sanitize(name);
        address = InputSanitizer.sanitize(address);
        phone = InputSanitizer.sanitizePhone(phone);
        // 2026-05-14 fix auditoría GAP-3 MEDIA: defensa en profundidad consistente con ServiceServiceImpl.
        // Guard explícito para preservar null semántico: InputSanitizer.sanitize/sanitizePhone ya devuelven null si input era null.
        // LLMInputSanitizer convierte null → "" — no queremos cambiar la semántica de columnas opcionales.
        if (name    != null) name    = LLMInputSanitizer.sanitizeForPrompt(name);
        if (address != null) address = LLMInputSanitizer.sanitizeForPrompt(address);
        if (phone   != null) phone   = LLMInputSanitizer.sanitizeForPrompt(phone);

        log.debug("Creating branch with name: {} for company: {}", name, company.getName());

        // Validar nombre único por tipo (2026-05-15): sala virtual no puede coincidir con otra
        // virtual; sala física con otra física. 0L = excluir nada (nueva branch, sin id aún).
        boolean virtualFlag = isVirtual != null ? isVirtual : false;
        if (name != null && !name.isBlank()) {
            validateBranchNameUnique(company, name.trim(), virtualFlag, 0L);
        }

        Branch branch = Branch.builder()
                .company(company)
                .name(name)
                .address(address)
                .phone(phone)
                .isVirtual(virtualFlag)
                .timezone(timezone != null ? timezone : "America/Argentina/Buenos_Aires")
                .isActive(true)
                .build();

        branch = branchRepository.save(branch);
        log.info("Branch created with id: {} and name: {}", branch.getId(), branch.getName());

        // ✅ Crear automáticamente una sala para la sucursal
        Room defaultRoom = roomService.create(
                branch,
                "Sala Principal",
                "Sala principal de la sucursal " + branch.getName(),
                1, // capacidad por defecto
                null // equipment
        );
        log.info("Default room created with id: {} and name: {} for branch {}", 
                defaultRoom.getId(), defaultRoom.getName(), branch.getId());

        return branch;
    }

    /**
     * Bug fix 2026-05-17 (incidente CEO crear sala virtual 500 persistente):
     * crea la sucursal Y valida meetingUrl Y setea TODOS los campos de ubicación
     * dentro de UNA SOLA transacción. Si cualquier validación post-create falla
     * (URL inválida, link duplicado), el rollback automático borra la branch +
     * room huérfanas — evita que el siguiente intento choque con unique-by-name.
     *
     * Ordering constraint: el gate de capacidad debe ir PRIMERO (revenue leak si no),
     * después validación de nombre, después validación + uniqueness de meetingUrl,
     * después persistencia, después seed de Sala default.
     */
    @Override
    @Transactional
    public Branch createWithLocation(Company company, String name, String address,
                                     String country, String state, String city,
                                     String phone, Boolean isVirtual, String timezone,
                                     String meetingUrl) {
        // Gate plan-capacity ANTES de cualquier cosa (Pricing V4 D6.1).
        entitlementService.enforce(company, EntitlementType.ADD_BRANCH);

        // Sanitización de inputs de texto libre (defensa Stored XSS).
        name = InputSanitizer.sanitize(name);
        address = InputSanitizer.sanitize(address);
        phone = InputSanitizer.sanitizePhone(phone);
        if (name    != null) name    = LLMInputSanitizer.sanitizeForPrompt(name);
        if (address != null) address = LLMInputSanitizer.sanitizeForPrompt(address);
        if (phone   != null) phone   = LLMInputSanitizer.sanitizeForPrompt(phone);

        boolean virtualFlag = isVirtual != null ? isVirtual : false;

        log.info("[createWithLocation] company={} name={} isVirtual={} hasMeetingUrl={}",
                company.getId(), name, virtualFlag,
                meetingUrl != null && !meetingUrl.isBlank());

        // Validación 1: nombre único por tipo (incluye exclusión id=0 para creación).
        if (name != null && !name.isBlank()) {
            validateBranchNameUnique(company, name.trim(), virtualFlag, 0L);
        }

        // Validación 2: meetingUrl whitelist + unicidad (solo si isVirtual=true).
        // Se hace ANTES del save para que cualquier rechazo no deje branch huérfana.
        String normalizedMeetingUrl = null;
        if (virtualFlag && meetingUrl != null && !meetingUrl.isBlank()) {
            String trimmed = meetingUrl.trim();
            MeetingUrlValidator.isValid(trimmed);  // throws IllegalArgumentException si rechaza
            validateMeetingUrlUnique(company, trimmed, 0L);  // throws si dup
            normalizedMeetingUrl = trimmed;
        }

        // Invariante de dominio: virtual NO puede tener address. Normalizamos "" → null
        // antes del @PrePersist (hipótesis #10 del análisis adversarial — Jackson puede
        // mandar "" en lugar de null desde frontends viejos).
        String effectiveAddress = virtualFlag ? null
                : (address != null && address.isBlank() ? null : address);

        Branch branch = Branch.builder()
                .company(company)
                .name(name)
                .address(effectiveAddress)
                .country(country != null && country.isBlank() ? null : country)
                .state(state != null && state.isBlank() ? null : state)
                .city(city != null && city.isBlank() ? null : city)
                .phone(phone)
                .isVirtual(virtualFlag)
                .meetingUrl(normalizedMeetingUrl)
                .timezone(timezone != null ? timezone : "America/Argentina/Buenos_Aires")
                .isActive(true)
                .build();

        branch = branchRepository.save(branch);
        log.info("[createWithLocation] persisted id={} for company={}", branch.getId(), company.getId());

        // Seed Sala Principal — mismo comportamiento que create() legacy.
        // Si esto falla, el rollback transaccional borra el branch también.
        Room defaultRoom = roomService.create(
                branch,
                "Sala Principal",
                "Sala principal de la sucursal " + branch.getName(),
                1,
                null
        );
        log.info("[createWithLocation] seeded room id={} for branch {}", defaultRoom.getId(), branch.getId());

        return branch;
    }

    @Override
    @Transactional(readOnly = true)
    public Branch findById(Long id) {
        Branch branch = branchRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Branch", id));
        // Nota: No validamos isActive aquí porque algunos casos necesitan acceder a branches inactivas
        // (ej: desactivar, validar antes de eliminar, etc.)
        return branch;
    }
    
    /**
     * Encuentra una sucursal activa por ID.
     * Lanza excepción si no existe o está inactiva.
     */
    @Override
    @Transactional(readOnly = true)
    public Branch findActiveById(Long id) {
        Branch branch = branchRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Branch", id));
        if (!Boolean.TRUE.equals(branch.getIsActive())) {
            throw new EntityNotFoundException("Branch", id);
        }
        return branch;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Branch> findByCompany(Company company) {
        log.debug("Finding branches for company: {}", company.getName());
        return branchRepository.findByCompany(company);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Branch> findActiveByCompany(Company company) {
        log.debug("Finding active branches for company: {}", company.getName());
        List<Branch> branches = branchRepository.findByCompanyAndIsActiveTrue(company);
        log.info("Found {} active branches for company {} (ID: {})", branches.size(), company.getName(), company.getId());
        // ✅ Validación adicional: filtrar por si acaso alguna tiene isActive=false
        List<Branch> filtered = branches.stream()
                .filter(b -> Boolean.TRUE.equals(b.getIsActive()))
                .toList();
        if (filtered.size() != branches.size()) {
            log.warn("[WARN] Some branches had isActive=false but were returned by repository! Filtered {} from {}",
                    filtered.size(), branches.size());
        }
        return filtered;
    }

    @Override
    @Transactional
    public Branch update(Long branchId, String name, String address, String phone, Boolean isVirtual, String timezone) {
        log.debug("Updating branch id: {}", branchId);

        Branch branch = findById(branchId);

        if (name != null) {
            // 2026-05-14 fix auditoría GAP-3 MEDIA: defensa en profundidad consistente con ServiceServiceImpl.
            String sanitizedName = LLMInputSanitizer.sanitizeForPrompt(InputSanitizer.sanitize(name));
            // Validar nombre único por tipo al actualizar (2026-05-15).
            // El tipo efectivo después del update es: si isVirtual viene en el request, usar el nuevo valor;
            // sino, conservar el tipo actual del branch. Así validamos contra el tipo que quedará guardado.
            boolean effectiveIsVirtual = isVirtual != null ? isVirtual : Boolean.TRUE.equals(branch.getIsVirtual());
            if (sanitizedName != null && !sanitizedName.isBlank()
                    && !sanitizedName.trim().equals(branch.getName())) {
                // Solo validar si el nombre cambió efectivamente para no rechazar el update sin cambios.
                validateBranchNameUnique(branch.getCompany(), sanitizedName.trim(), effectiveIsVirtual, branchId);
            }
            branch.setName(sanitizedName);
        }
        if (address != null) {
            branch.setAddress(LLMInputSanitizer.sanitizeForPrompt(InputSanitizer.sanitize(address)));
        }
        if (phone != null) {
            branch.setPhone(LLMInputSanitizer.sanitizeForPrompt(InputSanitizer.sanitizePhone(phone)));
        }
        if (isVirtual != null) {
            branch.setIsVirtual(isVirtual);
        }
        if (timezone != null) {
            branch.setTimezone(timezone);
        }

        branch = branchRepository.save(branch);
        log.info("Branch updated with id: {}", branch.getId());

        return branch;
    }

    @Override
    @Transactional
    public Branch save(Branch branch) {
        log.debug("Saving branch id: {}", branch.getId());
        branch = branchRepository.save(branch);
        log.info("Branch saved with id: {}", branch.getId());
        return branch;
    }

    @Override
    @Transactional
    public void deactivate(Long branchId) {
        log.debug("Deactivating branch id: {}", branchId);

        Branch branch = findById(branchId);
        
        // Validar que ninguna sala tenga turnos guardados
        long bookedCount = appointmentRepository.countBookedAppointmentsByBranchId(branchId);
        if (bookedCount > 0) {
            throw new InvalidEntityException("Branch", 
                String.format("No se puede eliminar la sucursal porque tiene %d turno(s) guardado(s) en sus salas. " +
                             "Debe cancelar o completar todos los turnos antes de eliminar la sucursal.", bookedCount));
        }
        
        // C-02: Soft-delete AVAILABLE appointments instead of hard delete.
        // Soft delete preserves referential integrity with linked records
        // (AppointmentRating, AppointmentReminderSent, CreditTransaction).
        // Native UPDATE bypasses @SQLRestriction so it finds all active rows.
        appointmentRepository.softDeleteAvailableByBranchId(branchId, branch.getCompany().getId());
        entityManager.flush(); // ✅ Flush inmediato para asegurar que se apliquen los cambios
        entityManager.clear(); // ✅ Limpiar cache de Hibernate para forzar recarga desde BD
        log.info("Soft-deleted available appointments for branch {}", branchId);
        
        // Desasignar todos los profesionales de todas las salas de la sucursal
        List<ProfessionalRoomAssignment> assignments = assignmentRepository.findActiveByBranchId(branchId);
        for (ProfessionalRoomAssignment assignment : assignments) {
            assignment.setIsActive(false);
            log.debug("Deactivating assignment id: {} for branch {}", assignment.getId(), branchId);
        }
        assignmentRepository.saveAll(assignments);
        entityManager.flush(); // ✅ Flush inmediato
        entityManager.clear(); // ✅ Limpiar cache de Hibernate
        log.info("Deactivated {} professional assignments for branch {}", assignments.size(), branchId);
        
        // Obtener todas las salas activas de la sucursal (para desactivarlas)
        List<Room> rooms = roomRepository.findByBranchAndIsActiveTrue(branch);
        
        // Desactivar todas las salas de la sucursal
        for (Room room : rooms) {
            room.setIsActive(false);
            log.debug("Deactivating room id: {} for branch {}", room.getId(), branchId);
        }
        roomRepository.saveAll(rooms);
        entityManager.flush(); // ✅ Flush inmediato
        entityManager.clear(); // ✅ Limpiar cache de Hibernate
        log.info("Deactivated {} rooms for branch {}", rooms.size(), branchId);
        
        // Desactivar la sucursal (al final, después de eliminar appointments y salas)
        branch.setIsActive(false);
        branch = branchRepository.save(branch);
        entityManager.flush(); // ✅ Forzar flush para asegurar que se persista inmediatamente
        entityManager.clear(); // ✅ Limpiar cache de Hibernate para forzar recarga desde BD
        
        // ✅ Verificación post-guardado
        Branch verifyBranch = branchRepository.findById(branchId).orElse(null);
        if (verifyBranch != null && Boolean.TRUE.equals(verifyBranch.getIsActive())) {
            log.error("[ERROR] CRITICAL: Branch {} still has isActive=true after deactivation!", branchId);
            throw new RuntimeException("Failed to deactivate branch: isActive was not persisted correctly");
        }
        
        log.info("[OK] Branch deactivated with id: {} (isActive={}) (soft-deleted available appointments, deactivated {} assignments, deactivated {} rooms)",
                 branchId, branch.getIsActive(), assignments.size(), rooms.size());
    }

    @Override
    @Transactional
    public void activate(Long branchId) {
        log.debug("Activating branch id: {}", branchId);

        Branch branch = findById(branchId);
        branch.setIsActive(true);
        branchRepository.save(branch);

        log.info("Branch activated with id: {}", branchId);
    }

    /**
     * Valida unicidad de meetingUrl dentro de la empresa (Q3.1=A, CEO 2026-05-15).
     * En creación: excludeBranchId=0L (ningún branch tiene id=0 en auto-increment MySQL).
     * En edición: excludeBranchId=branchId del branch que se está editando, para no rechazar
     * el caso en que el dueño guarda sin cambiar el link (el mismo branch no compite consigo).
     *
     * Multi-tenant R-04: la query filtra por company.id — link puede repetirse entre empresas distintas.
     */
    @Override
    @Transactional(readOnly = true)
    public void validateMeetingUrlUnique(Company company, String meetingUrl, Long excludeBranchId) {
        branchRepository.findFirstByCompanyIdAndMeetingUrlAndIdNot(
                company.getId(), meetingUrl, excludeBranchId
        ).ifPresent(existing -> {
            throw new IllegalArgumentException(
                    "Ya existe una sala con ese link en tu empresa. Usá un link distinto.");
        });
    }

    /**
     * Valida unicidad de nombre de branch dentro de la empresa por tipo (2026-05-15).
     * CEO rule: sala virtual no puede coincidir con otra virtual; sala física con otra física.
     * Virtuales y físicas sí pueden compartir nombre (namespaces distintos por isVirtual).
     *
     * En creación: excludeBranchId=0L. En edición: excludeBranchId=branchId del branch editado,
     * para que el update no rechace su propio nombre existente.
     *
     * Multi-tenant R-04: la query filtra por company (objeto — JPA hace el join por company_id).
     */
    @Override
    @Transactional(readOnly = true)
    public void validateBranchNameUnique(Company company, String name, boolean isVirtual, Long excludeBranchId) {
        boolean exists = branchRepository.existsByCompanyAndNameAndIsVirtualAndIdNot(
                company, name, isVirtual, excludeBranchId);
        if (exists) {
            String tipo = isVirtual ? "virtual" : "física";
            throw new IllegalArgumentException(
                    "Ya existe una sala " + tipo + " con el nombre '" + name + "' en tu empresa. "
                    + "Usá un nombre distinto.");
        }
    }
}

