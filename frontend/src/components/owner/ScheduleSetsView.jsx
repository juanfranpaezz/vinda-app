import React, { useState } from 'react';
import { useScheduleSets } from '../../hooks/useScheduleSets';
import ScheduleSetCard from './ScheduleSetCard';
import ScheduleSetFormModal from './ScheduleSetFormModal';
import { 
  duplicateScheduleSet, 
  activateScheduleSet, 
  deactivateScheduleSet,
  deleteScheduleSet 
} from '../../services/api/scheduleSetAPI';
import { showToast } from '../../utils/showToast';
import { showConfirm } from '../../utils/showConfirm';
import { LoadingSpinnerBlock } from '../ui/LoadingSpinner';
import './ScheduleSetsView.css';

/**
 * Vista principal de Horarios Agrupados
 * Layout de 2 columnas: Lista de tarjetas (izq) + Detalle/Calendario (der)
 */
const ScheduleSetsView = ({ 
  professionalId, 
  companyId, 
  onClose,
  availableProfessionals = [],
  onProfessionalSelect 
}) => {
  const { scheduleSets, isLoading, isError, mutate } = useScheduleSets(professionalId, companyId);
  const [selectedSet, setSelectedSet] = useState(null);
  const [showFormModal, setShowFormModal] = useState(false);
  const [editingSet, setEditingSet] = useState(null);

  // Validación: Si no hay professionalId
  if (!professionalId) {
    return (
      <div className="schedule-sets-view">
        <div className="empty-state-centered">
          <div className="empty-icon"></div>
          <h4>Aún no hay horarios agrupados cargados</h4>
        </div>
      </div>
    );
  }

  // Handlers
  const handleCreate = () => {
    setEditingSet(null);
    setShowFormModal(true);
  };

  const handleEdit = (scheduleSet) => {
    setEditingSet(scheduleSet);
    setShowFormModal(true);
  };

  const handleDuplicate = async (scheduleSet) => {
    const newName = prompt('Nombre para el conjunto duplicado:', `${scheduleSet.name} (copia)`);
    if (!newName) return;

    try {
      await duplicateScheduleSet(scheduleSet.id, professionalId, companyId, newName);
      mutate();
      showToast('Conjunto duplicado exitosamente', 'success');
    } catch (error) {
      showToast('Error al duplicar: ' + (error.response?.data?.message || error.message), 'error');
    }
  };

  const handleToggleActive = async (scheduleSet) => {
    try {
      if (scheduleSet.isActive) {
        await deactivateScheduleSet(scheduleSet.id, professionalId, companyId);
      } else {
        await activateScheduleSet(scheduleSet.id, professionalId, companyId);
      }
      mutate();
    } catch (error) {
      showToast('Error al cambiar estado: ' + (error.response?.data?.message || error.message), 'error');
    }
  };

  const handleDelete = async (scheduleSet) => {
    if (!await showConfirm(`¿Estás seguro de eliminar "${scheduleSet.name}"? Esto eliminará todos los horarios asociados.`, { title: 'Eliminar conjunto', confirmText: 'Eliminar', danger: true })) {
      return;
    }

    try {
      await deleteScheduleSet(scheduleSet.id, professionalId, companyId);
      mutate();
      if (selectedSet?.id === scheduleSet.id) {
        setSelectedSet(null);
      }
      showToast('Conjunto eliminado exitosamente', 'success');
    } catch (error) {
      showToast('Error al eliminar: ' + (error.response?.data?.message || error.message), 'error');
    }
  };

  const handleFormSuccess = () => {
    mutate(); // Refrescar lista
    setShowFormModal(false);
  };

  // Loading state
  if (isLoading) {
    return (
      <div className="schedule-sets-view">
        <div className="loading-container">
          <LoadingSpinnerBlock minHeight="200px" />
        </div>
      </div>
    );
  }

  // Error state
  if (isError) {
    return (
      <div className="schedule-sets-view">
        <div className="error-container">
          <p> Error al cargar horarios agrupados</p>
          <button onClick={() => mutate()}>Reintentar</button>
        </div>
      </div>
    );
  }

  return (
    <>
      <div className="schedule-sets-view">
        {/* Header */}
        <div className="view-header">
          <div>
            <h2>Horarios Agrupados</h2>
            <p className="subtitle">
              Gestiona patrones recurrentes de horarios para una configuración más eficiente
            </p>
          </div>
          <div className="header-actions">
            <button className="btn-primary" onClick={handleCreate}>
               Nuevo Grupo
            </button>
            {onClose && (
              <button className="btn-secondary" onClick={onClose}>
                ← Volver
              </button>
            )}
          </div>
        </div>

        {/* Two Column Layout */}
        <div className="two-column-layout">
          {/* Left Panel: List of Schedule Sets */}
          <div className="left-panel">
            <div className="panel-header">
              <h3>Mis Grupos ({scheduleSets.length})</h3>
            </div>
            
            {scheduleSets.length === 0 ? (
              <div className="empty-state">
                <div className="empty-icon"></div>
                <h4>No hay horarios agrupados</h4>
                <p>Crea tu primer grupo para comenzar</p>
                <button className="btn-primary" onClick={handleCreate}>
                  Crear Primer Grupo
                </button>
              </div>
            ) : (
              <div className="schedule-sets-list">
                {scheduleSets.map(set => (
                  <ScheduleSetCard
                    key={set.id}
                    scheduleSet={set}
                    isSelected={selectedSet?.id === set.id}
                    onClick={setSelectedSet}
                    onEdit={handleEdit}
                    onDuplicate={handleDuplicate}
                    onToggleActive={handleToggleActive}
                    onDelete={handleDelete}
                  />
                ))}
              </div>
            )}
          </div>

          {/* Right Panel: Detail/Calendar */}
          <div className="right-panel">
            {selectedSet ? (
              <div className="detail-view">
                <div className="detail-header">
                  <h3>{selectedSet.name}</h3>
                  <button 
                    className="btn-icon" 
                    onClick={() => setSelectedSet(null)}
                    title="Cerrar"
                  >
                    
                  </button>
                </div>

                {selectedSet.description && (
                  <p className="detail-description">{selectedSet.description}</p>
                )}

                <div className="detail-info">
                  <div className="info-row">
                    <span className="label">Estado:</span>
                    <span className={`badge ${selectedSet.isActive ? 'active' : 'inactive'}`}>
                      {selectedSet.isActive ? 'Activo' : 'Inactivo'}
                    </span>
                  </div>
                  <div className="info-row">
                    <span className="label">Tipo de Recurrencia:</span>
                    <span>{selectedSet.recurrenceType}</span>
                  </div>
                  <div className="info-row">
                    <span className="label">Duración de Turno:</span>
                    <span>{selectedSet.slotDurationMinutes} minutos</span>
                  </div>
                  <div className="info-row">
                    <span className="label">Descanso entre Turnos:</span>
                    <span>{selectedSet.breakBetweenSlotsMinutes} minutos</span>
                  </div>
                  {selectedSet.lunchBreakStart && (
                    <div className="info-row">
                      <span className="label">Pausa de Almuerzo:</span>
                      <span>
                        {selectedSet.lunchBreakStart} - {selectedSet.lunchBreakEnd}
                      </span>
                    </div>
                  )}
                  <div className="info-row">
                    <span className="label">Válido Desde:</span>
                    <span>{new Date(selectedSet.validFrom).toLocaleDateString('es-AR')}</span>
                  </div>
                  {selectedSet.validUntil && (
                    <div className="info-row">
                      <span className="label">Válido Hasta:</span>
                      <span>{new Date(selectedSet.validUntil).toLocaleDateString('es-AR')}</span>
                    </div>
                  )}
                  <div className="info-row">
                    <span className="label">Horarios Generados:</span>
                    <span className="highlight">{selectedSet.totalSchedules || 0}</span>
                  </div>
                </div>

              </div>
            ) : (
              <div className="empty-detail">
                <div className="empty-icon"></div>
                <h4>Seleccioná un grupo</h4>
                <p>Hacé clic en una tarjeta de la izquierda para ver sus detalles</p>
              </div>
            )}
          </div>
        </div>
      </div>

      {/* Form Modal */}
      <ScheduleSetFormModal
        isOpen={showFormModal}
        onClose={() => setShowFormModal(false)}
        professionalId={professionalId}
        companyId={companyId}
        editingScheduleSet={editingSet}
        onSuccess={handleFormSuccess}
      />
    </>
  );
};

export default ScheduleSetsView;
