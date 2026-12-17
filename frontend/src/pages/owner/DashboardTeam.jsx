import React, { useState, useEffect, useCallback, useRef } from 'react';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '../../state/AuthContext';
import * as invitationAPI from '../../services/api/invitationAPI';
import * as professionalManagementAPI from '../../services/api/professionalManagementAPI';
import { ownerAPI } from '../../services/api/ownerAPI';
import { getServices, getPriceDisplay } from '../../services/api/serviceAPI';
import { showToast } from '../../utils/showToast';
import { showConfirm } from '../../utils/showConfirm';
import InviteProfessionalModal from '../../components/owner/InviteProfessionalModal';
import OwnerSelfEnrollButton from '../../components/owner/OwnerSelfEnrollButton';
import ProfessionalProfileModal from '../../components/owner/ProfessionalProfileModal';
import ProfessionalScheduleModal from '../../components/owner/ProfessionalScheduleModal';
import ProfessionalAvailabilityModal from '../../components/owner/ProfessionalAvailabilityModal';
import Modal from '../../components/ui/Modal';
import Button from '../../components/ui/Button';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import ErrorMessage from '../../components/ui/ErrorMessage';
import {
  Search,
  AlertTriangle,
  Calendar,
  User,
  Pencil,
  Target,
  MoreVertical,
  ClipboardList,
  Users,
} from 'lucide-react';
import logger from '../../utils/logger';
import './DashboardTeam.css';

/**
 * DashboardTeam — pantalla "Mi equipo" para OWNER y SUPERVISOR.
 *
 * Reemplaza DashboardProfessionals.jsx. Consume el endpoint F1-BE-1: GET /api/owner/team.
 * Conserva toda la funcionalidad de acciones (horarios, disponibilidad, servicios, desactivar,
 * invitaciones) del componente anterior, refactorizada con el diseño nuevo Eje A1 SIN COLORES.
 *
 * Eje A1 SIN COLORES: los carteles de rol son etiquetas de texto neutro (borde gris, sin
 * fondo de color diferenciado por tipo de rol). Decisión CEO — [UX-LOCK].
 *
 * Placeholder F1-FE-2: el botón de auto-promoción dueño → profesional (OwnerSelfEnrollButton)
 * se renderiza desde el componente separado que agrega el Bloque 3.
 *
 * F2-FE-2 (Bloque 3 — IMPLEMENTADO): el botón "+ Invitar" es visible para OWNER y SUPERVISOR (Q2=B completo).
 * El SUPERVISOR solo puede invitar profesionales: la restricción la maneja InviteProfessionalModal (F2-FE-1)
 * ocultando la opción "Supervisor" del selector cuando currentRole es SUPERVISOR.
 */
