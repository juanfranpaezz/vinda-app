import React, { useState, useEffect } from 'react';
import { useAuth } from '../../state/AuthContext';
import { ownerAPI } from '../../services/api/ownerAPI';
import AddBranchModal from '../../components/owner/AddBranchModal';
import EditBranchModal from '../../components/owner/EditBranchModal';
import AddRoomModal from '../../components/owner/AddRoomModal';
import EditRoomModal from '../../components/owner/EditRoomModal';
import RoomScheduleModal from '../../components/owner/RoomScheduleModal';
import { showToast } from '../../utils/showToast';
import { showConfirm } from '../../utils/showConfirm';
import { Home, Smartphone, Calendar, Pencil, Trash2, MapPin, Building2, Map, Globe, Ban } from 'lucide-react';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import ErrorMessage from '../../components/ui/ErrorMessage';
import logger from '../../utils/logger';
import './DashboardBranches.css';

/**
 * Dashboard de sucursales para el owner.
 * 
 * Muestra:
 * - Lista de sucursales actuales
 * - Botón para agregar nueva sucursal
 * - Información de cada sucursal: nombre, dirección, salas
 * - Tarjeta expandible con detalles completos
 * - Acciones: Editar, Desactivar, Agregar Sala
 */
const DashboardBranches = () => {
  const { user, currentCompany, currentRole, userRoles, loadUserRoles } = useAuth();
  const [branches, setBranches] = useState([]);
  const [loading, setLoading] = useState(true);
  const [isAddBranchModalOpen, setIsAddBranchModalOpen] = useState(false);
  // mode de apertura del modal: 'branch' (sucursal física) | 'virtual' (sala virtual).
  // CEO Q1 2026-05-10: misma sección estética, 2 botones distintos que pre-configuran el tipo.
  const [addBranchMode, setAddBranchMode] = useState('branch');
  const [editModal, setEditModal] = useState({ isOpen: false, branchId: null });
  const [addRoomModal, setAddRoomModal] = useState({ isOpen: false, branchId: null, branchName: '' });
  const [editRoomModal, setEditRoomModal] = useState({ isOpen: false, branchId: null, room: null });
  const [scheduleModal, setScheduleModal] = useState({ isOpen: false, room: null });
  const [expandedBranchId, setExpandedBranchId] = useState(null);
  const [error, setError] = useState(null);

  // Los supervisores pueden ver pero no crear/editar/eliminar
  const canWrite = currentRole === 'OWNER';

  /**
   * REFACTOR B-BE-1 (2026-05-30): helper para enriquecer el `room` con companyId + branchId
   * antes de pasarlo a RoomScheduleModal. El RoomPublicDTO del backend NO trae esos campos
   * (es público y minimal), pero el viewer dinámico necesita ambos para invocar el endpoint
   * público /api/public/companies/{cid}/branches/{bid}/rooms/{rid}/availability.
   *
   * Por qué se hace acá (no en el modal): el modal no tiene acceso natural al `branch` —
   * recibe solo `room`. Acá tenemos la branch en scope al iterar branches.
   */
  const openScheduleModalForRoom = (room, branch) => {
    setScheduleModal({
      isOpen: true,
      room: {
        ...room,
        companyId: branch?.company?.id ?? currentCompany?.companyId,
        branchId: branch?.id,
      },
    });
  };

  //  FIX: Usar currentCompany del contexto actual
  const ownerCompany = currentCompany || userRoles?.companies?.[0];

  /**
   *  FIX: Recargar roles si no hay empresa pero el usuario está autenticado
   */
  useEffect(() => {
    if (user && !ownerCompany && userRoles?.companies?.length === 0) {
      logger.debug('[DashboardBranches] No hay empresa actual, recargando roles...');
      loadUserRoles();
    }
  }, [user, ownerCompany, userRoles?.companies?.length, loadUserRoles]);

  /**
   * Carga sucursales.
   */
  useEffect(() => {
    if (ownerCompany) {
      loadData();
    }
  }, [ownerCompany]);

  const loadData = async () => {
    setLoading(true);
    setError(null);

    try {
      // Cargar sucursales de la empresa
      const branchesResponse = await ownerAPI.getBranches();

      //  FILTRO ADICIONAL: Filtrar solo sucursales activas (por si el backend devuelve alguna inactiva)
      const activeBranches = (branchesResponse || []).filter(branch => branch.isActive !== false);
      setBranches(activeBranches);
    } catch (err) {
      logger.error('Error loading branches', err);
      setError('Error al cargar las sucursales');
    } finally {
      setLoading(false);
    }
  };

  /**
   * Maneja agregar nueva sucursal física.
   */
  const handleAddBranch = () => {
    setAddBranchMode('branch');
    setIsAddBranchModalOpen(true);
  };

  /**
   * Maneja agregar sala virtual (sucursal con isVirtual=true + meetingUrl).
   */
  const handleAddVirtualRoom = () => {
    setAddBranchMode('virtual');
    setIsAddBranchModalOpen(true);
  };

  /**
   * Maneja éxito al crear sucursal.
   */
  const handleBranchSuccess = (newBranch) => {
    // Recargar la lista completa
    loadData();
  };

  /**
   * Maneja expandir/colapsar tarjeta de sucursal.
   */
  const handleToggleExpand = (branchId) => {
    setExpandedBranchId(expandedBranchId === branchId ? null : branchId);
  };

  /**
   * Maneja editar sucursal.
   */
  const handleEditBranch = (branchId, e) => {
    e.stopPropagation(); // Evitar que se expanda la tarjeta
    setEditModal({ isOpen: true, branchId });
  };

  /**
   * Maneja éxito al editar sucursal.
   */
  const handleEditSuccess = () => {
    // Recargar la lista completa
    loadData();
  };

  /**
   * Maneja desactivar sucursal.
   */
  const handleDeactivateBranch = async (branchId, branchName, e) => {
    e.stopPropagation(); // Evitar que se expanda la tarjeta

    // Issue 3 (CEO 2026-05-15): copy diferenciado — "sala virtual" vs "sucursal" en el confirm.
    // CEO literal: "que no aparezca la palabra sucursal en ningun lado" para salas virtuales.
    const branch = branches.find(b => b.id === branchId);
    const isVirtual = branch?.isVirtual;
    const entityName = isVirtual ? 'sala virtual' : 'sucursal';

    const warningMessage = isVirtual
      ? `¿Estás seguro de que querés eliminar la sala virtual "${branchName}"?\n\n` +
        ` ADVERTENCIA:\n` +
        `• Se eliminarán TODOS los horarios de esta sala\n` +
        `• Se desasignarán TODOS los profesionales asignados\n` +
        `• NO se puede eliminar si hay turnos guardados\n\n` +
        `Esta acción no se puede deshacer.`
      : `¿Estás seguro de que querés eliminar la sucursal "${branchName}"?\n\n` +
        ` ADVERTENCIA:\n` +
        `• Se eliminarán TODAS las salas de esta sucursal\n` +
        `• Se eliminarán TODOS los horarios disponibles de todas las salas\n` +
        `• Se desasignarán TODOS los profesionales de estas salas\n` +
        `• NO se pueden eliminar sucursales que tengan turnos guardados (confirmados, pendientes, completados)\n\n` +
        `Esta acción no se puede deshacer.`;

    const confirmTitle = isVirtual ? 'Eliminar sala virtual' : 'Eliminar sucursal';

    if (!await showConfirm(warningMessage, { title: confirmTitle, confirmText: 'Eliminar', danger: true })) {
      return;
    }

    try {
      await ownerAPI.deleteBranch(branchId);
      const successMsg = isVirtual
        ? 'Sala virtual eliminada correctamente.'
        : 'Sucursal eliminada correctamente. Todas las salas, horarios disponibles y asignaciones fueron eliminadas.';
      showToast(successMsg, 'success');
      loadData();
    } catch (err) {
      logger.error('Error deleting branch', err);
      // Bug fix 2026-05-17: el ApiError del backend coloca el mensaje específico en
      // `data.message` (ej: "No se puede eliminar porque tiene 3 turno(s) guardado(s)...").
      // `data.error` tiene solo el label genérico ("Datos inválidos") — no sirve como mensaje user-facing.
      // Prioridad: data.message > data.error > err.message > fallback criollo.
      const errorMessage = err.response?.data?.message || err.response?.data?.error || err.message || `Error al eliminar la ${entityName}`;
      showToast(errorMessage, 'error');
    }
  };

  /**
   * Maneja eliminar sala.
   */
  const handleDeleteRoom = async (branchId, roomId, roomName, e) => {
    e.stopPropagation(); // Evitar que se expanda la tarjeta
    
    const warningMessage = `¿Estás seguro de que quieres eliminar la sala "${roomName}"?\n\n` +
      ` ADVERTENCIA:\n` +
      `• Se eliminarán TODOS los horarios disponibles de esta sala\n` +
      `• Se desasignarán TODOS los profesionales de esta sala\n` +
      `• NO se pueden eliminar salas que tengan turnos guardados (confirmados, pendientes, completados)\n\n` +
      `Esta acción no se puede deshacer.`;
    
    if (!await showConfirm(warningMessage, { title: 'Eliminar sala', confirmText: 'Eliminar', danger: true })) {
      return;
    }

    try {
      await ownerAPI.deleteRoom(branchId, roomId);
      showToast('Sala eliminada correctamente. Todos los horarios disponibles y asignaciones fueron eliminados.', 'success');
      loadData();
    } catch (err) {
      logger.error('Error deleting room', err);
      // Bug fix 2026-05-17: misma corrección que en handleDeactivateBranch — mensaje específico
      // del backend está en `data.message`, no en el label genérico `data.error`.
      const errorMessage = err.response?.data?.message || err.response?.data?.error || err.message || 'Error al eliminar la sala';
      showToast(errorMessage, 'error');
    }
  };

  /**
   * Maneja agregar sala a sucursal.
   */
  const handleAddRoom = (branchId, branchName, e) => {
    e.stopPropagation(); // Evitar que se expanda la tarjeta
    setAddRoomModal({ isOpen: true, branchId, branchName });
  };

  /**
   * Maneja éxito al crear sala.
   */
  const handleRoomSuccess = () => {
    // Recargar la lista completa
    loadData();
  };

  /**
   * Maneja editar sala.
   */
  const handleEditRoom = (branchId, room, e) => {
    e.stopPropagation(); // Evitar que se expanda la tarjeta
    setEditRoomModal({ isOpen: true, branchId, room });
  };

  /**
   * Maneja éxito al editar sala.
   */
  const handleEditRoomSuccess = () => {
    // Recargar la lista completa
    loadData();
  };

  if (!ownerCompany) {
    return (
      <div className="dashboard-branches">
        <div className="empty-state">
          <h2>No tenés empresas registradas</h2>
          <p>Creá una empresa para gestionar sucursales</p>
        </div>
      </div>
    );
  }

  return (
    <div className="dashboard-branches">
      {/* Header */}
      <div className="dashboard-header">
        <div>
          <h1 className="dashboard-title">Sucursales</h1>
          <p className="dashboard-subtitle">
            Gestiona las sucursales de {ownerCompany.companyName}
          </p>
        </div>

        {canWrite && (
          <div className="branch-header-actions">
            <button
              className="btn btn-primary"
              onClick={handleAddBranch}
            >
              + Agregar Sucursal
            </button>
            <button
              className="btn btn-secondary"
              onClick={handleAddVirtualRoom}
              title="Crea una sala sin dirección física con link de Zoom, Meet o Teams"
            >
              + Crear Sala Virtual
            </button>
          </div>
        )}
        {!canWrite && (
          <span className="branch-note">
            Vista de supervisión (solo lectura)
          </span>
        )}
      </div>

      {error && <ErrorMessage message={error} onRetry={loadData} />}

      {loading ? (
        <div className="loading-state">
          <LoadingSpinnerBlock minHeight="280px" />
        </div>
      ) : (
        <>
          {/* Sección: Sucursales Actuales */}
          <section className="dashboard-section">
            <h2 className="section-title">Sucursales Actuales</h2>

            {branches.length === 0 ? (
              <div className="empty-section">
                <p>Aún no hay sucursales en esta empresa.</p>
                <p className="text-muted">
                  Usa el botón "Agregar Nueva Sucursal" para crear tu primera sucursal.
                </p>
              </div>
            ) : (
              <div className="branches-grid">
                {branches.map(branch => (
                  <div
                    key={branch.id}
                    className={`branch-card ${
                      // Issue 4 (CEO 2026-05-14): las salas virtuales son top-level y NO se expanden.
                      // Solo las sucursales presenciales pueden expandirse para mostrar sub-salas.
                      !branch.isVirtual && expandedBranchId === branch.id ? 'branch-card-expanded' : ''
                    } ${
                      // branch-card--virtual quita cursor-pointer y hover expand visual (sala no clickeable).
                      branch.isVirtual ? 'branch-card--virtual' : ''
                    }`}
                    onClick={() => !branch.isVirtual && handleToggleExpand(branch.id)}
                  >
                    {/* Vista compacta — igual para presenciales y virtuales */}
                    <div className="branch-header">
                      <div className="branch-info">
                        <h3 className="branch-name">
                          {branch.name}
                          {branch.isVirtual && (
                            <span className="badge badge-info">Sala Virtual</span>
                          )}
                        </h3>

                        {!branch.isVirtual && branch.address && (
                          <p className="branch-address">
                            <MapPin className="vinda-icon branch-icon--va" size={13} /> {branch.address}
                            {branch.city && `, ${branch.city}`}
                            {branch.state && `, ${branch.state}`}
                            {branch.country && `, ${branch.country}`}
                          </p>
                        )}

                        {/* meetingUrl visible en compacto para salas virtuales.
                            Issue 4 (CEO 2026-05-14): las virtuales no se expanden, entonces el link
                            debe ser visible desde la vista compacta sin necesidad de click. */}
                        {branch.isVirtual && branch.meetingUrl && (
                          <p className="branch-address">
                            <a
                              href={branch.meetingUrl}
                              target="_blank"
                              rel="noopener noreferrer"
                              onClick={(e) => e.stopPropagation()}
                              title="Abrir link de la sala"
                            >
                              {branch.meetingUrl}
                            </a>
                          </p>
                        )}

                        {/* Contador de salas: solo para sucursales presenciales */}
                        {!branch.isVirtual && (
                          <div className="branch-stats">
                            <span className="stat-item">
                              <Home className="vinda-icon" size={14} /> {branch.rooms?.length || 0} salas
                            </span>
                          </div>
                        )}
                      </div>
                    </div>

                    {/* Vista expandida — SOLO para sucursales presenciales.
                        Issue 4 (CEO 2026-05-14): las salas virtuales son la sala en sí,
                        no contienen sub-salas. Sin desplegable para virtuales. */}
                    {!branch.isVirtual && expandedBranchId === branch.id && (
                      <div className="branch-expanded-content">
                        <div className="branch-details">
                          <h4 className="details-title">Información</h4>

                          {branch.address && (
                            <p className="detail-row">
                              <span className="detail-label"><MapPin className="vinda-icon" size={14} /> Dirección:</span>
                              <span className="detail-value">{branch.address}</span>
                            </p>
                          )}

                          {branch.city && (
                            <p className="detail-row">
                              <span className="detail-label"><Building2 className="vinda-icon" size={14} /> Ciudad:</span>
                              <span className="detail-value">{branch.city}</span>
                            </p>
                          )}

                          {branch.state && (
                            <p className="detail-row">
                              <span className="detail-label"><Map className="vinda-icon" size={14} /> Provincia:</span>
                              <span className="detail-value">{branch.state}</span>
                            </p>
                          )}

                          {branch.country && (
                            <p className="detail-row">
                              <span className="detail-label"><Globe className="vinda-icon" size={14} /> País:</span>
                              <span className="detail-value">{branch.country}</span>
                            </p>
                          )}

                          {branch.phone && (
                            <p className="detail-row">
                              <span className="detail-label"><Smartphone className="vinda-icon" size={14} /> Teléfono:</span>
                              <span className="detail-value">{branch.phone}</span>
                            </p>
                          )}

                          <p className="detail-row">
                            <span className="detail-label">Estado:</span>
                            <span className="detail-value">
                              {branch.isActive ? (
                                <span className="badge badge-success">Activa</span>
                              ) : (
                                <span className="badge badge-secondary">Inactiva</span>
                              )}
                            </span>
                          </p>
                        </div>

                        {/* Sub-salas de la sucursal presencial (consultorios, etc.) */}
                        <div className="branch-rooms">
                          <div className="rooms-header">
                            <h4 className="details-title">Salas ({branch.rooms?.length || 0})</h4>
                            {canWrite && (
                              <button
                                className="btn btn-small btn-secondary"
                                onClick={(e) => handleAddRoom(branch.id, branch.name, e)}
                              >
                                + Agregar Sala
                              </button>
                            )}
                          </div>

                          {branch.rooms && branch.rooms.length > 0 ? (
                            <div className="rooms-list">
                              {branch.rooms.map((room) => (
                                <div key={room.id} className="room-item">
                                  <div className="room-header-inline">
                                    <h5 className="room-name">{room.name}</h5>
                                    {room.isActive ? (
                                      <span className="badge badge-success badge-small">Activa</span>
                                    ) : (
                                      <span className="badge badge-secondary badge-small">Inactiva</span>
                                    )}
                                  </div>

                                  {room.description && (
                                    <p className="room-description">{room.description}</p>
                                  )}

                                  {room.capacity && (
                                    <p className="room-capacity">
                                      Capacidad: {room.capacity} personas
                                    </p>
                                  )}

                                  <div className="room-actions">
                                    <button
                                      className="btn btn-schedule"
                                      onClick={(e) => {
                                        e.stopPropagation();
                                        // REFACTOR B-BE-1 (2026-05-30): enrich room with companyId/branchId
                                        // for the dynamic viewer (it calls the public availability endpoint).
                                        openScheduleModalForRoom(room, branch);
                                      }}
                                    >
                                      <Calendar className="vinda-icon" size={14} /> Gestionar Horarios
                                    </button>
                                    {canWrite && (
                                      <button
                                        className="btn-icon btn-icon-edit"
                                        title="Editar sala"
                                        onClick={(e) => handleEditRoom(branch.id, room, e)}
                                      >
                                        <Pencil className="vinda-icon" size={16} />
                                      </button>
                                    )}
                                    {canWrite && (
                                      <button
                                        className="btn-icon btn-icon-danger"
                                        title="Eliminar sala"
                                        onClick={(e) => handleDeleteRoom(branch.id, room.id, room.name, e)}
                                      >
                                        <Trash2 className="vinda-icon" size={16} />
                                      </button>
                                    )}
                                  </div>
                                </div>
                              ))}
                            </div>
                          ) : (
                            <div className="empty-rooms">
                              <p>No hay salas configuradas</p>
                            </div>
                          )}
                        </div>
                      </div>
                    )}

                    {/* Acciones — solo visibles para OWNER */}
                    {canWrite && (
                      <div className="branch-actions">
                        {/* Issue 1 (CEO 2026-05-15): botón "Gestionar Horarios" para salas virtuales.
                            Q1=A: abre RoomScheduleModal con branch.rooms[0] — la "Sala Principal"
                            creada automáticamente al crear el branch (BranchServiceImpl.java:82-93).
                            El dueño no ve la Room interna; solo ve este botón como punto de entrada. */}
                        {branch.isVirtual && (
                          <button
                            className="btn btn-schedule"
                            title="Gestionar horarios de la sala virtual"
                            disabled={!branch.rooms || branch.rooms.length === 0}
                            onClick={(e) => {
                              e.stopPropagation();
                              if (branch.rooms && branch.rooms.length > 0) {
                                // REFACTOR B-BE-1 (2026-05-30): same enrichment as physical room button.
                                openScheduleModalForRoom(branch.rooms[0], branch);
                              }
                            }}
                          >
                            <Calendar className="vinda-icon" size={14} /> Horarios
                          </button>
                        )}
                        <button
                          className="btn-icon"
                          title={branch.isVirtual ? 'Editar sala virtual' : 'Editar sucursal'}
                          onClick={(e) => handleEditBranch(branch.id, e)}
                        >
                          <Pencil className="vinda-icon" size={16} />
                        </button>
                        {/* Issue 2 (CEO 2026-05-15, Q2=A): mantener ícono Ban para sala virtual.
                            Ban es semánticamente correcto — elimina el branch (sala), no una sub-sala. */}
                        <button
                          className="btn-icon btn-icon-danger"
                          title={branch.isVirtual ? 'Eliminar sala virtual' : 'Eliminar sucursal'}
                          onClick={(e) => handleDeactivateBranch(branch.id, branch.name, e)}
                        >
                          <Ban className="vinda-icon" size={16} />
                        </button>
                      </div>
                    )}
                  </div>
                ))}
              </div>
            )}
          </section>
        </>
      )}

      {/* Modal para agregar sucursal o sala virtual.
          mode='branch' → sucursal física. mode='virtual' → sala virtual con meetingUrl.
          Mismo componente, misma sección visual (CEO Q1 2026-05-10). */}
      <AddBranchModal
        isOpen={isAddBranchModalOpen}
        onClose={() => setIsAddBranchModalOpen(false)}
        companyId={ownerCompany?.companyId}
        onSuccess={handleBranchSuccess}
        mode={addBranchMode}
      />

      {/* Modal de editar sucursal */}
      <EditBranchModal
        isOpen={editModal.isOpen}
        onClose={() => setEditModal({ isOpen: false, branchId: null })}
        branchId={editModal.branchId}
        onSuccess={handleEditSuccess}
      />

      {/* Modal de agregar sala */}
      <AddRoomModal
        isOpen={addRoomModal.isOpen}
        onClose={() => setAddRoomModal({ isOpen: false, branchId: null, branchName: '' })}
        branchId={addRoomModal.branchId}
        branchName={addRoomModal.branchName}
        onSuccess={handleRoomSuccess}
      />

      {/* Modal de editar sala */}
      <EditRoomModal
        isOpen={editRoomModal.isOpen}
        onClose={() => setEditRoomModal({ isOpen: false, branchId: null, room: null })}
        branchId={editRoomModal.branchId}
        room={editRoomModal.room}
        onSuccess={handleEditRoomSuccess}
      />

      {/* Modal de gestión de horarios de sala */}
      <RoomScheduleModal
        isOpen={scheduleModal.isOpen}
        onClose={() => setScheduleModal({ isOpen: false, room: null })}
        room={scheduleModal.room}
      />
    </div>
  );
};

export default DashboardBranches;
