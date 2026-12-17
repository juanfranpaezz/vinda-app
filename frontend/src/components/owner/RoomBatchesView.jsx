import React, { useState, useEffect } from 'react';
import { Package } from 'lucide-react';
import { ownerAPI } from '../../services/api/ownerAPI';
import { showToast } from '../../utils/showToast';
import { showConfirm } from '../../utils/showConfirm';
import logger from '../../utils/logger';
import BatchCard from './BatchCard';
import BatchEditModal from './BatchEditModal';
import { LoadingSpinnerBlock } from '../ui/LoadingSpinner';
import './RoomBatchesView.css';

/**
 * Vista de batches agrupados de una sala.
 * Muestra todos los conjuntos de horarios creados con sus características.
 */
const RoomBatchesView = ({ roomId, onBatchDeleted }) => {
  const [batches, setBatches] = useState([]);
  const [loading, setLoading] = useState(true);
  const [selectedBatch, setSelectedBatch] = useState(null);
  const [showEditModal, setShowEditModal] = useState(false);

  useEffect(() => {
    if (roomId) {
      loadBatches();
    }
  }, [roomId]);

  const loadBatches = async () => {
    setLoading(true);
    try {
      const data = await ownerAPI.getBatches(roomId);
      
      //  V15: Parsear configJson y expandir en el batch
      const batchesWithConfig = data.map(batch => {
        if (batch.configJson) {
          try {
            const config = JSON.parse(batch.configJson);
            return {
              ...batch,
              // Expandir config para que BatchCard lo use directamente
              daysOfWeek: config.daysOfWeek || [],
              startTime: config.startTime || null,
              endTime: config.endTime || null,
              slotDurationMinutes: config.slotDurationMinutes || null,
              hasBreaks: config.hasBreaks || false,
              breakDurationMinutes: config.breakDurationMinutes || 0,
              validFrom: config.validFrom || null,
              validUntil: config.validUntil || null,
              capacity: config.capacity || 1,
              professionalIds: config.professionalIds || []
            };
          } catch (error) {
            logger.error('Error parsing configJson for batch', error, { batchId: batch.batchId });
            return batch; // Retornar sin parsear si hay error
          }
        }
        return batch; // Batch legacy sin config
      });
      
      setBatches(batchesWithConfig);
    } catch (error) {
      logger.error('Error loading batches', error);
      showToast('Error al cargar batches: ' + error.message, 'error');
    } finally {
      setLoading(false);
    }
  };

  const handleEdit = (batch) => {
    setSelectedBatch(batch);
    setShowEditModal(true);
  };

  const handleDelete = async (batch) => {
    const confirmed = await showConfirm(
      `¿Estás seguro de eliminar el conjunto "${batch.batchName}"?\n\n` +
      `Esto eliminará ${batch.totalAppointments} turnos.\n` +
      `${batch.bookedAppointments} turnos ya están reservados y no se pueden eliminar.`,
      { title: 'Eliminar conjunto', confirmText: 'Eliminar', danger: true }
    );

    if (!confirmed) return;

    try {
      await ownerAPI.deleteRoomAppointmentsBatch(roomId, batch.batchId);
      showToast('Conjunto eliminado exitosamente', 'success');
      loadBatches();
      if (onBatchDeleted) {
        onBatchDeleted();
      }
    } catch (error) {
      logger.error('Error deleting batch', error);
      showToast('Error al eliminar conjunto: ' + error.message, 'error');
    }
  };

  const handleEditSuccess = () => {
    loadBatches();
    if (onBatchDeleted) {
      onBatchDeleted(); // Para refrescar el viewer también
    }
  };

  if (loading) {
    return (
      <div className="room-batches-view">
        <div className="room-batches-loading">
          <LoadingSpinnerBlock minHeight="180px" />
        </div>
      </div>
    );
  }

  if (batches.length === 0) {
    return (
      <div className="room-batches-view">
        <div className="room-batches-empty">
          <h3><Package className="vinda-icon" size={20} /> No hay conjuntos de horarios</h3>
          <p>Crea horarios desde la pestaña "Agregar Horarios" para verlos aquí agrupados.</p>
        </div>
      </div>
    );
  }

  return (
    <div className="room-batches-view">
      <div className="room-batches-header">
        <h2><Package className="vinda-icon" size={20} /> Conjuntos de Horarios ({batches.length})</h2>
        <p className="room-batches-description">
          Aquí puedes ver y editar todos los conjuntos de horarios creados para esta sala.
          Cada conjunto representa un grupo de turnos generados con las mismas características.
        </p>
      </div>

      <div className="room-batches-list">
        {batches.map((batch) => (
          <BatchCard
            key={batch.batchId}
            batch={batch}
            onEdit={handleEdit}
            onDelete={handleDelete}
          />
        ))}
      </div>

      {showEditModal && selectedBatch && (
        <BatchEditModal
          batch={selectedBatch}
          roomId={roomId}
          onClose={() => {
            setShowEditModal(false);
            setSelectedBatch(null);
          }}
          onSuccess={handleEditSuccess}
        />
      )}
    </div>
  );
};

export default RoomBatchesView;

