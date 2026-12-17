import React, { createContext, useContext, useState, useCallback, useEffect } from 'react';
import {
  getFamilyMembers,
  createFamilyMember,
  updateFamilyMember,
  deleteFamilyMember,
  getFamilyMemberAppointments,
  // Fase 3 — solicitudes entrantes
  getIncomingFamilyRequests,
  getPendingFamilyRequestsCount,
  acceptFamilyRequest,
  rejectFamilyRequest,
  revokeFamilyAccess,
  modifyTutorAccess,
} from '../services/api/familyAPI';
import { useAuth } from './AuthContext';
import { showToast } from '../utils/showToast';

const FamilyContext = createContext(null);

const noop = () => {};
const emptyArr = [];

/** Valores por defecto cuando se usa el contexto fuera de FamilyProvider (evita crash en AgendaView). */
const DEFAULT_FAMILY_CONTEXT = {
  familyMembers: emptyArr,
  loading: false,
  activeMember: null,
  familyMemberAppointments: emptyArr,
  loadingAppointments: false,
  incomingRequests: emptyArr,
  pendingRequestsCount: 0,
  loadingIncoming: false,
  loadFamilyMembers: noop,
  selectActiveMember: noop,
  loadActiveMemberAppointments: noop,
  addFamilyMember: noop,
  editFamilyMember: noop,
  removeFamilyMember: noop,
  loadIncomingRequests: noop,
  acceptRequest: noop,
  rejectRequest: noop,
  revokeAccess: noop,
  modifyAccess: noop,
};

/**
 * Hook para consumir el contexto de familiares.
 * Debe estar dentro de <FamilyProvider>.
 */
export const useFamilyContext = () => {
  const ctx = useContext(FamilyContext);
  if (!ctx) {
    throw new Error('useFamilyContext debe usarse dentro de <FamilyProvider>');
  }
  return ctx;
};

/**
 * Versión opcional: no lanza error si se usa fuera de FamilyProvider.
 * Devuelve valores por defecto (sin familia, no-ops) para que la página no se rompa.
 * Útil en rutas que pueden renderizarse antes de que el árbol de providers esté listo.
 */
export const useFamilyContextOptional = () => {
  const ctx = useContext(FamilyContext);
  return ctx ?? DEFAULT_FAMILY_CONTEXT;
};

/**
 * Provider que gestiona el estado de familiares del usuario autenticado.
 *
 * Estados:
 * - familyMembers             : familiares de los que el usuario es TUTOR
 * - incomingRequests          : solicitudes de tutela donde el usuario es el FAMILIAR
 * - pendingRequestsCount      : cuántas solicitudes entrantes están sin responder (badge)
 * - activeMember              : familiar cuyo calendario se está visualizando (null = propio)
 * - familyMemberAppointments  : turnos del activeMember para el rango cargado
 * - loadingAppointments       : indica que se están cargando los turnos del familiar
 */
