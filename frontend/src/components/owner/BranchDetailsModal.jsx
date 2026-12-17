import React, { useState, useEffect } from 'react';
import { ownerAPI } from '../../services/api/ownerAPI';
import { LoadingSpinnerBlock } from '../ui/LoadingSpinner';
import logger from '../../utils/logger';
import './BranchDetailsModal.css';

/**
 * Modal para ver detalles de una sucursal.
 * 
 * Muestra:
 * - Información completa de la sucursal
 * - Lista de salas con sus detalles
 * - Botón para cerrar
 */
const BranchDetailsModal = ({ isOpen, onClose, branchId }) => {
  const [branch, setBranch] = useState(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    if (isOpen && branchId) {
      loadBranchDetails();
    }
  }, [isOpen, branchId]);

  const loadBranchDetails = async () => {
    setLoading(true);
    setError('');

    try {
      // La API getBranches ya trae la info completa, busco en la lista
      const branches = await ownerAPI.getBranches();
      const foundBranch = branches.find(b => b.id === branchId);
      
      if (foundBranch) {
        setBranch(foundBranch);
      } else {
        setError('Sucursal no encontrada');
      }
    } catch (err) {
      logger.error('Error loading branch details', err);
      setError('Error al cargar los detalles de la sucursal');
    } finally {
      setLoading(false);
    }
  };

  const handleClose = () => {
    setBranch(null);
    setError('');
    onClose();
  };

  if (!isOpen) return null;

  return (
    <div className="modal-overlay" onClick={handleClose}>
      <div className="modal-content modal-content-large" onClick={(e) => e.stopPropagation()}>
        <div className="modal-header">
          <h2 className="modal-title">Detalles de la Sucursal</h2>
          <button className="modal-close" onClick={handleClose}>×</button>
        </div>

        <div className="modal-body">
          {loading && (
            <div className="loading-state">
              <LoadingSpinnerBlock minHeight="160px" />
            </div>
          )}

          {error && (
            <div className="error-message">
              {error}
            </div>
          )}

          {branch && !loading && (
            <>
              {/* Información de la sucursal */}
              <div className="details-section">
                <h3 className="details-section-title">Información General</h3>
                
                <div className="details-grid">
                  <div className="detail-item">
                    <span className="detail-label">Nombre:</span>
                    <span className="detail-value">{branch.name}</span>
                  </div>

                  <div className="detail-item">
                    <span className="detail-label">Tipo:</span>
                    <span className="detail-value">
                      {branch.isVirtual ? (
                        <span className="badge badge-info">Virtual</span>
                      ) : (
                        <span className="badge badge-success">Física</span>
                      )}
                    </span>
                  </div>

                  {!branch.isVirtual && branch.address && (
                    <div className="detail-item detail-item-full">
                      <span className="detail-label">Dirección:</span>
                      <span className="detail-value"> {branch.address}</span>
                    </div>
                  )}

                  {branch.phone && (
                    <div className="detail-item">
                      <span className="detail-label">Teléfono:</span>
                      <span className="detail-value"> {branch.phone}</span>
                    </div>
                  )}

                  <div className="detail-item">
                    <span className="detail-label">Estado:</span>
                    <span className="detail-value">
                      {branch.isActive ? (
                        <span className="badge badge-success">Activa</span>
                      ) : (
                        <span className="badge badge-secondary">Inactiva</span>
                      )}
                    </span>
                  </div>
                </div>
              </div>

              {/* Lista de salas */}
              <div className="details-section">
                <h3 className="details-section-title">
                  Salas ({branch.rooms?.length || 0})
                </h3>

                {branch.rooms && branch.rooms.length > 0 ? (
                  <div className="rooms-list">
                    {branch.rooms.map((room) => (
                      <div key={room.id} className="room-item">
                        <div className="room-header">
                          <h4 className="room-name">{room.name}</h4>
                          {room.isActive ? (
                            <span className="badge badge-success">Activa</span>
                          ) : (
                            <span className="badge badge-secondary">Inactiva</span>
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
                      </div>
                    ))}
                  </div>
                ) : (
                  <div className="empty-section">
                    <p>Esta sucursal no tiene salas configuradas</p>
                  </div>
                )}
              </div>
            </>
          )}
        </div>

        <div className="modal-footer">
          <button
            type="button"
            className="btn btn-primary"
            onClick={handleClose}
          >
            Cerrar
          </button>
        </div>
      </div>
    </div>
  );
};

export default BranchDetailsModal;

