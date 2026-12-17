package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.ClientStrike;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.FamilyMember;
import com.vinda.vinda.model.entity.StrikePolicy;
import com.vinda.vinda.model.enums.PaymentMethod;

import com.vinda.vinda.model.dto.strike.ClientMyStrikeDTO;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Servicio para gestión de strikes (penalizaciones) de clientes.
 * 
 * Responsabilidades:
 * - Agregar strikes por cancelación tardía o no-show
 * - Verificar si cliente alcanzó límite de strikes
 * - Resetear strikes (manual o automático)
 * - Gestionar políticas de strikes por empresa
 * 
 * @author VINDA Team
 * @since 2026-01-13 (V1.0)
 */
public interface StrikeService {

    /**
     * Agrega un strike a un cliente en una empresa.
     *
     * @param client  Cliente
     * @param company Empresa
     * @param reason  Razón del strike
     * @return ClientStrike actualizado
     */
    ClientStrike addStrike(ClientProfile client, Company company, String reason);

    /**
     * Agrega un strike de inasistencia (NO_SHOW) al cliente.
     * Incrementa tanto strikeCount como noShowCount.
     *
     * @param client  Cliente
     * @param company Empresa
     * @param reason  Razón
     * @return ClientStrike actualizado
     */
    ClientStrike addNoShowStrike(ClientProfile client, Company company, String reason);

    /**
     * Agrega un strike de NO_SHOW al tutor, taggeado con el familiar causante.
     */
    ClientStrike addNoShowStrike(ClientProfile client, Company company, String reason, FamilyMember familyMember);

    /**
     * Revierte el último strike de NO_SHOW (cuando el owner/prof corrige un error).
     */
    void removeLastNoShowStrike(ClientProfile client, Company company);

    /**
     * Verifica si un cliente alcanzó el límite de strikes.
     * Según la política de la empresa.
     * 
     * @param client Cliente
     * @param company Empresa
     * @return TRUE si alcanzó el límite
     */
    boolean hasReachedStrikeLimit(ClientProfile client, Company company);

    /**
     * Obtiene el contador de strikes de un cliente en una empresa.
     * 
     * @param client Cliente
     * @param company Empresa
     * @return ClientStrike o crea uno nuevo con 0 strikes
     */
    ClientStrike getOrCreateClientStrike(ClientProfile client, Company company);

    /**
     * Resetea los strikes de un cliente manualmente.
     * 
     * @param client Cliente
     * @param company Empresa
     * @param reason Razón del reseteo
     */
    void resetStrikes(ClientProfile client, Company company, String reason);

    /**
     * Resetea automáticamente strikes según política.
     * Se ejecuta periódicamente (job programado).
     * 
     * @param company Empresa
     * @return Cantidad de clientes reseteados
     */
    int autoResetStrikes(Company company);

    /**
     * Lista las penalizaciones del cliente en todas las empresas (para que vea sus propios strikes).
     * Fase 4B: solo registros con strikeCount > 0.
     *
     * @param client Cliente autenticado
     * @return Lista de DTO con companyName, strikeCount, maxStrikes, resetAt
     */
    List<ClientMyStrikeDTO> getMyStrikes(ClientProfile client);

    /**
     * Lista clientes con strikes en una empresa.
     * 
     * @param company Empresa
     * @return Lista de ClientStrike con strikes > 0
     */
    List<ClientStrike> getClientsWithStrikes(Company company);

    /**
     * Lista clientes que alcanzaron el límite de strikes.
     * 
     * @param company Empresa
     * @return Lista de ClientStrike >= límite
     */
    List<ClientStrike> getClientsAtLimit(Company company);

    /**
     * Busca clientes con strikes por nombre.
     * 
     * @param company Empresa
     * @param clientName Nombre del cliente
     * @return Lista de ClientStrike
     */
    List<ClientStrike> searchClientsByName(Company company, String clientName);

    // === POLÍTICAS DE STRIKES ===

    /**
     * Obtiene la política de strikes de una empresa.
     * Crea una política por defecto si no existe.
     * 
     * @param company Empresa
     * @return StrikePolicy
     */
    StrikePolicy getOrCreatePolicy(Company company);

    /**
     * Finds the strike policy for a company without creating it if missing.
     * Returns empty if no policy exists yet.
     */
    java.util.Optional<StrikePolicy> findPolicyByCompany(Company company);

    /**
     * Actualiza la política unificada de turnos de una empresa.
     *
     * @param company                Empresa
     * @param maxStrikes             Máximo de strikes
     * @param minHoursBeforeCancel   Horas mínimas para cancelar sin strike
     * @param autoPendingApproval    Si turnos con strikes van a PENDING_APPROVAL
     * @param resetStrikesAfterDays  Días para reseteo automático (null = nunca)
     * @param useBusinessDays        Si el plazo se mide en días hábiles de la empresa
     * @param timezone               Timezone de la empresa (ej: "America/Argentina/Buenos_Aires")
     * @param maxChangesBeforeStrike Máximo de reagendamientos gratuitos por turno (null = ilimitado)
     * @param absenceResponseHours   Horas para que el cliente responda a notificación de ausencia (null = 24)
     * @return StrikePolicy actualizado
     */
    StrikePolicy updatePolicy(Company company, int maxStrikes, int minHoursBeforeCancel,
                             boolean autoPendingApproval, Integer resetStrikesAfterDays,
                             boolean useBusinessDays, String timezone, Integer maxChangesBeforeStrike,
                             Integer absenceResponseHours, Boolean membershipCancellationCausesStrike);

    /**
     * Verifica si una cancelación debe sumar strike.
     * Si la política tiene useBusinessDays=true, se calculan los días hábiles de la empresa.
     * Si no, se usan horas corridas.
     *
     * @param appointmentDateTime  Fecha/hora del turno
     * @param cancellationDateTime Fecha/hora de cancelación
     * @param company              Empresa
     * @return TRUE si debe sumar strike (canceló fuera de tiempo)
     */
    boolean shouldAddStrikeForCancellation(LocalDateTime appointmentDateTime,
                                           LocalDateTime cancellationDateTime,
                                           Company company);

    /**
     * Verifica si una cancelación tardía por el cliente debe sumar strike.
     * Si el turno fue pagado con créditos (membresía), solo suma strike si la política
     * de la empresa tiene membershipCancellationCausesStrike = true (PO MC-3).
     *
     * @param appointmentDateTime  Fecha/hora del turno
     * @param cancellationDateTime Fecha/hora de cancelación
     * @param company              Empresa
     * @param paymentMethod        Método de pago del turno (CREDIT = membresía)
     * @return TRUE si debe sumar strike
     */
    boolean shouldAddStrikeForLateCancellationByClient(LocalDateTime appointmentDateTime,
                                                       LocalDateTime cancellationDateTime,
                                                       Company company,
                                                       PaymentMethod paymentMethod);

    /**
     * Anula un evento de strike, revirtiendo su impacto en el contador del cliente.
     * R-MT-01: callerCompanyId es obligatorio para validar que el event pertenece a la empresa
     * del caller antes de anular — previene cross-tenant strike annulment (IDOR CWE-639, CVSS 7.1).
     *
     * @param eventId         ID del StrikeEvent a anular
     * @param reason          Motivo de la anulación
     * @param callerCompanyId ID de la empresa del owner que ejecuta la acción
     * @throws org.springframework.security.access.AccessDeniedException si el event no pertenece a callerCompanyId
     */
    void annulStrikeEvent(Long eventId, String reason, Long callerCompanyId);
}