export const FamilyProvider = ({ children }) => {
  // isClient: global CLIENT role (any authenticated user in VINDA has CLIENT globally).
  // isProfessional: professional users can also act as clients and may have family members.
  // Pure OWNER-only sessions (no CLIENT global role) skip family fetch — they don't have
  // a client profile and the backend returns errors that trigger the "Error al cargar familiares"
  // toast during owner onboarding (e.g. /owner/create-business wizard). R-39 pattern.
  const { isAuthenticated, isClient, isProfessional } = useAuth();
  // A user is "family-eligible" if they have a client context — either as a CLIENT or PROFESSIONAL.
  // isOwner-only (without CLIENT) = during initial owner onboarding, skip family data loading.
  const isFamilyEligible = isClient || isProfessional;

  // ── Como TUTOR (el usuario gestiona familiares) ────────────────────────────
  const [familyMembers,             setFamilyMembers]            = useState([]);
  const [loading,                   setLoading]                  = useState(false);
  const [activeMember,              setActiveMember]             = useState(null);
  const [familyMemberAppointments,  setFamilyMemberAppointments] = useState([]);
  const [loadingAppointments,       setLoadingAppointments]      = useState(false);

  // ── Como FAMILIAR (alguien quiere ser tutor del usuario) ──────────────────
  const [incomingRequests,     setIncomingRequests]     = useState([]);
  const [pendingRequestsCount, setPendingRequestsCount] = useState(0);
  const [loadingIncoming,      setLoadingIncoming]      = useState(false);

  // ──────────────────────────────────────────────────────
  // LOAD FAMILY MEMBERS (como tutor)
  // ──────────────────────────────────────────────────────

  const loadFamilyMembers = useCallback(async () => {
    // Defense-in-depth: skip if the user doesn't have a client context (e.g. pure OWNER).
    // The useEffect guard above is the primary gate; this covers direct loadFamilyMembers() calls.
    if (!isFamilyEligible) return;
    setLoading(true);
    try {
      const data = await getFamilyMembers();
      setFamilyMembers(data);
    } catch {
      showToast('Error al cargar familiares', 'error');
    } finally {
      setLoading(false);
    }
  }, [isFamilyEligible]);

  // ──────────────────────────────────────────────────────
  // LOAD INCOMING REQUESTS (como familiar / linked user)
  // ──────────────────────────────────────────────────────

  const loadIncomingRequests = useCallback(async () => {
    setLoadingIncoming(true);
    try {
      const [requests, count] = await Promise.all([
        getIncomingFamilyRequests(),
        getPendingFamilyRequestsCount(),
      ]);
      setIncomingRequests(requests ?? []);
      setPendingRequestsCount(Number(count) || 0);
    } catch {
      // Error silenciado para no ser intrusivos en el arranque
    } finally {
      setLoadingIncoming(false);
    }
  }, []);

  // ──────────────────────────────────────────────────────
  // AUTO-LOAD al autenticarse
  // ──────────────────────────────────────────────────────

  useEffect(() => {
    // Guard: only fetch family data when the user has a client context.
    // Pure OWNER sessions (during /owner/create-business wizard or dashboard) do NOT have
    // a client profile — fetching would return errors and trigger the unwanted
    // "Error al cargar familiares" toast during owner onboarding. See BUG_CONN_CLUSTER_FAMILIARES_2026-05-08.
    if (isAuthenticated && isFamilyEligible) {
      loadFamilyMembers();
      loadIncomingRequests();
    } else {
      // Al cerrar sesión o si el usuario no tiene contexto de cliente, limpiar todo
      setFamilyMembers([]);
      setActiveMember(null);
      setFamilyMemberAppointments([]);
      setIncomingRequests([]);
      setPendingRequestsCount(0);
    }
  }, [isAuthenticated, isFamilyEligible, loadFamilyMembers, loadIncomingRequests]);

  // ──────────────────────────────────────────────────────
  // ACTIVE MEMBER (selector de calendario)
  // ──────────────────────────────────────────────────────

  /**
   * Selecciona el familiar cuyo calendario se va a visualizar.
   * Pasar null para volver al calendario propio.
   */
  const selectActiveMember = useCallback((member) => {
    setActiveMember(member);
    setFamilyMemberAppointments([]);
  }, []);

  /**
   * Carga los turnos del familiar activo para el rango de fechas dado.
   */
  const loadActiveMemberAppointments = useCallback(async (startDate, endDate) => {
    if (!activeMember) {
      setFamilyMemberAppointments([]);
      return;
    }
    setLoadingAppointments(true);
    try {
      const data = await getFamilyMemberAppointments(activeMember.id, startDate, endDate);
      setFamilyMemberAppointments(data);
    } catch {
      showToast('Error al cargar los turnos del familiar', 'error');
    } finally {
      setLoadingAppointments(false);
    }
  }, [activeMember]);

  // ──────────────────────────────────────────────────────
  // CRUD (como tutor)
  // ──────────────────────────────────────────────────────

  const addFamilyMember = useCallback(async (data) => {
    const created = await createFamilyMember(data);
    setFamilyMembers((prev) => [...prev, created]);

    // Si el familiar creado es PENDING (tiene cuenta VINDA), mostrar aviso específico
    if (created.status === 'PENDING') {
      showToast(
        `Se envió una solicitud de confirmación a ${created.email}. El vínculo estará activo cuando acepte.`,
        'info'
      );
    } else {
      showToast(`${created.fullName} agregado exitosamente`, 'success');
    }
    return created;
  }, []);

  const editFamilyMember = useCallback(async (id, data) => {
    const updated = await updateFamilyMember(id, data);
    setFamilyMembers((prev) =>
      prev.map((m) => (m.id === id ? updated : m))
    );
    setActiveMember((prev) => (prev?.id === id ? updated : prev));
    showToast(`${updated.fullName} actualizado`, 'success');
    return updated;
  }, []);

  const removeFamilyMember = useCallback(async (id) => {
    await deleteFamilyMember(id);
    setFamilyMembers((prev) => prev.filter((m) => m.id !== id));
    setActiveMember((prev) => (prev?.id === id ? null : prev));
    showToast('Familiar eliminado', 'success');
  }, []);

  // ──────────────────────────────────────────────────────
  // FASE 3: Respuesta a solicitudes entrantes (como familiar)
  // ──────────────────────────────────────────────────────

  /**
   * Acepta la solicitud de tutela con las opciones de acceso elegidas.
   * @param {number} tutorRelationId
   * @param {{ allowManagement: boolean, privateMode: boolean }} options
   */
  const acceptRequest = useCallback(async (tutorRelationId, options = { allowManagement: true, privateMode: false }) => {
    await acceptFamilyRequest(tutorRelationId, options);
    setIncomingRequests((prev) =>
      prev.map((r) =>
        r.tutorRelationId === tutorRelationId
          ? {
              ...r,
              status: 'ACCEPTED',
              grantedManagement: options.allowManagement && !options.privateMode,
              isPrivate: options.privateMode,
              respondedAt: new Date().toISOString(),
            }
          : r
      )
    );
    setPendingRequestsCount((n) => Math.max(0, n - 1));
    const modeLabel = options.privateMode
      ? 'en modo privado (solo horarios visibles)'
      : options.allowManagement
        ? 'con gestión completa'
        : 'en modo solo lectura';
    showToast(`Solicitud aceptada ${modeLabel}.`, 'success');
  }, []);

  /**
   * Modifica el nivel de acceso de un tutor en un vínculo ya ACCEPTED.
   * @param {number} tutorRelationId
   * @param {{ allowManagement?: boolean, privateMode?: boolean }} dto
   */
  const modifyAccess = useCallback(async (tutorRelationId, dto) => {
    await modifyTutorAccess(tutorRelationId, dto);
    setIncomingRequests((prev) =>
      prev.map((r) => {
        if (r.tutorRelationId !== tutorRelationId) return r;
        const isPrivate = dto.privateMode !== undefined ? dto.privateMode : r.isPrivate;
        const grantedManagement = isPrivate
          ? false
          : dto.allowManagement !== undefined ? dto.allowManagement : r.grantedManagement;
        return { ...r, isPrivate, grantedManagement };
      })
    );
    showToast('Acceso actualizado exitosamente.', 'success');
  }, []);

  /** Rechaza la solicitud de tutela. */
  const rejectRequest = useCallback(async (tutorRelationId) => {
    await rejectFamilyRequest(tutorRelationId);
    setIncomingRequests((prev) =>
      prev.map((r) =>
        r.tutorRelationId === tutorRelationId
          ? { ...r, status: 'REJECTED', respondedAt: new Date().toISOString() }
          : r
      )
    );
    setPendingRequestsCount((n) => Math.max(0, n - 1));
    showToast('Solicitud rechazada.', 'info');
  }, []);

  /** Revoca el acceso de un tutor previamente aceptado. */
  const revokeAccess = useCallback(async (tutorRelationId) => {
    await revokeFamilyAccess(tutorRelationId);
    setIncomingRequests((prev) =>
      prev.map((r) =>
        r.tutorRelationId === tutorRelationId
          ? { ...r, status: 'REVOKED', respondedAt: new Date().toISOString() }
          : r
      )
    );
    showToast('Acceso revocado exitosamente.', 'success');
  }, []);

  return (
    <FamilyContext.Provider
      value={{
        // ── Como tutor ────────────────────────────────────────────────────────
        familyMembers,
        loading,
        activeMember,
        familyMemberAppointments,
        loadingAppointments,

        // ── Como familiar (linked user) ───────────────────────────────────────
        incomingRequests,
        pendingRequestsCount,
        loadingIncoming,

        // ── Acciones de tutor ─────────────────────────────────────────────────
        loadFamilyMembers,
        selectActiveMember,
        loadActiveMemberAppointments,
        addFamilyMember,
        editFamilyMember,
        removeFamilyMember,

        // ── Acciones como familiar (Fase 3) ───────────────────────────────────
        loadIncomingRequests,
        acceptRequest,
        rejectRequest,
        revokeAccess,
        modifyAccess,
      }}
    >
      {children}
    </FamilyContext.Provider>
  );
};
