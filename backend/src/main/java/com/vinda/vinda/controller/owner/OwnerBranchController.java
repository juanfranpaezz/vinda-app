package com.vinda.vinda.controller.owner;

import com.vinda.vinda.model.dto.company.BranchPublicDTO;
import com.vinda.vinda.model.dto.company.RoomPublicDTO;
import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.Room;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.multitenancy.TenantFilterManager;
import com.vinda.vinda.service.AccessControlService;
import com.vinda.vinda.service.BranchService;
import com.vinda.vinda.service.CompanyService;
import com.vinda.vinda.service.RoomService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.utils.MeetingUrlValidator;
import com.vinda.vinda.utils.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import com.vinda.vinda.config.SecurityRoles;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Controlador REST para gestión de sucursales por parte de Owners.
 * 
 * Endpoints:
 * - GET /api/owner/branches - Listar sucursales del owner
 * - POST /api/owner/branches - Crear sucursal
 * - PUT /api/owner/branches/{id} - Actualizar sucursal
 * - DELETE /api/owner/branches/{id} - Desactivar sucursal
 */
@Slf4j
@RestController
@RequestMapping("/api/owner/branches")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
public class OwnerBranchController {

    private final BranchService branchService;
    private final CompanyService companyService;
    private final RoomService roomService;
    private final UserAccountService userAccountService;
    private final AccessControlService accessControlService;
    private final SecurityUtils securityUtils;
    private final TenantFilterManager tenantFilterManager;