const DashboardTeam = () => {
  const { user, currentRole, currentCompany, userRoles, loadUserRoles } = useAuth();
  const navigate = useNavigate();

  // Solo el OWNER puede escribir (desactivar miembros, gestionar servicios del profesional, ver tabla de invitaciones).
  // Q2=B: el SUPERVISOR puede invitar ÚNICAMENTE profesionales (no otros supervisores).
  // La restricción de rol dentro del modal (ocultar opción "Supervisor") la maneja InviteProfessionalModal (F2-FE-1).
  const canWrite = currentRole === 'OWNER';

  // canInvite = OWNER (puede invitar cualquier rol) + SUPERVISOR (puede invitar solo profesionales — modal restringe).
  // Separado de canWrite para NO concederle al supervisor: desactivar miembros, gestionar servicios, ver invitaciones.
  const canInvite = currentRole === 'OWNER' || currentRole === 'SUPERVISOR';

  // ─── Estado principal ───────────────────────────────────────────────
  const [teamMembers, setTeamMembers] = useState([]);
  const [professionalsServices, setProfessionalsServices] = useState({}); // mapa professionalProfileId → [services]
  const [invitations, setInvitations] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);

  // ─── Buscador y filtros ─────────────────────────────────────────────
  const [searchQuery, setSearchQuery] = useState('');
  // Filtros: las 3 checkboxes marcadas por default (Eje A1 UX requirement)
  const [filters, setFilters] = useState({
    OWNER: true,
    SUPERVISOR: true,
    PROFESSIONAL: true,
  });

  // ─── Modales de acciones sobre profesionales ────────────────────────
  const [isInviteModalOpen, setIsInviteModalOpen] = useState(false);
  // professionalName en profileModal: necesario para pasar al callback de "Configurar horarios" del sub-modal.
  const [profileModal, setProfileModal] = useState({ isOpen: false, professionalId: null, professionalName: '' });
  const [scheduleModal, setScheduleModal] = useState({
    isOpen: false,
    professionalId: null,
    professionalName: '',
    refreshKey: 0,
  });
  const [availabilityModal, setAvailabilityModal] = useState({
    isOpen: false,
    professionalId: null,
    professionalName: '',
    allowsFullManagement: false,
  });

  // ─── Modal de servicios (heredado de V17) ───────────────────────────
  const [servicesModal, setServicesModal] = useState({
    isOpen: false,
    professionalId: null,
    professionalName: '',
  });
  const [availableServices, setAvailableServices] = useState([]);
  const [professionalServices, setProfessionalServices] = useState([]);
  const [loadingServices, setLoadingServices] = useState(false);

  // ─── Modal de confirmación de remoción de servicio (V18) ────────────
  const [showRemoveConfirmModal, setShowRemoveConfirmModal] = useState(false);
  const [pendingRemoval, setPendingRemoval] = useState(null); // { serviceId, serviceName, previewData }

  // ─── Kebab menu (MEJORA-1) ───────────────────────────────────────────
  // openKebabId: userAccountId del miembro cuyo menú kebab está abierto, o null.
  // Solo un menú puede estar abierto a la vez — clic en otro lo cierra.
  const [openKebabId, setOpenKebabId] = useState(null);
  const kebabRef = useRef(null);

  // ─── Modal de confirmación para quitar rol PROFESSIONAL con turnos colgados ──
  // (MEJORA-1) Abrir ANTES de llamar al endpoint cuando upcomingAppointmentsCount > 0.
  const [showRemoveRoleModal, setShowRemoveRoleModal] = useState(false);
  const [pendingRoleRemoval, setPendingRoleRemoval] = useState(null);
  // { userAccountId, memberName, role, upcomingCount, isCurrentUser }

  // Empresa actual — usa currentCompany del contexto (empresa seleccionada por el usuario)
  const ownerCompany = currentCompany || userRoles?.companies?.[0];

  // Recarga roles si no hay empresa y el usuario está autenticado
  useEffect(() => {
    if (user && !ownerCompany && userRoles?.companies?.length === 0) {
      logger.debug('[DashboardTeam] Sin empresa actual, recargando roles…');
      loadUserRoles();
    }
  }, [user, ownerCompany, userRoles?.companies?.length, loadUserRoles]);

  // ─── Carga de datos ──────────────────────────────────────────────────
  /**
   * Carga el equipo desde F1-BE-1 (GET /api/owner/team) + invitaciones pendientes.
   * El endpoint devuelve el equipo ya ordenado (owner → supervisores → profesionales → alfa).
   * NO re-ordenamos en frontend: respetamos el orden de la API.
   */
  const loadData = useCallback(async () => {
    if (!ownerCompany) return;
    setLoading(true);
    setError(null);

    try {
      // Carga equipo desde endpoint nuevo F1-BE-1
      const teamResponse = await professionalManagementAPI.getTeam(ownerCompany.companyId);
      setTeamMembers(teamResponse);

      // Carga servicios de cada miembro que tiene perfil profesional (professionalProfileId != null)
      // Usamos Promise.allSettled para que un error en uno no bloquee a los demás (patrón heredado V17)
      const profMembers = teamResponse.filter((m) => m.professionalProfileId != null);
      const servicePromises = profMembers.map(async (member) => {
        try {
          const services = await ownerAPI.getProfessionalServices(member.professionalProfileId);
          return { professionalId: member.professionalProfileId, services };
        } catch (err) {
          logger.warn(`[DashboardTeam] Error cargando servicios del profesional ${member.professionalProfileId}`, err);
          return { professionalId: member.professionalProfileId, services: [] };
        }
      });

      const settled = await Promise.allSettled(servicePromises);
      const servicesMap = {};
      settled.forEach((result) => {
        if (result.status === 'fulfilled') {
          const { professionalId, services } = result.value;
          servicesMap[professionalId] = services;
        }
      });
      setProfessionalsServices(servicesMap);

      // Invitaciones: solo relevantes para OWNER
      const invResp = await invitationAPI.default.getCompanyInvitations(ownerCompany.companyId);
      setInvitations(invResp);
    } catch (err) {
      logger.error('[DashboardTeam] Error cargando datos del equipo', err);
      setError('No pudimos cargar el equipo. Verificá la conexión e intentá de nuevo.');
    } finally {
      setLoading(false);
    }
  }, [ownerCompany]);

  useEffect(() => {
    if (ownerCompany) {
      loadData();
    }
  }, [ownerCompany, loadData]);

  // Click-outside: cierra el kebab si el clic ocurre fuera del menú activo.
  // Necesario para que el menú se cierre al interactuar con el resto de la pantalla.
  useEffect(() => {
    if (!openKebabId) return;
    const handleClickOutside = (e) => {
      if (kebabRef.current && !kebabRef.current.contains(e.target)) {
        setOpenKebabId(null);
      }
    };
    document.addEventListener('mousedown', handleClickOutside);
    return () => document.removeEventListener('mousedown', handleClickOutside);
  }, [openKebabId]);

  // ─── Filtrado y búsqueda ─────────────────────────────────────────────
  /**
   * Un miembro se muestra si:
   * 1. Tiene AL MENOS UNO de sus roles en los filtros activos.
   * 2. Su nombre O email coincide con el texto del buscador (case-insensitive).
   */
  const filteredMembers = teamMembers.filter((member) => {
    const memberRoles = member.roles || [];

    // Filtro de roles: visible si alguno de sus roles está marcado
    const roleMatch = memberRoles.some((r) => filters[r]);
    if (!roleMatch) return false;

    // Filtro de búsqueda
    if (searchQuery.trim()) {
      const q = searchQuery.toLowerCase();
      const nameMatch = (member.fullName || '').toLowerCase().includes(q);
      const emailMatch = (member.email || '').toLowerCase().includes(q);
      if (!nameMatch && !emailMatch) return false;
    }

    return true;
  });

  const allFiltersOff = !filters.OWNER && !filters.SUPERVISOR && !filters.PROFESSIONAL;

  // ─── Handlers de filtros ─────────────────────────────────────────────
  const handleFilterChange = (role) => {
    setFilters((prev) => ({ ...prev, [role]: !prev[role] }));
  };

  // ─── Handlers de invitación ───────────────────────────────────────────
  const handleInvitationSuccess = (newInvitation) => {
    setInvitations((prev) => [newInvitation, ...prev]);
    // Toast de éxito: el CEO reportó que no había feedback visual al invitar un miembro.
    // La causa raíz era que este callback solo actualizaba el estado local sin notificar al usuario.
    // Todos los demás callbacks destructivos/exitosos del archivo (asignar servicio, quitar rol, etc.) ya usan showToast.
    showToast(`Invitación enviada a ${newInvitation.inviteeEmail}`, 'success');
  };

  // ─── Handlers de cancelación de invitación ────────────────────────────
  const handleCancelInvitation = async (invitationId) => {
    const confirmed = await showConfirm('¿Cancelar esta invitación?', {
      title: 'Cancelar invitación',
      confirmText: 'Sí, cancelar',
      danger: true,
    });
    if (!confirmed) return;

    try {
      await invitationAPI.cancelInvitation(ownerCompany.companyId, invitationId);
      setInvitations((prev) => prev.filter((inv) => inv.id !== invitationId));
    } catch (err) {
      logger.error('[DashboardTeam] Error al cancelar invitación', err);
      showToast('No pudimos cancelar la invitación. Intentá de nuevo.', 'error');
    }
  };

  // ─── Handlers de acciones sobre miembros ─────────────────────────────
  const handleViewProfile = (professionalId, professionalName = '') => {
    setProfileModal({ isOpen: true, professionalId, professionalName });
  };

  const handleViewSchedule = (professionalId, professionalName) => {
    // Incrementamos refreshKey para forzar recarga (patrón heredado)
    setScheduleModal((prev) => ({
      isOpen: true,
      professionalId,
      professionalName,
      refreshKey: (prev.refreshKey || 0) + 1,
    }));
  };

  const handleEditAvailability = (professionalId, professionalName, allowsFullManagement = false) => {
    setAvailabilityModal({ isOpen: true, professionalId, professionalName, allowsFullManagement });
  };

  const handleManageServices = async (professionalId, professionalName) => {
    setServicesModal({ isOpen: true, professionalId, professionalName });
    await loadServicesForProfessional(professionalId);
  };

  // ─── Gestión de servicios del profesional (V17, sin cambios) ─────────
  const loadServicesForProfessional = async (professionalId) => {
    setLoadingServices(true);
    try {
      const allServices = await getServices();
      setAvailableServices(allServices.filter((s) => s.isActive));
      const profServices = await ownerAPI.getProfessionalServices(professionalId);
      setProfessionalServices(profServices);
    } catch (err) {
      logger.error('[DashboardTeam] Error cargando servicios', err);
      showToast('Error al cargar servicios: ' + err.message, 'error');
    } finally {
      setLoadingServices(false);
    }
  };

  const handleToggleService = async (serviceId) => {
    if (!servicesModal.professionalId) return;
    const hasService = professionalServices.some((s) => s.id === serviceId);

    if (hasService) {
      // V18: preview antes de mostrar confirmación
      try {
        const service = availableServices.find((s) => s.id === serviceId);
        const previewData = await ownerAPI.previewServiceRemoval(servicesModal.professionalId, serviceId);
        setPendingRemoval({ serviceId, serviceName: service?.name || 'Servicio', previewData });
        setShowRemoveConfirmModal(true);
      } catch (err) {
        logger.error('[DashboardTeam] Error obteniendo preview de remoción', err);
        showToast('Error al obtener el impacto de la remoción: ' + err.message, 'error');
      }
    } else {
      try {
        await ownerAPI.assignServiceToProfessional(servicesModal.professionalId, serviceId);
        const service = availableServices.find((s) => s.id === serviceId);
        if (service) {
          setProfessionalServices((prev) => [...prev, service]);
          setProfessionalsServices((prev) => ({
            ...prev,
            [servicesModal.professionalId]: [...(prev[servicesModal.professionalId] || []), service],
          }));
        }
        showToast('Servicio asignado al profesional', 'success');
      } catch (err) {
        logger.error('[DashboardTeam] Error asignando servicio', err);
        showToast('No pudimos asignar el servicio. Intentá de nuevo.', 'error');
      }
    }
  };

  const handleConfirmRemoveService = async () => {
    if (!pendingRemoval || !servicesModal.professionalId) return;
    try {
      const result = await ownerAPI.removeServiceFromProfessional(
        servicesModal.professionalId,
        pendingRemoval.serviceId
      );
      setProfessionalServices((prev) => prev.filter((s) => s.id !== pendingRemoval.serviceId));
      setProfessionalsServices((prev) => ({
        ...prev,
        [servicesModal.professionalId]:
          prev[servicesModal.professionalId]?.filter((s) => s.id !== pendingRemoval.serviceId) || [],
      }));
      if (result.hasOrphanedReservedAppointments) {
        showToast(result.message, 'warning', 8000);
      } else {
        showToast(result.message || 'Servicio removido del profesional', 'success');
      }
    } catch (err) {
      logger.error('[DashboardTeam] Error removiendo servicio', err);
      showToast('No pudimos remover el servicio. Intentá de nuevo.', 'error');
    } finally {
      setShowRemoveConfirmModal(false);
      setPendingRemoval(null);
    }
  };

  const handleCloseServicesModal = () => {
    setServicesModal({ isOpen: false, professionalId: null, professionalName: '' });
    setAvailableServices([]);
    setProfessionalServices([]);
  };

  // ─── Desactivar miembro completo (eliminar del equipo, todos sus roles) ──────
  // Comportamiento original: elimina acceso total. Solo para "Eliminar del equipo" en el kebab.
  const handleDeactivateMember = async (professionalId, fullName) => {
    const confirmed = await showConfirm(
      `¿Eliminar a ${fullName} del equipo?\n\nEsto eliminará su acceso a la empresa y sus horarios dejarán de estar disponibles.`,
      { title: 'Eliminar del equipo', confirmText: 'Eliminar', danger: true }
    );
    if (!confirmed) return;

    try {
      await professionalManagementAPI.deactivateProfessional(professionalId, ownerCompany.companyId);
      showToast('Miembro eliminado del equipo correctamente', 'success');
      loadData();
    } catch (err) {
      logger.error('[DashboardTeam] Error eliminando miembro del equipo', err);
      showToast(err.message || 'No pudimos eliminar al miembro. Intentá de nuevo.', 'error');
    }
  };

  // ─── Kebab: alternar visibilidad del menú de un miembro ─────────────────────
  const toggleKebab = (userAccountId) => {
    setOpenKebabId((prev) => (prev === userAccountId ? null : userAccountId));
  };

  // ─── Kebab: quitar un rol específico (MEJORA-1) ─────────────────────────────
  /**
   * Punto de entrada del kebab para "Quitar como profesional" o "Quitar como supervisor".
   * Si el rol es PROFESSIONAL y el miembro tiene turnos próximos → abre modal previo.
   * Si el rol es SUPERVISOR o no hay turnos → confirma inline y ejecuta.
   */
  const handleRemoveRole = (member, role) => {
    // Cerrar el menú kebab antes de cualquier acción.
    setOpenKebabId(null);

    const isProfessionalRole = role === 'PROFESSIONAL';
    const hasUpcoming = (member.upcomingAppointmentsCount ?? 0) > 0;

    if (isProfessionalRole && hasUpcoming) {
      // Hay turnos próximos asignados a este profesional — mostrar modal previo
      // con opciones de reasignar/cancelar antes de proceder (Q2=A CEO directive).
      setPendingRoleRemoval({
        userAccountId: member.userAccountId,
        memberName: member.fullName,
        role,
        upcomingCount: member.upcomingAppointmentsCount,
        professionalId: member.professionalProfileId,
        isCurrentUser: member.isCurrentUser ?? member.currentUser ?? false,
      });
      setShowRemoveRoleModal(true);
    } else {
      // Sin turnos colgados (o es SUPERVISOR, que no tiene turnos): confirmar y ejecutar.
      const roleLabel = role === 'PROFESSIONAL' ? 'profesional' : 'supervisor';
      // Fallback: ver comentario en línea 619 — mismo bug de serialización Jackson
      const isOwnerSelf = member.isCurrentUser ?? member.currentUser ?? false;
      const copy = isOwnerSelf
        ? `¿Dejás de ser ${roleLabel} en esta empresa?\n\nPodés volver a activarte más adelante.`
        : `¿Quitar a ${member.fullName} como ${roleLabel}?\n\nSi tiene otro rol en la empresa, lo conservará.`;

      showConfirm(copy, {
        title: `Quitar rol de ${roleLabel}`,
        confirmText: `Sí, quitar`,
        danger: true,
      }).then((confirmed) => {
        if (!confirmed) return;
        executeRemoveRole(member.userAccountId, role);
      });
    }
  };

  /**
   * Ejecuta la llamada al backend para quitar el rol.
   * Llamado desde: (a) confirmación inline sin turnos colgados, (b) modal de turnos colgados tras confirmar.
   */
  const executeRemoveRole = async (userAccountId, role) => {
    try {
      await professionalManagementAPI.removeRoleFromMember(
        userAccountId,
        role,
        ownerCompany.companyId
      );
      const roleLabel = role === 'PROFESSIONAL' ? 'profesional' : 'supervisor';
      showToast(`Rol de ${roleLabel} quitado correctamente`, 'success');
      // Recargar lista completa para reflejar el estado actualizado (patrón existente).
      loadData();
    } catch (err) {
      logger.error('[DashboardTeam] Error quitando rol del miembro', err);
      showToast(err.message || 'No pudimos quitar el rol. Intentá de nuevo.', 'error');
    }
  };

  // ─── Handler: auto-enroll desde kebab del dueño (duplica lógica de OwnerSelfEnrollButton) ──
  /**
   * Permite al dueño iniciar el flujo "Agregar perfil profesional" desde el kebab.
   * Reutiliza selfEnrollProfessional — mismo endpoint F1-BE-2 que llama OwnerSelfEnrollButton.
   * [UX-LOCK] El kebab del dueño nunca muestra opciones destructivas sobre sí mismo.
   */
  const handleOwnerSelfEnrollFromKebab = async () => {
    setOpenKebabId(null);
    const confirmed = await showConfirm(
      '¿Querés sumarte como profesional?\nLos clientes podrán reservar turnos con vos. Podés configurar bio, horarios y servicios después desde tu perfil.',
      {
        title: '¿Sumarte como profesional?',
        confirmText: 'Sí, sumarme',
        cancelText: 'Cancelar',
        danger: false,
      }
    );
    if (!confirmed) return;
    try {
      await professionalManagementAPI.selfEnrollProfessional(ownerCompany.companyId);
      showToast('¡Listo! Ya sos parte del equipo como profesional. Cerrá sesión y volvé a entrar para acceder a tu agenda.', 'success');
      loadData();
    } catch (err) {
      logger.error('[DashboardTeam] Error en auto-enroll desde kebab', err);
      showToast('No pudimos sumarte como profesional. Intentá de nuevo o contactá soporte.', 'error');
    }
  };

  // ─── Helpers ──────────────────────────────────────────────────────────
  const formatDate = (dateString) => {
    const date = new Date(dateString);
    return date.toLocaleDateString('es-AR', { day: 'numeric', month: 'short', year: 'numeric' });
  };

  /**
   * Badge de estado de invitación (solo para tabla de invitaciones enviadas).
   * Estos badges sí usan colores de estado (pendiente/aceptada/rechazada) — son distintos
   * a los carteles de rol del Eje A1 (que son neutros). Son badges de ESTADO de proceso, no de rol.
   */
  const getInvitationStatusBadge = (status) => {
    const map = {
      PENDING:   { text: 'Pendiente', cls: 'dt-badge--warning' },
      ACCEPTED:  { text: 'Aceptada',  cls: 'dt-badge--success' },
      REJECTED:  { text: 'Rechazada', cls: 'dt-badge--danger' },
      EXPIRED:   { text: 'Expirada',  cls: 'dt-badge--secondary' },
      CANCELLED: { text: 'Cancelada', cls: 'dt-badge--secondary' },
    };
    const b = map[status] || { text: status, cls: '' };
    return <span className={`dt-badge ${b.cls}`}>{b.text}</span>;
  };

  /**
   * Traduce el código de rol al texto que se muestra en el cartel.
   * [UX-LOCK] Eje A1: texto en castellano, sin colores, formato textual.
   *
   * EJE 18 (V1.0 Laura — 2026-05-22): SUPERVISOR ahora se muestra como "Coordinador/a"
   * (más inclusivo + alinea con el rol funcional definido para Andy en flujo Laura).
   * Mantengo el código del enum SUPERVISOR sin cambios en backend/lógica de roles —
   * solo el label visible al owner cambia. Centralizado acá; el filtro inferior usa esta misma función.
   */
  const rolLabel = (role) => {
    const labels = { OWNER: 'Dueño', SUPERVISOR: 'Coordinador/a', PROFESSIONAL: 'Profesional' };
    return labels[role] || role;
  };

  // ─── Guard: sin empresa ────────────────────────────────────────────────
  if (!ownerCompany) {
    return (
      <div className="dt-page">
        <div className="dt-empty">
          <div className="dt-empty__icon"><Users size={40} /></div>
          <h3>No tenés empresas registradas</h3>
          <p>Creá una empresa para gestionar tu equipo.</p>
        </div>
      </div>
    );
  }

  // ─── Render principal ────────────────────────────────────────────────
  return (
    <div className="dt-page">
      {/* ── Header ── */}
      <div className="dt-header">
        <div className="dt-header__titles">
          <h1>Mi equipo</h1>
          <p>Gestioná el equipo de {ownerCompany.companyName}</p>
        </div>

        {/* Botón invitar — OWNER y SUPERVISOR (Q2=B completo).
            [UX-LOCK] Q2=B: OWNER puede invitar cualquier rol; SUPERVISOR solo puede invitar PROFESIONALES.
            La restricción de rol dentro del modal la maneja InviteProfessionalModal (F2-FE-1):
            cuando currentRole es SUPERVISOR, el selector de rol oculta la opción "Supervisor" automáticamente. */}
        {canInvite && (
          <button className="btn btn-primary" onClick={() => setIsInviteModalOpen(true)}>
            + Invitar
          </button>
        )}
      </div>

      {/* ── Toolbar: buscador + filtros ── */}
      <div className="dt-toolbar">
        <div className="dt-search-wrap">
          <Search size={16} />
          <input
            type="text"
            className="dt-search"
            placeholder="Buscar por nombre o correo…"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            aria-label="Buscar miembro del equipo"
          />
        </div>

        <div className="dt-filters">
          <span className="dt-filters__label">Filtrar:</span>
          {['OWNER', 'SUPERVISOR', 'PROFESSIONAL'].map((role) => (
            <label key={role} className="dt-filter-check">
              <input
                type="checkbox"
                checked={filters[role]}
                onChange={() => handleFilterChange(role)}
              />
              {rolLabel(role)}
            </label>
          ))}
        </div>
      </div>

      {/* ── Error state ── */}
      {error && <ErrorMessage message={error} onRetry={loadData} />}

      {/* ── Loading state ── */}
      {loading ? (
        <LoadingSpinnerBlock minHeight="280px" />
      ) : (
        <>
          {/* ── Estado: todos los filtros desmarcados ── */}
          {allFiltersOff && (
            <div className="dt-empty">
              <div className="dt-empty__icon"><Users size={36} /></div>
              <h3>Sin filtros activos</h3>
              <p>Seleccioná al menos un tipo para ver tu equipo.</p>
            </div>
          )}

          {/* ── Lista de miembros ── */}
          {!allFiltersOff && (
            <>
              {filteredMembers.length === 0 && searchQuery.trim() ? (
                <div className="dt-empty">
                  <div className="dt-empty__icon"><Search size={36} /></div>
                  <h3>No encontramos a nadie con ese nombre</h3>
                  <p>Revisá el texto o limpiá el buscador.</p>
                </div>
              ) : filteredMembers.length === 0 ? (
                <div className="dt-empty">
                  <div className="dt-empty__icon"><Users size={36} /></div>
                  <h3>Todavía no hay miembros en el equipo</h3>
                  <p>
                    {canInvite
                      ? 'Usá el botón "+ Invitar" para sumar gente a tu negocio.'
                      : 'Cuando el dueño agregue miembros, aparecerán acá.'}
                  </p>
                </div>
              ) : (
                <div className="dt-list">
                  {filteredMembers.map((member) => {
                    const memberRoles = member.roles || [];
                    const isProfessional = member.professionalProfileId != null;
                    // Fallback defensivo: Jackson serializa boolean isCurrentUser como "currentUser"
                    // cuando el backend NO tiene @JsonProperty("isCurrentUser") en el DTO.
                    // Sin esta guarda, member.isCurrentUser = undefined → isOwnerViewingSelf = false
                    // → kebab del dueño queda sin opciones (bug confirmado 2026-05-14).
                    const isCurrentUser = member.isCurrentUser ?? member.currentUser ?? false;

                    // Solo mostramos acciones de profesional si el miembro tiene perfil profesional
                    // (professionalProfileId != null), independientemente del rol "PROFESSIONAL" en los carteles.
                    const memberProfServices = isProfessional
                      ? professionalsServices[member.professionalProfileId] || []
                      : [];

                    return (
                      <div key={member.userAccountId} className="dt-card">
                        {/* Avatar */}
                        <div className="dt-avatar">
                          {member.avatarUrl ? (
                            <img src={member.avatarUrl} alt={member.fullName} />
                          ) : (
                            (member.fullName || '?').charAt(0).toUpperCase()
                          )}
                        </div>

                        {/* Info */}
                        <div className="dt-info">
                          <div className="dt-name-row">
                            <span className="dt-name">{member.fullName}</span>
                            {isCurrentUser && <span className="dt-you-label">(Vos)</span>}
                            {/* Carteles de rol — texto neutro, sin colores (Eje A1 [UX-LOCK]) */}
                            {memberRoles.map((role) => (
                              <span key={role} className="dt-role-badge">
                                {rolLabel(role)}
                              </span>
                            ))}
                          </div>

                          <p className="dt-email">{member.email}</p>

                          {/* Stats de turnos — solo si es profesional */}
                          {isProfessional && (
                            <div className="dt-stats">
                              <span className="dt-stat">
                                <Calendar size={13} />
                                {member.scheduleCount ?? 0} horario{(member.scheduleCount ?? 0) !== 1 ? 's' : ''}
                              </span>
                              <span className="dt-stat">
                                {member.upcomingAppointmentsCount ?? 0} turno{(member.upcomingAppointmentsCount ?? 0) !== 1 ? 's' : ''} próximo{(member.upcomingAppointmentsCount ?? 0) !== 1 ? 's' : ''}
                              </span>
                            </div>
                          )}

                          {/* Mensaje cuando el miembro no tiene perfil profesional (ej. supervisores puros) */}
                          {!isProfessional && (
                            <p className="dt-no-profile">Sin perfil profesional</p>
                          )}

                          {/* Servicios — solo si es profesional y tiene servicios asignados */}
                          {isProfessional && memberProfServices.length > 0 && (
                            <div className="dt-services">
                              <div className="dt-services__label">Servicios</div>
                              <div className="dt-services__tags">
                                {memberProfServices.slice(0, 3).map((s) => (
                                  <span key={s.id} className="dt-service-tag">{s.name}</span>
                                ))}
                                {memberProfServices.length > 3 && (
                                  <span className="dt-service-more">+{memberProfServices.length - 3} más</span>
                                )}
                              </div>
                            </div>
                          )}

                          {/* ─── F1-FE-2: Auto-promoción dueño → profesional ─────────────
                              Solo se muestra cuando el miembro es el usuario actual,
                              tiene rol OWNER y NO tiene perfil profesional (isProfessional=false).
                              El componente llama al backend F1-BE-2 que lo crea en Bloque 3b. */}
                          {isCurrentUser && memberRoles.includes('OWNER') && !isProfessional && (
                            <OwnerSelfEnrollButton
                              companyId={ownerCompany?.companyId}
                              onSuccess={loadData}
                            />
                          )}
                        </div>

                        {/* Acciones */}
                        <div className="dt-actions">
                          {isCurrentUser ? (
                            <span className="dt-you-badge" title="Este sos vos">Sos vos</span>
                          ) : null}

                          {/* Ver perfil — disponible para miembros con perfil profesional */}
                          {isProfessional && (
                            <button
                              className="dt-btn-icon"
                              title="Ver perfil profesional"
                              onClick={() => handleViewProfile(member.professionalProfileId, member.fullName)}
                              aria-label={`Ver perfil de ${member.fullName}`}
                            >
                              <User size={15} />
                            </button>
                          )}

                          {/* Ver horarios — solo profesionales */}
                          {isProfessional && (
                            <button
                              className="dt-btn-icon"
                              title="Ver horarios actuales"
                              onClick={() => handleViewSchedule(member.professionalProfileId, member.fullName)}
                              aria-label={`Ver horarios de ${member.fullName}`}
                            >
                              <Calendar size={15} />
                            </button>
                          )}

                          {/* Editar disponibilidad — solo profesionales */}
                          {isProfessional && (
                            <button
                              className="dt-btn-icon"
                              title="Editar disponibilidad"
                              onClick={() =>
                                handleEditAvailability(
                                  member.professionalProfileId,
                                  member.fullName,
                                  false // allowsFullManagement no disponible en TeamMemberDTO aún
                                )
                              }
                              aria-label={`Editar disponibilidad de ${member.fullName}`}
                            >
                              <Pencil size={15} />
                            </button>
                          )}

                          {/* Gestionar servicios — solo profesionales + escritura */}
                          {isProfessional && canWrite && (
                            <button
                              className="dt-btn-icon"
                              title="Gestionar servicios"
                              onClick={() => handleManageServices(member.professionalProfileId, member.fullName)}
                              aria-label={`Gestionar servicios de ${member.fullName}`}
                            >
                              <Target size={15} />
                            </button>
                          )}

                          {/* ── Kebab menu ⋮ (MEJORA-1) ─────────────────────────────────
                              Reemplaza el botón "Desactivar" con un menú contextual de opciones.
                              Solo visible para el OWNER (canWrite).
                              [UX-LOCK] Q1=A: kebab dropdown ⋮ — no botones separados, no checkboxes.
                              [UX-LOCK] El dueño en su propia tarjeta SIEMPRE ve el kebab con
                              opciones de navegación (perfil + empresa). Nunca opciones destructivas
                              sobre sí mismo (quitar rol OWNER, eliminar del equipo). */}
                          {canWrite && (() => {
                            // Calcular las opciones del kebab para este miembro.
                            const hasProfessional = memberRoles.includes('PROFESSIONAL');
                            const hasSupervisor = memberRoles.includes('SUPERVISOR');
                            const isOwnerRole = memberRoles.includes('OWNER');

                            // Regla de visibilidad del kebab:
                            // - Propio dueño (isCurrentUser && isOwnerRole): SIEMPRE mostrar —
                            //   tiene opciones de navegación "Ver/Crear perfil" + "Empresa".
                            //   Antes solo mostraba si hasProfessional → botón muerto si no era profesional.
                            // - Otros miembros: siempre (canWrite ya filtra el SUPERVISOR sin write).
                            const isOwnerViewingSelf = isCurrentUser && isOwnerRole;

                            // Calcular opciones para el dueño mirándose a sí mismo.
                            // Si no hay ninguna opción aplicable → no mostrar el kebab.
                            const ownerSelfOptions = isOwnerViewingSelf
                              ? [
                                  isProfessional ? 'view-profile' : 'create-profile',
                                  'edit-company',
                                  // "Dejar de ser profesional" solo si el dueño también tiene rol PROFESSIONAL
                                  ...(hasProfessional ? ['remove-professional'] : []),
                                ]
                              : [];

                            const showKebab = isOwnerViewingSelf
                              ? ownerSelfOptions.length > 0
                              : true; // para todos los demás

                            if (!showKebab) return null;

                            const isOpen = openKebabId === member.userAccountId;

                            return (
                              <div
                                className="dt-kebab-wrap"
                                // Adjuntamos ref solo al kebab actualmente abierto para click-outside.
                                ref={isOpen ? kebabRef : null}
                              >
                                <button
                                  className="dt-btn-icon dt-btn-kebab"
                                  title="Más opciones"
                                  aria-label={`Más opciones para ${member.fullName}`}
                                  aria-haspopup="true"
                                  aria-expanded={isOpen}
                                  onClick={() => toggleKebab(member.userAccountId)}
                                >
                                  <MoreVertical size={15} />
                                </button>

                                {isOpen && (
                                  <div
                                    className="dt-kebab-menu"
                                    role="menu"
                                    aria-label={`Opciones de ${member.fullName}`}
                                  >
                                    {/* ─── Opciones exclusivas del dueño mirándose a sí mismo ─── */}
                                    {isOwnerViewingSelf && (
                                      <>
                                        {/* Ver perfil profesional — si ya tiene uno creado */}
                                        {isProfessional && (
                                          <button
                                            className="dt-kebab-item"
                                            role="menuitem"
                                            onClick={() => {
                                              setOpenKebabId(null);
                                              handleViewProfile(member.professionalProfileId, member.fullName);
                                            }}
                                          >
                                            Ver mi perfil profesional
                                          </button>
                                        )}

                                        {/* Crear perfil profesional — si todavía no tiene uno */}
                                        {!isProfessional && (
                                          <button
                                            className="dt-kebab-item"
                                            role="menuitem"
                                            onClick={handleOwnerSelfEnrollFromKebab}
                                          >
                                            Crear mi perfil profesional
                                          </button>
                                        )}

                                        {/* Editar datos de la empresa — siempre disponible para el dueño */}
                                        <button
                                          className="dt-kebab-item"
                                          role="menuitem"
                                          onClick={() => {
                                            setOpenKebabId(null);
                                            navigate('/owner/company-settings');
                                          }}
                                        >
                                          Editar datos de la empresa
                                        </button>

                                        {/* Separador antes de opciones de rol (si las hay) */}
                                        {hasProfessional && (
                                          <div className="dt-kebab-separator" role="separator" />
                                        )}

                                        {/* Dejar de ser profesional — si el dueño se auto-promovió */}
                                        {hasProfessional && (
                                          <button
                                            className="dt-kebab-item"
                                            role="menuitem"
                                            onClick={() => handleRemoveRole(member, 'PROFESSIONAL')}
                                          >
                                            Dejar de ser profesional
                                          </button>
                                        )}
                                      </>
                                    )}

                                    {/* ─── Opciones para otros miembros (no es el propio dueño) ─── */}
                                    {!isOwnerViewingSelf && (
                                      <>
                                        {/* Opción: Quitar como profesional — solo si tiene ese rol */}
                                        {hasProfessional && (
                                          <button
                                            className="dt-kebab-item"
                                            role="menuitem"
                                            onClick={() => handleRemoveRole(member, 'PROFESSIONAL')}
                                          >
                                            Quitar como profesional
                                          </button>
                                        )}

                                        {/* Opción: Quitar como supervisor — solo si tiene ese rol */}
                                        {hasSupervisor && (
                                          <button
                                            className="dt-kebab-item"
                                            role="menuitem"
                                            onClick={() => handleRemoveRole(member, 'SUPERVISOR')}
                                          >
                                            Quitar como supervisor
                                          </button>
                                        )}

                                        {/* Separador — solo si hay opciones de rol Y habrá opción de eliminar */}
                                        {(hasProfessional || hasSupervisor) && !isOwnerRole && (
                                          <div className="dt-kebab-separator" role="separator" />
                                        )}

                                        {/* Opción: Eliminar del equipo — nunca para miembros con rol OWNER */}
                                        {!isOwnerRole && (
                                          <button
                                            className="dt-kebab-item dt-kebab-item--danger"
                                            role="menuitem"
                                            onClick={() => {
                                              setOpenKebabId(null);
                                              handleDeactivateMember(
                                                member.professionalProfileId || member.userAccountId,
                                                member.fullName
                                              );
                                            }}
                                          >
                                            Eliminar del equipo
                                          </button>
                                        )}
                                      </>
                                    )}
                                  </div>
                                )}
                              </div>
                            );
                          })()}
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}
            </>
          )}

          {/* ── Invitaciones enviadas — solo OWNER ── */}
          {canWrite && (
            <div className="dt-section">
              <h2 className="dt-section__title">Invitaciones enviadas</h2>

              {invitations.length === 0 ? (
                <div className="dt-empty" style={{ padding: '32px 20px' }}>
                  <p>No hay invitaciones enviadas todavía.</p>
                </div>
              ) : (
                <div className="dt-table-wrap">
                  <table className="dt-invitations-table">
                    <thead>
                      <tr>
                        <th>Correo</th>
                        <th>Estado</th>
                        <th>Enviada</th>
                        <th>Confirmación</th>
                        <th>Acciones</th>
                      </tr>
                    </thead>
                    <tbody>
                      {invitations.map((inv) => (
                        <tr key={inv.id}>
                          <td>{inv.inviteeEmail}</td>
                          <td>{getInvitationStatusBadge(inv.status)}</td>
                          <td>{formatDate(inv.createdAt)}</td>
                          <td>
                            {inv.status === 'ACCEPTED' && inv.acceptedAt
                              ? formatDate(inv.acceptedAt)
                              : inv.status === 'ACCEPTED'
                              ? <span style={{ color: 'var(--color-text-tertiary)' }}>Confirmada</span>
                              : <span style={{ color: 'var(--color-text-tertiary)' }}>—</span>}
                          </td>
                          <td>
                            {(inv.status === 'PENDING' || inv.status === 'ACCEPTED') && (
                              <button
                                className="dt-btn-text"
                                onClick={() => handleCancelInvitation(inv.id)}
                              >
                                Cancelar
                              </button>
                            )}
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </div>
          )}
        </>
      )}

      {/* ── Modal: invitar miembro ── */}
      <InviteProfessionalModal
        isOpen={isInviteModalOpen}
        onClose={() => setIsInviteModalOpen(false)}
        companyId={ownerCompany?.companyId}
        onSuccess={handleInvitationSuccess}
      />

      {/* ── Modal: perfil profesional ── */}
      <ProfessionalProfileModal
        isOpen={profileModal.isOpen}
        onClose={() => setProfileModal({ isOpen: false, professionalId: null, professionalName: '' })}
        professionalId={profileModal.professionalId}
        companyId={ownerCompany?.companyId}
        onEditAvailability={(professionalId, professionalName) => {
          /* El modal de perfil cerró (onClose lo llama antes de invocar este callback).
             Abrimos el modal de disponibilidad directamente.
             R-46: no pasamos allowsFullManagement aquí — defaultea false (conservador). */
          handleEditAvailability(professionalId, professionalName, false);
        }}
      />

      {/* ── Modal: horarios ocupados ── */}
      <ProfessionalScheduleModal
        isOpen={scheduleModal.isOpen}
        onClose={() =>
          setScheduleModal({ isOpen: false, professionalId: null, professionalName: '', refreshKey: 0 })
        }
        professionalId={scheduleModal.professionalId}
        professionalName={scheduleModal.professionalName}
        companyId={ownerCompany?.companyId}
        refreshKey={scheduleModal.refreshKey}
      />

      {/* ── Modal: editar disponibilidad ── */}
      <ProfessionalAvailabilityModal
        isOpen={availabilityModal.isOpen}
        onClose={() =>
          setAvailabilityModal({ isOpen: false, professionalId: null, professionalName: '', allowsFullManagement: false })
        }
        professionalId={availabilityModal.professionalId}
        professionalName={availabilityModal.professionalName}
        companyId={ownerCompany?.companyId}
        allowsFullManagement={availabilityModal.allowsFullManagement}
      />

      {/* ── Modal: gestionar servicios del profesional (V17) ── */}
      {servicesModal.isOpen && (
        <Modal
          isOpen={servicesModal.isOpen}
          onClose={handleCloseServicesModal}
          title={`Servicios — ${servicesModal.professionalName}`}
        >
          <div>
            {loadingServices ? (
              <LoadingSpinnerBlock size="md" minHeight="120px" padding="1rem" />
            ) : availableServices.length === 0 ? (
              <div className="dt-empty" style={{ padding: '24px' }}>
                <p>No hay servicios activos en la empresa.</p>
              </div>
            ) : (
              <>
                <p className="dt-modal-description">
                  Seleccioná los servicios que puede ofrecer este profesional.
                </p>
                <div className="dt-modal-services-list">
                  {availableServices.map((service) => {
                    const hasService = professionalServices.some((s) => s.id === service.id);
                    return (
                      <div key={service.id} className="dt-modal-service-item">
                        <label className="dt-modal-service-label">
                          <input
                            type="checkbox"
                            checked={hasService}
                            onChange={() => handleToggleService(service.id)}
                          />
                          <div className="dt-modal-service-info">
                            <span className="dt-modal-service-name">{service.name}</span>
                            {service.description && (
                              <span className="dt-modal-service-desc">{service.description}</span>
                            )}
                            <span className="dt-modal-service-detail">
                              {service.durationMinutes} min
                              {getPriceDisplay(service.prices) !== 'Precio a consultar'
                                ? ` — ${getPriceDisplay(service.prices)}`
                                : ''}
                            </span>
                          </div>
                        </label>
                      </div>
                    );
                  })}
                </div>
                <div className="dt-modal-footer">
                  <Button onClick={handleCloseServicesModal}>Cerrar</Button>
                </div>
              </>
            )}
          </div>
        </Modal>
      )}

      {/* ── Modal: confirmación de quitar rol PROFESSIONAL con turnos colgados (MEJORA-1) ── */}
      {/* Se abre cuando el miembro tiene upcomingAppointmentsCount > 0 y se intenta quitar el rol PROFESSIONAL.
          El owner elige qué hacer con los turnos antes de confirmar la acción. */}
      {showRemoveRoleModal && pendingRoleRemoval && (
        <div className="dt-confirm-overlay">
          <div className="dt-confirm-modal">
            <div className="dt-confirm-modal__header">
              {/* Icono de advertencia con color de token — igual al modal de remoción de servicio */}
              <AlertTriangle size={26} style={{ color: 'var(--color-warning)' }} />
              <h3 className="dt-confirm-modal__title">
                {pendingRoleRemoval.isCurrentUser
                  ? 'Dejás de ser profesional'
                  : `Quitar a ${pendingRoleRemoval.memberName} como profesional`}
              </h3>
            </div>

            <div className="dt-confirm-modal__body">
              <p>
                {pendingRoleRemoval.isCurrentUser
                  ? 'Tenés'
                  : `${pendingRoleRemoval.memberName} tiene`}{' '}
                <strong>{pendingRoleRemoval.upcomingCount}</strong> turno
                {pendingRoleRemoval.upcomingCount !== 1 ? 's' : ''} próximo
                {pendingRoleRemoval.upcomingCount !== 1 ? 's' : ''} asignado
                {pendingRoleRemoval.upcomingCount !== 1 ? 's' : ''} como profesional.
              </p>

              <div className="dt-confirm-modal__impact">
                <p className="dt-confirm-modal__impact-title">
                  <ClipboardList size={13} style={{ display: 'inline', marginRight: 4 }} />
                  ¿Qué pasa con esos turnos?
                </p>
                <p style={{ fontSize: '0.875rem', margin: '0.5rem 0 0 0' }}>
                  Los turnos quedarán sin profesional asignado y necesitarán reasignación manual
                  desde la agenda. Quitar el rol no cancela ni elimina los turnos automáticamente.
                </p>
              </div>

              <p className="dt-confirm-modal__note">Esta acción quita el rol de profesional de la empresa.</p>
            </div>

            <div className="dt-confirm-modal__actions">
              <button
                className="dt-confirm-modal__cancel"
                onClick={() => {
                  setShowRemoveRoleModal(false);
                  setPendingRoleRemoval(null);
                }}
              >
                Cancelar
              </button>
              <button
                className="dt-confirm-modal__submit"
                onClick={() => {
                  const { userAccountId, role } = pendingRoleRemoval;
                  setShowRemoveRoleModal(false);
                  setPendingRoleRemoval(null);
                  executeRemoveRole(userAccountId, role);
                }}
              >
                Sí, quitar rol
              </button>
            </div>
          </div>
        </div>
      )}

      {/* ── Modal: confirmación de remoción de servicio (V18) ── */}
      {showRemoveConfirmModal && pendingRemoval && servicesModal.professionalName && (
        <div className="dt-confirm-overlay">
          <div className="dt-confirm-modal">
            <div className="dt-confirm-modal__header">
              {/* Color del ícono de advertencia — usa la variable CSS de warning para consistencia con el design system */}
              <AlertTriangle size={26} style={{ color: 'var(--color-warning)' }} />
              <h3 className="dt-confirm-modal__title">Confirmar remoción de servicio</h3>
            </div>

            <div className="dt-confirm-modal__body">
              <p>
                Vas a remover el servicio <strong>"{pendingRemoval.serviceName}"</strong> de{' '}
                <strong>{servicesModal.professionalName}</strong>.
              </p>

              {pendingRemoval.previewData?.totalAffectedAppointments > 0 && (
                <div className="dt-confirm-modal__impact">
                  <p className="dt-confirm-modal__impact-title">
                    <ClipboardList size={13} style={{ display: 'inline', marginRight: 4 }} />
                    Impacto en turnos:
                  </p>
                  <ul className="dt-confirm-modal__impact-list">
                    <li>
                      <strong>{pendingRemoval.previewData.totalAffectedAppointments}</strong> turno(s) total afectado(s)
                    </li>
                    {pendingRemoval.previewData.deletedAvailableAppointments > 0 && (
                      <li>
                        <strong>{pendingRemoval.previewData.deletedAvailableAppointments}</strong> turno(s) sin reservas serán eliminados
                      </li>
                    )}
                    {pendingRemoval.previewData.orphanedReservedAppointments > 0 && (
                      <li className="dt-confirm-modal__impact-danger">
                        <AlertTriangle size={12} style={{ display: 'inline', marginRight: 3 }} />
                        <strong>{pendingRemoval.previewData.orphanedReservedAppointments}</strong> turno(s) con reservas quedarán sin profesional asignado y requerirán reasignación manual
                      </li>
                    )}
                  </ul>
                </div>
              )}

              {(!pendingRemoval.previewData || pendingRemoval.previewData.totalAffectedAppointments === 0) && (
                <div className="dt-confirm-modal__safe">
                  <p>Este profesional no tiene turnos agendados con este servicio.</p>
                </div>
              )}

              <p className="dt-confirm-modal__note">Esta acción no se puede deshacer fácilmente.</p>
            </div>

            <div className="dt-confirm-modal__actions">
              <button
                className="dt-confirm-modal__cancel"
                onClick={() => {
                  setShowRemoveConfirmModal(false);
                  setPendingRemoval(null);
                }}
              >
                Cancelar
              </button>
              <button className="dt-confirm-modal__submit" onClick={handleConfirmRemoveService}>
                Sí, remover servicio
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

export default DashboardTeam;
