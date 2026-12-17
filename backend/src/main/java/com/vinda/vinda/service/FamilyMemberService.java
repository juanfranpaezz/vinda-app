package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.family.AcceptTutorRequestDTO;
import com.vinda.vinda.model.dto.family.CreateFamilyMemberRequestDTO;
import com.vinda.vinda.model.dto.family.FamilyMemberResponseDTO;
import com.vinda.vinda.model.dto.family.IncomingFamilyRequestDTO;
import com.vinda.vinda.model.dto.family.ModifyTutorAccessDTO;
import com.vinda.vinda.model.dto.family.UpdateFamilyMemberRequestDTO;
import com.vinda.vinda.model.entity.FamilyMember;
import com.vinda.vinda.model.entity.UserAccount;

import java.util.List;

/**
 * Servicio para gestión de familiares dependientes.
 *
 * @author VINDA Team
 * @since 2026-02-19 (V1.0 - #8 Hijos/Familiares)
 */
public interface FamilyMemberService {

    /**
     * Crea un familiar y lo asocia al tutor (con isPrimary=true).
     * Límite: máximo 10 familiares por tutor.
     */
    FamilyMemberResponseDTO createFamilyMember(CreateFamilyMemberRequestDTO request, UserAccount tutor);

    /**
     * Actualiza los datos de un familiar.
     * Solo puede hacerlo un tutor del familiar.
     */
    FamilyMemberResponseDTO updateFamilyMember(Long familyMemberId, UpdateFamilyMemberRequestDTO request, UserAccount tutor);

    /**
     * Elimina un familiar. Solo puede hacerlo un tutor.
     */
    void deleteFamilyMember(Long familyMemberId, UserAccount tutor);

    /**
     * Agrega un tutor secundario a un familiar existente.
     * Solo el tutor primario puede agregar otros tutores.
     */
    void addTutor(Long familyMemberId, Long tutorUserId, UserAccount currentUser);

    /**
     * Lista los familiares de un tutor.
     */
    List<FamilyMemberResponseDTO> getFamilyMembers(UserAccount tutor);

    /**
     * Verifica si un usuario es tutor activo (DIRECT o ACCEPTED) de un familiar.
     */
    boolean isTutor(UserAccount user, FamilyMember familyMember);

    /**
     * Verifica si el tutor tiene gestión completa sobre el familiar (isDependent=true).
     * Implica que puede reservar turnos y gestionar el calendario.
     */
    boolean isDependent(UserAccount tutor, FamilyMember familyMember);

    /**
     * Obtiene un familiar por ID.
     *
     * @throws jakarta.persistence.EntityNotFoundException si no existe
     */
    FamilyMember findById(Long familyMemberId);

    /**
     * Vincula un familiar con una cuenta de usuario (cuando el familiar se registra en VINDA).
     */
    void linkToUserAccount(Long familyMemberId, UserAccount user, UserAccount tutor);

    /**
     * Convierte una entidad a su DTO de respuesta (sin contexto de tutor).
     * isDependent y status serán null.
     */
    FamilyMemberResponseDTO toDTO(FamilyMember familyMember);

    /**
     * Convierte una entidad a su DTO incluyendo el contexto del vínculo tutor.
     * Incluye isDependent y status del vínculo específico.
     */
    FamilyMemberResponseDTO toDTO(FamilyMember familyMember,
                                   com.vinda.vinda.model.entity.FamilyMemberTutor tutorRelation);

    // ── Fase 3: Flujo de vinculación ─────────────────────────────────────────

    /**
     * Lista las solicitudes de tutela ENTRANTES para el usuario autenticado
     * (donde el usuario ES el familiar que alguien quiere registrar).
     *
     * Incluye PENDING, ACCEPTED, REJECTED y REVOKED (excluye DIRECT).
     */
    List<IncomingFamilyRequestDTO> getIncomingRequests(UserAccount linkedUser);

    /**
     * Cantidad de solicitudes PENDING pendientes de respuesta para el linked user.
     * Usado para mostrar el badge en la UI.
     */
    long getPendingRequestsCount(UserAccount linkedUser);

    /**
     * El familiar acepta la solicitud de tutela con las opciones de acceso elegidas.
     * Cambia status PENDING → ACCEPTED y notifica al tutor.
     *
     * Las opciones permiten:
     * - Aceptar con gestión completa (allowManagement=true, privateMode=false)
     * - Aceptar solo lectura (allowManagement=false, privateMode=false)
     * - Aceptar en modo privado (allowManagement=false, privateMode=true)
     *
     * @param tutorRelationId ID de la relación FamilyMemberTutor
     * @param linkedUser      Usuario que responde (el familiar)
     * @param options         Opciones de acceso otorgadas
     * @throws org.springframework.web.server.ResponseStatusException 404 si no existe,
     *         400 si no está en estado PENDING.
     */
    void acceptTutorRequest(Long tutorRelationId, UserAccount linkedUser, AcceptTutorRequestDTO options);

    /**
     * El familiar rechaza la solicitud de tutela.
     * Cambia status PENDING → REJECTED y notifica al tutor.
     *
     * @throws org.springframework.web.server.ResponseStatusException 404 si no existe,
     *         400 si no está en estado PENDING.
     */
    void rejectTutorRequest(Long tutorRelationId, UserAccount linkedUser);

    /**
     * El familiar modifica el nivel de acceso de un tutor en un vínculo ya ACCEPTED.
     * Permite cambiar isDependent y/o isPrivate sin revocar el vínculo.
     *
     * @param tutorRelationId ID de la relación FamilyMemberTutor
     * @param linkedUser      Usuario que modifica (el familiar)
     * @param dto             Campos a modificar (null = sin cambio)
     * @throws org.springframework.web.server.ResponseStatusException 404 si no existe,
     *         400 si el vínculo no está en estado ACCEPTED.
     */
    void modifyTutorAccess(Long tutorRelationId, UserAccount linkedUser, ModifyTutorAccessDTO dto);

    /**
     * El familiar revoca el acceso de un tutor previamente aceptado.
     * Cambia status ACCEPTED → REVOKED y notifica al tutor.
     *
     * @throws org.springframework.web.server.ResponseStatusException 404 si no existe,
     *         400 si no está en estado ACCEPTED.
     */
    void revokeAccess(Long tutorRelationId, UserAccount linkedUser);

    /**
     * Al registrarse una nueva cuenta VINDA, vincula automáticamente todos los
     * FamilyMember DIRECT cuyo email coincide con el nuevo usuario.
     * Cambia su estado a PENDING y envía notificación de solicitud de tutela.
     *
     * Se llama desde el flow de registro para detectar si algún tutor ya registró
     * al nuevo usuario como familiar antes de que tuviera cuenta.
     *
     * @param newUser La cuenta recién creada
     */
    void checkAndLinkNewAccount(UserAccount newUser);
}

