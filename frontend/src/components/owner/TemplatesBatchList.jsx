import React, { useMemo } from 'react';
import { Trash2 } from 'lucide-react';
import { ownerAPI } from '../../services/api/ownerAPI';
import { showToast } from '../../utils/showToast';
import { showConfirm } from '../../utils/showConfirm';
import logger from '../../utils/logger';
import './TemplatesBatchList.css';

/**
 * Componente para mostrar templates agrupados por lote (batch)
 * con opción de eliminar lotes completos.
 */
const TemplatesBatchList = ({ templates, onDelete }) => {
  // Agrupar templates por batchId
  const batchesMap = useMemo(() => {
    const map = new Map();
    
    templates.forEach(template => {
      const batchId = template.batchId || `solo-${template.id}`;
      
      if (!map.has(batchId)) {
        map.set(batchId, {
          batchId,
          batchName: template.batchName || 'Sin nombre',
          batchCreatedAt: template.batchCreatedAt,
          templates: []
        });
      }
      
      map.get(batchId).templates.push(template);
    });
    
    // Convertir a array y ordenar por fecha de creación (más reciente primero)
    return Array.from(map.values()).sort((a, b) => {
      const dateA = a.batchCreatedAt ? new Date(a.batchCreatedAt) : new Date(0);
      const dateB = b.batchCreatedAt ? new Date(b.batchCreatedAt) : new Date(0);
      return dateB - dateA;
    });
  }, [templates]);

  const handleDeleteBatch = async (batch) => {
    if (!await showConfirm(`¿Eliminar el lote "${batch.batchName}" con ${batch.templates.length} horario(s)?`, { title: 'Eliminar lote', confirmText: 'Eliminar', danger: true })) {
      return;
    }

    try {
      const roomId = batch.templates[0].roomId;
      // ARQUITECTURA SIMPLIFICADA: Eliminar appointments del batch
      await ownerAPI.deleteRoomAppointmentsBatch(roomId, batch.batchId);
      showToast('Lote eliminado exitosamente', 'success');
      if (onDelete) onDelete();
    } catch (error) {
      logger.error('Error deleting batch', error);
      showToast('Error al eliminar el lote: ' + error.message, 'error');
    }
  };

  const formatDate = (dateStr) => {
    if (!dateStr) return 'Fecha desconocida';
    return new Date(dateStr).toLocaleString('es-AR', {
      day: '2-digit',
      month: '2-digit',
      year: 'numeric',
      hour: '2-digit',
      minute: '2-digit'
    });
  };

  const getDayName = (weekday) => {
    const days = ['', 'Lunes', 'Martes', 'Miércoles', 'Jueves', 'Viernes', 'Sábado', 'Domingo'];
    return days[weekday] || weekday;
  };

  if (batchesMap.length === 0) {
    return (
      <div className="batches-empty">
        <p>No hay horarios configurados</p>
      </div>
    );
  }

  return (
    <div className="batches-list">
      {batchesMap.map((batch) => (
        <div key={batch.batchId} className="batch-card">
          <div className="batch-header">
            <div className="batch-info">
              <h4 className="batch-title">{batch.batchName}</h4>
              <span className="batch-meta">
                {formatDate(batch.batchCreatedAt)} · {batch.templates.length} horario{batch.templates.length !== 1 ? 's' : ''}
              </span>
            </div>
            <button
              className="batch-delete-btn"
              onClick={() => handleDeleteBatch(batch)}
              title="Eliminar lote completo"
            >
              <Trash2 className="vinda-icon" size={16} /> Eliminar Lote
            </button>
          </div>

          <div className="batch-templates">
            {batch.templates.map((template) => (
              <div key={template.id} className="template-item">
                <div className="template-days">
                  {template.daysOfWeek.map(day => (
                    <span key={day} className="day-badge">
                      {getDayName(day)}
                    </span>
                  ))}
                </div>
                <div className="template-time">
                  {template.startTime} - {template.endTime}
                </div>
                <div className="template-details">
                  <span>Turnos de {template.slotDurationMinutes} min</span>
                  <span>·</span>
                  <span>Vigencia: {template.validFrom} al {template.validUntil}</span>
                </div>
              </div>
            ))}
          </div>
        </div>
      ))}
    </div>
  );
};

export default TemplatesBatchList;