    /**
     * Obtiene lista de sucursales del owner o supervisor.
     * Incluye las salas de cada sucursal.
     */
    @PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
    @GetMapping
    public ResponseEntity<List<BranchPublicDTO>> getBranches() {
        log.info("Getting branches for owner");
        
        try {
            // Obtener usuario autenticado
            Long userId = securityUtils.getCurrentUserId();
            if (userId == null) {
                log.warn("No authenticated user");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
            }

            UserAccount userAccount = userAccountService.findById(userId);
            
            // Obtener la empresa del usuario: OWNER primero, luego SUPERVISOR
            Company company = accessControlService.getFirstCompanyWithRole(userAccount,
                    com.vinda.vinda.model.enums.UserRole.OWNER);
            if (company == null) {
                company = accessControlService.getFirstCompanyWithRole(userAccount,
                        com.vinda.vinda.model.enums.UserRole.SUPERVISOR);
            }
            
            if (company == null) {
                log.warn("User {} has no company with OWNER or SUPERVISOR role", userId);
                return ResponseEntity.ok(List.of());
            }
            tenantFilterManager.enableFilter(company.getId());
            
            // Obtener solo sucursales activas de la empresa
            List<Branch> branches = branchService.findActiveByCompany(company);
            log.info("Retrieved {} active branches for company {}", branches.size(), company.getId());
            
            // Convertir a DTO con salas
            List<BranchPublicDTO> branchDTOs = branches.stream()
                    .filter(branch -> {
                        // ✅ Filtro adicional de seguridad
                        boolean isActive = Boolean.TRUE.equals(branch.getIsActive());
                        if (!isActive) {
                            log.warn("[WARN] Branch {} has isActive=false but was returned by findActiveByCompany", branch.getId());
                        }
                        return isActive;
                    })
                    .map(branch -> {
                        // Obtener solo salas activas de la sucursal
                        List<Room> rooms = roomService.findActiveByBranch(branch);
                        List<RoomPublicDTO> roomDTOs = rooms.stream()
                                .filter(room -> Boolean.TRUE.equals(room.getIsActive())) // ✅ Filtro adicional
                                .map(room -> RoomPublicDTO.builder()
                                        .id(room.getId())
                                        .name(room.getName())
                                        .description(room.getDescription())
                                        .capacity(room.getCapacity())
                                        .isActive(room.getIsActive())
                                        .build())
                                .collect(Collectors.toList());
                        
                        return BranchPublicDTO.builder()
                                .id(branch.getId())
                                .name(branch.getName())
                                .address(branch.getAddress())
                                .phone(branch.getPhone())
                                .isVirtual(branch.getIsVirtual())
                                .meetingUrl(branch.getMeetingUrl())
                                .timezone(branch.getTimezone())
                                .isActive(branch.getIsActive())
                                .rooms(roomDTOs)
                                .build();
                    })
                    .collect(Collectors.toList());
            
            log.info("Returning {} branch DTOs (after filtering)", branchDTOs.size());
            
            return ResponseEntity.ok(branchDTOs);
        } catch (Exception e) {
            log.error("Error getting branches", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    /**
     * Crea una nueva sucursal o sala virtual.
     *
     * Bug fix 2026-05-17 (incidente CEO crear sala virtual 500 persistente):
     * - El flujo anterior partía la creación entre dos transacciones (create + save).
     *   Si la validación de meetingUrl fallaba ENTRE las dos, quedaba branch huérfana
     *   que después bloqueaba reintentos por unicidad de nombre con 500 silencioso.
     * - El catch genérico (Exception e) → 500 atrapaba IllegalArgumentException antes
     *   que GlobalExceptionHandler la mapeara a 400 con mensaje user-friendly.
     *
     * Ahora: una sola transacción atómica + propagación de excepciones al handler global.
     */
    // Q-O3=C: SUPERVISOR tiene mismos permisos que OWNER para gestión de sucursales/salas (CEO 2026-05-22)
    @PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
    @PostMapping
    public ResponseEntity<?> createBranch(
            @Valid @RequestBody Map<String, Object> requestBody) {
        // Obtener usuario autenticado
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        UserAccount userAccount = userAccountService.findById(userId);

        // Q-O3=C: SUPERVISOR tiene mismos permisos que OWNER — buscar OWNER primero, luego SUPERVISOR
        Company company = accessControlService.getFirstCompanyWithRole(userAccount,
                com.vinda.vinda.model.enums.UserRole.OWNER);
        if (company == null) {
            company = accessControlService.getFirstCompanyWithRole(userAccount,
                    com.vinda.vinda.model.enums.UserRole.SUPERVISOR);
        }

        if (company == null) {
            log.warn("User {} has no company with OWNER or SUPERVISOR role", userId);
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }

        // Validar que tiene OWNER o SUPERVISOR en esta empresa + activar filtro multi-tenant
        accessControlService.validateAnyRoleInCompany(userAccount, company, com.vinda.vinda.model.enums.UserRole.OWNER, com.vinda.vinda.model.enums.UserRole.SUPERVISOR);
        tenantFilterManager.enableFilter(company.getId());

        // Extraer datos del request. Defensa: cast seguro contra NaN/tipos raros enviados
        // por el frontend (hipótesis #6 del análisis adversarial — los warnings "NaN" en
        // la consola del CEO sugieren campos numéricos mal serializados).
        String name = (String) requestBody.get("name");
        String address = (String) requestBody.get("address");
        String country = (String) requestBody.get("country");
        String state = (String) requestBody.get("state");
        String city = (String) requestBody.get("city");
        String phone = (String) requestBody.get("phone");
        Boolean isVirtual = safeCastBoolean(requestBody.get("isVirtual"));
        String timezone = (String) requestBody.get("timezone");
        String meetingUrl = (String) requestBody.get("meetingUrl");

        log.info("[createBranch] user={} company={} name={} isVirtual={}",
                userId, company.getId(), name, isVirtual);

        // Pre-validación controller (mensaje user-friendly antes de tocar service).
        if (name == null || name.isBlank()) {
            return ResponseEntity.badRequest().body(
                Map.of("error", "Solicitud inválida", "message", "El nombre de la sucursal es obligatorio"));
        }

        // Issue 2 (CEO 2026-05-14): meetingUrl OBLIGATORIO cuando la sucursal es virtual.
        if (Boolean.TRUE.equals(isVirtual) && (meetingUrl == null || meetingUrl.isBlank())) {
            return ResponseEntity.badRequest().body(
                Map.of("error", "Solicitud inválida",
                       "message", "El link de la sala es obligatorio para salas virtuales (Zoom, Meet, Teams)"));
        }

        // Crear sucursal ATÓMICAMENTE — una sola transacción.
        // Si meetingUrl es inválida o duplicada, el rollback evita branches huérfanas
        // que bloqueen reintentos. IllegalArgumentException propaga a
        // GlobalExceptionHandler → 400 con mensaje user-friendly en español.
        // NO atrapamos Exception genérica acá — eso ocultaba bugs reales como 500 (R-46).
        Branch branch = branchService.createWithLocation(
                company, name.trim(), address,
                country, state, city, phone,
                isVirtual, timezone, meetingUrl);

        // Convertir a DTO
        BranchPublicDTO branchDTO = BranchPublicDTO.builder()
                .id(branch.getId())
                .name(branch.getName())
                .address(branch.getAddress())
                .country(branch.getCountry())
                .state(branch.getState())
                .city(branch.getCity())
                .phone(branch.getPhone())
                .isVirtual(branch.getIsVirtual())
                .meetingUrl(branch.getMeetingUrl())
                .timezone(branch.getTimezone())
                .isActive(branch.getIsActive())
                .rooms(List.of())
                .build();

        log.info("[createBranch] success id={} for company={}", branch.getId(), company.getId());
        return ResponseEntity.status(HttpStatus.CREATED).body(branchDTO);
    }

    /**
     * Defensa contra payload Jackson con NaN/null/string para Boolean.
     * Si el frontend manda 'true'/'false' como string → convierte; si NaN/null → null
     * (luego se trata como false por defecto en el service). Evita ClassCastException
     * que terminaría como 500 silencioso bajo el catch genérico (ahora removido).
     */
    private Boolean safeCastBoolean(Object value) {
        if (value == null) return null;
        if (value instanceof Boolean b) return b;
        if (value instanceof String s) {
            if ("true".equalsIgnoreCase(s)) return Boolean.TRUE;
            if ("false".equalsIgnoreCase(s)) return Boolean.FALSE;
        }
        return null;
    }

    /**
     * Actualiza una sucursal existente.
     * 
     * @param id ID de la sucursal
     * @param requestBody Datos actualizados
     * @return Sucursal actualizada
     */
    @PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
    @PutMapping("/{id}")
    public ResponseEntity<?> updateBranch(
            @PathVariable Long id,
            @Valid @RequestBody Map<String, Object> requestBody) {
        log.info("Updating branch id: {}", id);
        
        try {
            // Obtener usuario autenticado
            Long userId = securityUtils.getCurrentUserId();
            if (userId == null) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
            }

            UserAccount userAccount = userAccountService.findById(userId);
            
            // Obtener sucursal y validar ownership
            Branch branch = branchService.findById(id);
            // Q-O3=C: SUPERVISOR tiene mismos permisos que OWNER en gestión de sucursales/salas
            accessControlService.validateAnyRoleInCompany(userAccount, branch.getCompany(), com.vinda.vinda.model.enums.UserRole.OWNER, com.vinda.vinda.model.enums.UserRole.SUPERVISOR);
            tenantFilterManager.enableFilter(branch.getCompany().getId());
            
            // ✅ Validar que la sucursal esté activa (para editar)
            if (!Boolean.TRUE.equals(branch.getIsActive())) {
                String entityType = Boolean.TRUE.equals(branch.getIsVirtual()) ? "sala" : "sucursal";
                String msg = "No se puede editar una " + entityType + " que ya fue eliminada.";
                return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                        .body(Map.of("error", msg, "message", msg));
            }
            
            // Extraer datos del request
            String name = (String) requestBody.get("name");
            String address = (String) requestBody.get("address");
            String country = (String) requestBody.get("country");
            String state = (String) requestBody.get("state");
            String city = (String) requestBody.get("city");
            String phone = (String) requestBody.get("phone");
            Boolean isVirtual = (Boolean) requestBody.get("isVirtual");
            String timezone = (String) requestBody.get("timezone");
            // meetingUrl: el frontend lo envía en edición de sala virtual; null/ausente = sin cambio
            String meetingUrl = (String) requestBody.get("meetingUrl");

            // Defensa en profundidad (espejo de la validación en CREATE línea 192):
            // meetingUrl OBLIGATORIO cuando la sucursal es virtual — rechazar en backend también
            // aunque el frontend ya valide, por si el campo llega vacío desde cualquier cliente.
            Boolean effectiveIsVirtualForValidation = isVirtual != null ? isVirtual : branch.getIsVirtual();
            if (Boolean.TRUE.equals(effectiveIsVirtualForValidation)) {
                String incomingMeetingUrl = (String) requestBody.get("meetingUrl");
                if (incomingMeetingUrl == null || incomingMeetingUrl.isBlank()) {
                    return ResponseEntity.badRequest().body(
                        Map.of("error", "Solicitud inválida",
                               "message", "El link de la sala es obligatorio para salas virtuales (Zoom, Meet, Teams)"));
                }
            }

            // Actualizar sucursal
            branch = branchService.update(id, name, address, phone, isVirtual, timezone);

            // Actualizar campos de ubicación si se proporcionaron
            if (country != null) branch.setCountry(country);
            if (state != null) branch.setState(state);
            if (city != null) branch.setCity(city);
            // meetingUrl: actualizar solo cuando la sucursal es virtual. Si el request incluye el campo
            // lo seteamos (incluyendo null para borrar); si no viene en el request, no lo tocamos.
            // PENTEST-OFF-04: validar lista blanca antes de persistir — previene XSS/SSRF/phishing.
            if (requestBody.containsKey("meetingUrl")) {
                Boolean effectiveIsVirtual = isVirtual != null ? isVirtual : branch.getIsVirtual();
                if (Boolean.TRUE.equals(effectiveIsVirtual)) {
                    if (meetingUrl != null && !meetingUrl.isBlank()) {
                        try {
                            MeetingUrlValidator.isValid(meetingUrl.trim());
                        } catch (IllegalArgumentException e) {
                            return ResponseEntity.badRequest().body(
                                Map.of("error", "URL inválida", "message", e.getMessage()));
                        }
                        // Q3.1=A (CEO 2026-05-15): unicidad meetingUrl por empresa en edición.
                        // Excluir el propio branch para que el dueño pueda guardar sin cambiar el link.
                        try {
                            branchService.validateMeetingUrlUnique(branch.getCompany(), meetingUrl.trim(), id);
                        } catch (IllegalArgumentException e) {
                            return ResponseEntity.badRequest().body(
                                Map.of("error", "Link duplicado", "message", e.getMessage()));
                        }
                        branch.setMeetingUrl(meetingUrl.trim());
                    } else {
                        branch.setMeetingUrl(null);
                    }
                } else {
                    // Sucursal convertida a presencial: limpiar meetingUrl
                    branch.setMeetingUrl(null);
                }
            }
            branch = branchService.save(branch);

            // Convertir a DTO (solo salas activas)
            List<Room> rooms = roomService.findActiveByBranch(branch);
            List<RoomPublicDTO> roomDTOs = rooms.stream()
                    .map(room -> RoomPublicDTO.builder()
                            .id(room.getId())
                            .name(room.getName())
                            .description(room.getDescription())
                            .capacity(room.getCapacity())
                            .isActive(room.getIsActive())
                            .build())
                    .collect(Collectors.toList());

            BranchPublicDTO branchDTO = BranchPublicDTO.builder()
                    .id(branch.getId())
                    .name(branch.getName())
                    .address(branch.getAddress())
                    .country(branch.getCountry())
                    .state(branch.getState())
                    .city(branch.getCity())
                    .phone(branch.getPhone())
                    .isVirtual(branch.getIsVirtual())
                    .meetingUrl(branch.getMeetingUrl())
                    .timezone(branch.getTimezone())
                    .isActive(branch.getIsActive())
                    .rooms(roomDTOs)
                    .build();

            return ResponseEntity.ok(branchDTO);
        } catch (com.vinda.vinda.exception.EntityNotFoundException |
                 com.vinda.vinda.exception.NotFoundException e) {
            log.warn("Branch {} not found for update", id);
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "Sucursal no encontrada.", "message", "Sucursal no encontrada."));
        } catch (com.vinda.vinda.exception.UnauthorizedException |
                 org.springframework.security.access.AccessDeniedException e) {
            log.warn("Access denied updating branch {}: {}", id, e.getMessage());
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "No tenés permisos para editar esta sucursal.", "message", "No tenés permisos para editar esta sucursal."));
        } catch (com.vinda.vinda.exception.InvalidEntityException e) {
            // Strip del prefix técnico "EntityName: " — mismo patrón que deleteBranch/deleteRoom.
            log.warn("Invalid entity updating branch {}: {}", id, e.getMessage());
            String friendlyMsg = stripEntityPrefix(e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("error", "Datos inválidos", "message", friendlyMsg));
        } catch (Exception e) {
            // Bug fix 2026-05-17: el catch genérico anterior retornaba 500 sin body, ocultando
            // IllegalArgumentException (link inválido, nombre duplicado) que debería ser 400 user-facing.
            // Ahora: propagar al GlobalExceptionHandler relanzando, para que el handler lo convierta
            // en el ApiError correcto con mensaje criollo específico.
            // Únicamente en casos NO controlados arriba (excepción inesperada de infra).
            log.error("Unexpected error updating branch {}: {}", id, e.getMessage(), e);
            throw e;
        }
    }

    /**
     * Desactiva una sucursal (soft delete).
     * Valida que ninguna de sus salas tenga turnos guardados.
     * Elimina automáticamente todas las salas, horarios disponibles y desasigna profesionales.
     * 
     * @param id ID de la sucursal
     * @return 204 No Content o 400 Bad Request si hay turnos guardados
     */
    @PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteBranch(@PathVariable Long id) {
        log.info("Deleting branch id: {}", id);
        
        try {
            // Obtener usuario autenticado
            Long userId = securityUtils.getCurrentUserId();
            if (userId == null) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
            }

            UserAccount userAccount = userAccountService.findById(userId);
            
            // Obtener sucursal y validar ownership
            Branch branch = branchService.findById(id);
            // Q-O3=C: SUPERVISOR tiene mismos permisos que OWNER en gestión de sucursales/salas
            accessControlService.validateAnyRoleInCompany(userAccount, branch.getCompany(), com.vinda.vinda.model.enums.UserRole.OWNER, com.vinda.vinda.model.enums.UserRole.SUPERVISOR);
            tenantFilterManager.enableFilter(branch.getCompany().getId());
            
            // Desactivar sucursal (con validaciones y eliminación en cascada)
            branchService.deactivate(id);
            
            return ResponseEntity.noContent().build();
        } catch (com.vinda.vinda.exception.EntityNotFoundException |
                 com.vinda.vinda.exception.NotFoundException e) {
            log.warn("Branch {} not found for delete", id);
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "Sucursal no encontrada."));
        } catch (com.vinda.vinda.exception.UnauthorizedException |
                 org.springframework.security.access.AccessDeniedException e) {
            log.warn("Access denied deleting branch {}: {}", id, e.getMessage());
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "No tenés permisos para eliminar esta sucursal."));
        } catch (com.vinda.vinda.exception.InvalidEntityException e) {
            // R-46: InvalidEntityException(entityName, reason) formatea el mensaje como "EntityName: reason".
            // Strip del prefix técnico antes de mostrarlo al owner — él no necesita saber el nombre Java de la entidad.
            // Se incluyen AMBOS campos (error + message) para que el frontend pueda leer cualquiera de los dos.
            log.warn("Cannot delete branch {}: {}", id, e.getMessage());
            String friendlyMsg = stripEntityPrefix(e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("error", friendlyMsg, "message", friendlyMsg));
        } catch (Exception e) {
            // Propagar al GlobalExceptionHandler en vez de enmascarar como 404 "Sucursal no encontrada".
            // El handler global produce un ApiError estructurado con el mensaje apropiado según el tipo real.
            log.error("Unexpected error deleting branch {}: {}", id, e.getMessage(), e);
            throw e;
        }
    }

    /**
     * Obtiene las salas de una sucursal.
     * Accesible para OWNER y SUPERVISOR.
     * 
     * @param branchId ID de la sucursal
     * @return Lista de salas
     */
    @PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
    @GetMapping("/{branchId}/rooms")
    public ResponseEntity<List<RoomPublicDTO>> getRooms(@PathVariable Long branchId) {
        log.info("Getting rooms for branch id: {}", branchId);
        
        try {
            // Obtener usuario autenticado
            Long userId = securityUtils.getCurrentUserId();
            if (userId == null) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
            }

            UserAccount userAccount = userAccountService.findById(userId);
            
            // Obtener sucursal y validar OWNER o SUPERVISOR
            Branch branch = branchService.findById(branchId);
            accessControlService.validateAnyRoleInCompany(userAccount, branch.getCompany(),
                    com.vinda.vinda.model.enums.UserRole.OWNER, com.vinda.vinda.model.enums.UserRole.SUPERVISOR);
            tenantFilterManager.enableFilter(branch.getCompany().getId());
            
            // Obtener solo salas activas de la sucursal
            List<Room> rooms = roomService.findActiveByBranch(branch);
            List<RoomPublicDTO> roomDTOs = rooms.stream()
                    .map(room -> RoomPublicDTO.builder()
                            .id(room.getId())
                            .name(room.getName())
                            .description(room.getDescription())
                            .capacity(room.getCapacity())
                            .isActive(room.getIsActive())
                            .build())
                    .collect(Collectors.toList());
            
            return ResponseEntity.ok(roomDTOs);
        } catch (com.vinda.vinda.exception.EntityNotFoundException |
                 com.vinda.vinda.exception.NotFoundException e) {
            log.warn("Branch {} not found for getRooms", branchId);
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(null);
        } catch (Exception e) {
            log.error("Error getting rooms for branch {}", branchId, e);
            throw e;
        }
    }

    /**
     * Crea una nueva sala en una sucursal.
     * 
     * @param branchId ID de la sucursal
     * @param requestBody Datos de la sala
     * @return Sala creada
     */
    // Q-O3=C: SUPERVISOR tiene mismos permisos que OWNER para gestión de sucursales/salas (CEO 2026-05-22)
    @PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
    @PostMapping("/{branchId}/rooms")
    public ResponseEntity<?> createRoom(
            @PathVariable Long branchId,
            @Valid @RequestBody Map<String, Object> requestBody) {
        log.info("Creating room for branch id: {}", branchId);
        
        try {
            // Obtener usuario autenticado
            Long userId = securityUtils.getCurrentUserId();
            if (userId == null) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
            }

            UserAccount userAccount = userAccountService.findById(userId);
            
            // Obtener sucursal y validar ownership
            Branch branch = branchService.findById(branchId);
            // Q-O3=C: SUPERVISOR tiene mismos permisos que OWNER en gestión de sucursales/salas
            accessControlService.validateAnyRoleInCompany(userAccount, branch.getCompany(), com.vinda.vinda.model.enums.UserRole.OWNER, com.vinda.vinda.model.enums.UserRole.SUPERVISOR);
            tenantFilterManager.enableFilter(branch.getCompany().getId());
            
            // Extraer datos del request
            String name = (String) requestBody.get("name");
            String description = (String) requestBody.get("description");
            Integer capacity = requestBody.get("capacity") != null 
                    ? ((Number) requestBody.get("capacity")).intValue() 
                    : null;
            
            // Crear sala (equipment null por ahora)
            Room room = roomService.create(branch, name, description, capacity, null);
            
            // Convertir a DTO
            RoomPublicDTO roomDTO = RoomPublicDTO.builder()
                    .id(room.getId())
                    .name(room.getName())
                    .description(room.getDescription())
                    .capacity(room.getCapacity())
                    .isActive(room.getIsActive())
                    .build();
            
            return ResponseEntity.status(HttpStatus.CREATED).body(roomDTO);
        } catch (com.vinda.vinda.exception.InvalidEntityException |
                 IllegalArgumentException e) {
            // Bug fix 2026-05-17: propagar mensajes de validación criollos al frontend
            // en vez de tragarse la excepción con un 500 sin body.
            log.warn("Validation error creating room in branch {}: {}", branchId, e.getMessage());
            return ResponseEntity.<Object>badRequest()
                    .body(Map.of("error", "Datos inválidos", "message",
                            e.getMessage() != null ? e.getMessage() : "Error al crear la sala"));
        } catch (Exception e) {
            log.error("Error creating room", e);
            throw e;
        }
    }

    /**
     * Actualiza una sala existente.
     * 
     * @param branchId ID de la sucursal
     * @param roomId ID de la sala
     * @param requestBody Datos actualizados
     * @return Sala actualizada
     */
    @PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
    @PutMapping("/{branchId}/rooms/{roomId}")
    public ResponseEntity<?> updateRoom(
            @PathVariable Long branchId,
            @PathVariable Long roomId,
            @Valid @RequestBody Map<String, Object> requestBody) {
        log.info("Updating room id: {} for branch id: {}", roomId, branchId);
        
        try {
            // Obtener usuario autenticado
            Long userId = securityUtils.getCurrentUserId();
            if (userId == null) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
            }

            UserAccount userAccount = userAccountService.findById(userId);
            
            // Obtener sucursal y validar ownership
            Branch branch = branchService.findActiveById(branchId);
            // Q-O3=C: SUPERVISOR tiene mismos permisos que OWNER en gestión de sucursales/salas
            accessControlService.validateAnyRoleInCompany(userAccount, branch.getCompany(), com.vinda.vinda.model.enums.UserRole.OWNER, com.vinda.vinda.model.enums.UserRole.SUPERVISOR);
            tenantFilterManager.enableFilter(branch.getCompany().getId());
            
            // Obtener sala y validar que pertenezca a la sucursal
            Room room = roomService.findById(roomId);
            if (!room.getBranch().getId().equals(branchId)) {
                return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                        .body(Map.of("error", "La sala no pertenece a esta sucursal.", "message", "La sala no pertenece a esta sucursal."));
            }

            // ✅ Validar que la sala esté activa (para editar)
            if (!Boolean.TRUE.equals(room.getIsActive())) {
                return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                        .body(Map.of("error", "No se puede editar una sala que ya fue eliminada.", "message", "No se puede editar una sala que ya fue eliminada."));
            }
            
            // Extraer datos del request
            String name = (String) requestBody.get("name");
            String description = (String) requestBody.get("description");
            Integer capacity = requestBody.get("capacity") != null 
                    ? ((Number) requestBody.get("capacity")).intValue() 
                    : null;
            
            // Actualizar sala
            Room updatedRoom = roomService.update(roomId, name, description, capacity, null);
            
            // Convertir a DTO
            RoomPublicDTO roomDTO = RoomPublicDTO.builder()
                    .id(updatedRoom.getId())
                    .name(updatedRoom.getName())
                    .description(updatedRoom.getDescription())
                    .capacity(updatedRoom.getCapacity())
                    .isActive(updatedRoom.getIsActive())
                    .build();
            
            return ResponseEntity.ok(roomDTO);
        } catch (com.vinda.vinda.exception.InvalidEntityException |
                 IllegalArgumentException e) {
            // Bug fix 2026-05-17: propagar mensajes de validación al frontend.
            log.warn("Validation error updating room {}: {}", roomId, e.getMessage());
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Datos inválidos", "message",
                            e.getMessage() != null ? e.getMessage() : "Error al actualizar la sala"));
        } catch (Exception e) {
            log.error("Error updating room", e);
            throw e;
        }
    }

    /**
     * Desactiva una sala (soft delete).
     * Valida que no tenga turnos guardados.
     * Elimina automáticamente todos los horarios disponibles y desasigna profesionales.
     * 
     * @param branchId ID de la sucursal
     * @param roomId ID de la sala
     * @return 204 No Content o 400 Bad Request si hay turnos guardados
     */
    @PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
    @DeleteMapping("/{branchId}/rooms/{roomId}")
    public ResponseEntity<?> deleteRoom(
            @PathVariable Long branchId,
            @PathVariable Long roomId) {
        log.info("Deleting room id: {} from branch id: {}", roomId, branchId);
        
        try {
            // Obtener usuario autenticado
            Long userId = securityUtils.getCurrentUserId();
            if (userId == null) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
            }

            UserAccount userAccount = userAccountService.findById(userId);
            
            // Obtener sucursal y validar ownership
            Branch branch = branchService.findById(branchId);
            // Q-O3=C: SUPERVISOR tiene mismos permisos que OWNER en gestión de sucursales/salas
            accessControlService.validateAnyRoleInCompany(userAccount, branch.getCompany(), com.vinda.vinda.model.enums.UserRole.OWNER, com.vinda.vinda.model.enums.UserRole.SUPERVISOR);
            tenantFilterManager.enableFilter(branch.getCompany().getId());
            
            // Validar que la sala pertenece a la sucursal
            Room room = roomService.findById(roomId);
            if (!room.getBranch().getId().equals(branchId)) {
                return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                        .body(Map.of("error", "La sala no pertenece a esta sucursal.", "message", "La sala no pertenece a esta sucursal."));
            }

            // ✅ Validar que la sala esté activa
            if (!Boolean.TRUE.equals(room.getIsActive())) {
                return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                        .body(Map.of("error", "Esta sala ya fue eliminada anteriormente.", "message", "Esta sala ya fue eliminada anteriormente."));
            }
            
            // Desactivar sala (con validaciones y eliminación en cascada)
            roomService.deactivate(roomId);
            
            return ResponseEntity.noContent().build();
        } catch (com.vinda.vinda.exception.InvalidEntityException e) {
            // Strip del prefix "EntityName: " — igual que deleteBranch.
            log.warn("Cannot delete room {}: {}", roomId, e.getMessage());
            String friendlyMsg = stripEntityPrefix(e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("error", friendlyMsg, "message", friendlyMsg));
        } catch (Exception e) {
            // Propagar al GlobalExceptionHandler (mismo patrón que deleteBranch) en vez de 500 sin body.
            log.error("Unexpected error deleting room {}: {}", roomId, e.getMessage(), e);
            throw e;
        }
    }

    /**
     * Strips the "EntityName: " prefix that {@link com.vinda.vinda.exception.InvalidEntityException}
     * adds when constructed as new InvalidEntityException(entityName, reason).
     *
     * R-46: This prefix is useful for logging/debugging but must never reach the owner's UI —
     * it exposes internal Java entity names ("Branch:", "Room:") which are developer jargon.
     *
     * @param raw the exception message (may be null or already without prefix)
     * @return the human-friendly message without the entity-name prefix
     */
    private String stripEntityPrefix(String raw) {
        if (raw == null) return "Error al procesar la solicitud.";
        // Pattern: "EntityName: reason" — take only the part after the first colon+space.
        int colonIdx = raw.indexOf(": ");
        if (colonIdx > 0 && colonIdx < 30) {
            // Only strip if the prefix is short (class names are never >30 chars).
            return raw.substring(colonIdx + 2);
        }
        return raw;
    }
}

