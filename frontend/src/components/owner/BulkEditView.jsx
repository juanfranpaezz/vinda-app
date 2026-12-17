import React, { useState, useEffect, useCallback, useMemo, useRef } from 'react';
import { useAuth } from '../../state/AuthContext';
import { ownerAPI } from '../../services/api/ownerAPI';
import { showToast } from '../../utils/showToast';
import { showConfirm } from '../../utils/showConfirm';
import AdvancedCalendar from '../calendar/AdvancedCalendar';
import AutocompleteSelect from './AutocompleteSelect';
import BatchCard from './BatchCard';
import { LoadingSpinnerBlock } from '../ui/LoadingSpinner';
import logger from '../../utils/logger';
// NEW-03 W-B10b: privacy-mode crash protection — calendar date + filters survive incognito
import { safeGetItem, safeSetItem, safeGetJSON, safeSetJSON } from '../../utils/safeLocalStorage';
import './BulkEditView.css';

/**
 * Vista para edición masiva de appointments con calendario integrado.
 * Layout: Filtros + Acciones (30%) | Calendario con turnos filtrados (70%)
 */
const BulkEditView = ({ roomId, onSuccess }) => {
  const { currentCompany } = useAuth();
  
  // ===== Estado para modo de selección =====
  const [selectionMode, setSelectionMode] = useState('manual'); // 'manual' | 'batch'
  const [batches, setBatches] = useState([]);
  const [loadingBatches, setLoadingBatches] = useState(false);
  const [selectedBatch, setSelectedBatch] = useState(null);
  
  const [loading, setLoading] = useState(false);
  const [loadingAppointments, setLoadingAppointments] = useState(false);
  const [filteredAppointments, setFilteredAppointments] = useState([]);
  const [allAppointments, setAllAppointments] = useState([]);
  const [activeAction, setActiveAction] = useState(null); // null | 'DELETE' | 'REASSIGN' | 'CAPACITY' | 'MOVE'
  const [availableProfessionals, setAvailableProfessionals] = useState([]);
  const [availableBranches, setAvailableBranches] = useState([]);
  const [availableRooms, setAvailableRooms] = useState([]);
  const [selectedBranchId, setSelectedBranchId] = useState(null);
  const [currentRoom, setCurrentRoom] = useState(null); //  Info de la sala actual
  
  //  Estado para profesionales seleccionados (REASSIGN) - igual que en RoomScheduleModal
  const [selectedProfessionals, setSelectedProfessionals] = useState([]);
  
  //  V17: Eliminado - qualifications reemplazadas por services
  
  //  FIX: Estado para mantener la fecha del calendario (NO resetear cuando cambian filtros)
  const [calendarDate, setCalendarDate] = useState(() => {
    // Intentar recuperar de localStorage (privacy-safe via safeGetItem)
    const saved = safeGetItem(`room_${roomId}_bulk_edit_calendar_date`);
    if (saved) {
      try {
        return new Date(saved);
      } catch (e) {
        return new Date();
      }
    }
    return new Date();
  });

  // Filtros para seleccionar appointments (con persistencia en localStorage)
  const [filters, setFilters] = useState(() => {
    // safeGetJSON wraps JSON.parse + storage access — returns fallback on any error
    const saved = safeGetJSON(`room_${roomId}_bulk_edit_filters`, null);
    if (saved) return saved;
    return {
      startDate: new Date().toISOString().split('T')[0],
      endDate: new Date(Date.now() + 30 * 24 * 60 * 60 * 1000).toISOString().split('T')[0],
      startTime: '',
      endTime: '',
      daysOfWeek: [],
      professionalIds: [],
      onlyAvailable: true
    };
  });

  // Persistir filtros en localStorage cuando cambian
  useEffect(() => {
    safeSetJSON(`room_${roomId}_bulk_edit_filters`, filters);
  }, [filters, roomId]);

  //  Persistir calendarDate en localStorage (con throttling para evitar loops)
  useEffect(() => {
    if (calendarDate) {
      const timer = setTimeout(() => {
        safeSetItem(`room_${roomId}_bulk_edit_calendar_date`, calendarDate.toISOString());
      }, 300); //  Throttle de 300ms para evitar updates excesivos
      return () => clearTimeout(timer);
    }
  }, [calendarDate, roomId]);

  // Parámetros específicos de cada acción
  const [actionParams, setActionParams] = useState({
    newCapacity: '', // Para CAPACITY
    targetRoomId: null, // Para MOVE
    targetBranchId: null, // Para MOVE
    notes: '' // Opcional para todas
  });

  const weekdays = [
    { value: 'MONDAY', label: 'Lun' },
    { value: 'TUESDAY', label: 'Mar' },
    { value: 'WEDNESDAY', label: 'Mié' },
    { value: 'THURSDAY', label: 'Jue' },
    { value: 'FRIDAY', label: 'Vie' },
    { value: 'SATURDAY', label: 'Sáb' },
    { value: 'SUNDAY', label: 'Dom' }
  ];

  useEffect(() => {
    loadRoomInfo();
    loadProfessionals();
    loadBranches();
      //  V17: Eliminado - ya no se cargan qualifications
  }, [roomId]);
  
  //  V17: Cargar batches después de que profesionales estén disponibles
  useEffect(() => {
    if (availableProfessionals.length > 0) {
      loadBatches();
    }
  }, [availableProfessionals]);
  
  // ===== Cargar batches guardados =====
  const loadBatches = async () => {
    setLoadingBatches(true);
    try {
      const data = await ownerAPI.getBatches(roomId);
      
      // Parsear configJson de cada batch y enriquecer con nombres
      const processedBatches = data.map(batch => {
        if (batch.configJson) {
          try {
            const config = JSON.parse(batch.configJson);
            
            // Obtener nombres de profesionales asignados
            const assignedProfessionalNames = [];
            if (config.professionalIds && Array.isArray(config.professionalIds)) {
              config.professionalIds.forEach(profId => {
                const prof = availableProfessionals.find(p => p.id === profId);
                if (prof) {
                  assignedProfessionalNames.push(prof.fullName);
                }
              });
            }
            
            // Obtener nombre de la aptitud requerida
            //  V17: Eliminado - qualificationId/qualificationName reemplazado por serviceId/serviceName (si se implementa en el futuro)
            
            return { 
              ...batch, 
              ...config, 
              assignedProfessionalNames
            };
          } catch (e) {
            logger.error('Error parsing configJson for batch', e);
            return batch;
          }
        }
        return batch;
      });
      
      setBatches(processedBatches);
    } catch (error) {
      logger.error('Error loading batches', error);
      showToast('Error al cargar conjuntos guardados', 'error');
    } finally {
      setLoadingBatches(false);
    }
  };
  
  // ===== Handler para seleccionar batch =====
  const handleSelectBatch = async (batch) => {
    setSelectedBatch(batch);
    
    // Actualizar filtros con la configuración del batch
    setFilters({
      startDate: batch.validFrom,
      endDate: batch.validUntil,
      startTime: batch.startTime?.substring(0, 5) || '',
      endTime: batch.endTime?.substring(0, 5) || '',
      daysOfWeek: batch.daysOfWeek || [],
      professionalIds: batch.professionalIds || [],
      onlyAvailable: false // Mostrar todos los turnos del batch
    });
    
    // Cargar appointments del rango de fechas del batch
    setLoadingAppointments(true);
    try {
      const appointments = await ownerAPI.getRoomAppointments(
        roomId, 
        batch.validFrom, 
        batch.validUntil
      );
      
      logger.debug(`[BulkEditView] Loaded ${appointments.length} appointments for batch "${batch.batchName}"`);
      
      // Guardar todos los appointments
      setAllAppointments(appointments);
      
      // Aplicar filtros del batch (días, horas, profesionales)
      const filtered = appointments.filter(apt => {
        // Filtro: Días de la semana
        const [year, month, day] = apt.date.split('-').map(Number);
        const appointmentDate = new Date(year, month - 1, day);
        const dayOfWeek = appointmentDate.getDay();
        const dayMapping = ['SUNDAY', 'MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY'];
        const appointmentDay = dayMapping[dayOfWeek];
        
        if (batch.daysOfWeek && batch.daysOfWeek.length > 0 && !batch.daysOfWeek.includes(appointmentDay)) {
          return false;
        }
        
        // Filtro: Hora inicio
        if (batch.startTime) {
          const startTimeFilter = batch.startTime.length === 5 ? `${batch.startTime}:00` : batch.startTime;
          const aptTime = apt.startTime.length === 5 ? `${apt.startTime}:00` : apt.startTime;
          if (aptTime < startTimeFilter) return false;
        }
        
        // Filtro: Hora fin
        if (batch.endTime) {
          const endTimeFilter = batch.endTime.length === 5 ? `${batch.endTime}:00` : batch.endTime;
          const aptTime = apt.startTime.length === 5 ? `${apt.startTime}:00` : apt.startTime;
          if (aptTime > endTimeFilter) return false;
        }
        
        // Filtro: Profesionales
        if (batch.professionalIds && batch.professionalIds.length > 0) {
          if (!apt.professionalId || !batch.professionalIds.includes(apt.professionalId)) {
            return false;
          }
        }
        
        return true;
      });
      
      setFilteredAppointments(filtered);
      
      showToast(`Cargados ${filtered.length} turnos del conjunto "${batch.batchName}"`, 'success');
    } catch (error) {
      logger.error('Error loading batch appointments', error);
      showToast('Error al cargar turnos del conjunto: ' + error.message, 'error');
      setAllAppointments([]);
      setFilteredAppointments([]);
    } finally {
      setLoadingAppointments(false);
    }
  };

  const loadRoomInfo = async () => {
    try {
      // Obtener info de la sala desde el endpoint de branches
      const branches = await ownerAPI.getBranches();
      for (const branch of branches) {
        const room = branch.rooms?.find(r => r.id === roomId);
        if (room) {
          setCurrentRoom(room);
          break;
        }
      }
    } catch (error) {
      logger.error('[BulkEditView] Error loading room info', error);
    }
  };

  useEffect(() => {
    if (selectedBranchId) {
      loadRooms(selectedBranchId);
    } else {
      setAvailableRooms([]);
    }
  }, [selectedBranchId]);

  //  FIX PERFORMANCE: Fetch solo cuando cambian fechas o onlyAvailable (NO cuando cambian días/horas/profesionales)
  useEffect(() => {
    const timer = setTimeout(() => {
      fetchFilteredAppointments();
    }, 150); //  Reducido de 500ms a 150ms

    return () => clearTimeout(timer);
  }, [filters.startDate, filters.endDate, filters.onlyAvailable, roomId]); //  Solo fechas y onlyAvailable

  const loadProfessionals = async () => {
    try {
      const data = await ownerAPI.getRoomAssignedProfessionals(roomId);
      setAvailableProfessionals(data);

      //  V17: Eliminado - ya no se cargan qualifications
    } catch (error) {
      logger.error('[BulkEditView] Error loading professionals', error);
    }
  };

  const loadBranches = async () => {
    try {
      const branches = await ownerAPI.getBranches();
      setAvailableBranches(branches);
    } catch (error) {
      logger.error('Error loading branches', error);
    }
  };
  
  //  V17: Eliminado - qualifications reemplazadas por services

  const loadRooms = async (branchId) => {
    try {
      const rooms = await ownerAPI.getRooms(branchId);
      setAvailableRooms(rooms);
    } catch (error) {
      logger.error('[BulkEditView] Error loading rooms', error);
    }
  };

  const fetchFilteredAppointments = async () => {
    setLoadingAppointments(true);
    try {
      const startDate = filters.startDate || undefined;
      const endDate = filters.endDate || undefined;

      // Fetch appointments del rango de fechas
      const appointments = await ownerAPI.getRoomAppointments(roomId, startDate, endDate);

      // Guardar todos los appointments para referencia
      setAllAppointments(appointments);

      //  PERFORMANCE: Aplicar filtros en memoria
      applyFilters(appointments);
    } catch (error) {
      logger.error('Error fetching appointments', error);
      setFilteredAppointments([]);
      setAllAppointments([]);
    } finally {
      setLoadingAppointments(false);
    }
  };

  //  FIX PERFORMANCE: Función separada para filtrar en memoria (sin re-fetch)
  const applyFilters = useCallback((appointments) => {
    //  Si NO hay días seleccionados, retornar vacío
    if (filters.daysOfWeek.length === 0) {
      setFilteredAppointments([]);
      return;
    }

    // Filtrar localmente según criterios adicionales
    let filtered = appointments;

    // Filtro: Días de la semana (APLICAR PRIMERO)
    filtered = filtered.filter(apt => {
        //  FIX: Parsear fecha como LOCAL en lugar de UTC
        const [year, month, day] = apt.date.split('-').map(Number);
        const appointmentDate = new Date(year, month - 1, day); // Mes es 0-indexed
        const dayOfWeek = appointmentDate.getDay(); // 0=Sunday, 1=Monday, ...
        //  Convertir a formato del backend: MONDAY, TUESDAY, etc.
        const dayMapping = ['SUNDAY', 'MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY'];
        const appointmentDay = dayMapping[dayOfWeek];

        return filters.daysOfWeek.includes(appointmentDay);
      });

      //  FIX ERROR #16: Filtro onlyAvailable debe considerar capacidad grupal
      if (filters.onlyAvailable) {
        filtered = filtered.filter(apt =>
          apt.status === 'AVAILABLE' ||
          (apt.status === 'CONFIRMED' &&
           apt.currentParticipants < apt.maxCapacity)
        );
      }

      // Filtro: Hora inicio (SOLO si está definido)
      if (filters.startTime) {
        const startTimeFilter = filters.startTime.length === 5 ? `${filters.startTime}:00` : filters.startTime;
        filtered = filtered.filter(apt => {
          const aptTime = apt.startTime.length === 5 ? `${apt.startTime}:00` : apt.startTime;
          return aptTime >= startTimeFilter;
        });
      }

      // Filtro: Hora fin (SOLO si está definido)
      if (filters.endTime) {
        const endTimeFilter = filters.endTime.length === 5 ? `${filters.endTime}:00` : filters.endTime;
        filtered = filtered.filter(apt => {
          const aptTime = apt.startTime.length === 5 ? `${apt.startTime}:00` : apt.startTime;
          return aptTime <= endTimeFilter;
        });
      }

      // Filtro: Profesionales (SOLO si hay seleccionados)
      if (filters.professionalIds.length > 0) {
        filtered = filtered.filter(apt =>
          apt.professionalId && filters.professionalIds.includes(apt.professionalId)
        );
      }

      setFilteredAppointments(filtered);
  }, [filters]); //  Dependencias: TODOS los filtros (para re-aplicar cuando cambian)

  //  FIX PERFORMANCE: Re-aplicar filtros en memoria cuando cambian (sin re-fetch)
  useEffect(() => {
    if (allAppointments.length > 0) {
      applyFilters(allAppointments);
    }
  }, [filters.daysOfWeek, filters.startTime, filters.endTime, filters.professionalIds, applyFilters]);

  const handleFilterChange = (field, value) => {
    setFilters(prev => ({ ...prev, [field]: value }));
  };

  const toggleWeekday = (day) => {
    setFilters(prev => ({
      ...prev,
      daysOfWeek: prev.daysOfWeek.includes(day)
        ? prev.daysOfWeek.filter(d => d !== day)
        : [...prev.daysOfWeek, day]
    }));
  };

  const toggleProfessional = (profId) => {
    setFilters(prev => ({
      ...prev,
      professionalIds: prev.professionalIds.includes(profId)
        ? prev.professionalIds.filter(id => id !== profId)
        : [...prev.professionalIds, profId]
    }));
  };

  const handleActionSelect = (action) => {
    setActiveAction(activeAction === action ? null : action);
  };

  /**
   * Mapea nombres de acciones del frontend al formato esperado por backend.
   * Frontend: DELETE, REASSIGN, CAPACITY, MOVE
   * Backend: DELETE, REASSIGN_PROFESSIONALS, CHANGE_CAPACITY, MOVE_TO_ROOM
   */
  const mapActionToBackend = (frontendAction) => {
    const actionMap = {
      'DELETE': 'DELETE',
      'REASSIGN': 'REASSIGN_PROFESSIONALS',
      'CAPACITY': 'CHANGE_CAPACITY',
      'MOVE': 'MOVE_TO_ROOM'
    };
    return actionMap[frontendAction] || frontendAction;
  };

  const handleApply = async () => {
    if (!activeAction) {
      showToast('Seleccioná una acción primero', 'error');
      return;
    }

    if (filteredAppointments.length === 0) {
      showToast('No hay turnos que cumplan los filtros', 'error');
      return;
    }

    // Validaciones según acción
    if (activeAction === 'REASSIGN' && selectedProfessionals.length === 0) {
      showToast('Seleccioná al menos un profesional', 'error');
      return;
    }

    if (activeAction === 'CAPACITY' && !actionParams.newCapacity) {
      showToast('Ingresá la nueva capacidad', 'error');
      return;
    }

    if (activeAction === 'MOVE' && !actionParams.targetRoomId) {
      showToast('Seleccioná la sala destino', 'error');
      return;
    }

    // Mensaje de confirmación
    let confirmMessage = '';
    switch (activeAction) {
      case 'DELETE':
        confirmMessage = `¿Confirmar eliminación de ${filteredAppointments.length} turnos?`;
        break;
      case 'REASSIGN':
        confirmMessage = `¿Confirmar reasignación de ${filteredAppointments.length} turnos?`;
        break;
      case 'CAPACITY':
        confirmMessage = `¿Confirmar cambio de capacidad en ${filteredAppointments.length} turnos?`;
        break;
      case 'MOVE':
        const targetRoom = availableRooms.find(r => r.id === actionParams.targetRoomId);
        confirmMessage = `¿Confirmar transporte de ${filteredAppointments.length} turnos a "${targetRoom?.name}"?`;
        break;
    }

    if (!await showConfirm(confirmMessage, { title: 'Confirmar acción masiva', confirmText: 'Aplicar', danger: activeAction === 'DELETE' })) {
      return;
    }

    setLoading(true);
    try {
      const request = {
        filters: {
          startDate: filters.startDate || undefined,
          endDate: filters.endDate || undefined,
          startTime: filters.startTime || undefined,
          endTime: filters.endTime || undefined,
          daysOfWeek: filters.daysOfWeek.length > 0 ? filters.daysOfWeek : undefined,
          professionalIds: filters.professionalIds.length > 0 ? filters.professionalIds : undefined,
          onlyAvailable: filters.onlyAvailable
        },
        updates: {
          action: mapActionToBackend(activeAction), //  FIX: Mapear al nombre esperado por backend
          notes: actionParams.notes || undefined,
          professionalIds: activeAction === 'REASSIGN' && selectedProfessionals.length > 0 
            ? selectedProfessionals.map(p => p.id) : undefined, //  FIX: Usar selectedProfessionals
          newCapacity: activeAction === 'CAPACITY' && actionParams.newCapacity 
            ? parseInt(actionParams.newCapacity) : undefined,
          targetRoomId: activeAction === 'MOVE' ? actionParams.targetRoomId : undefined,
          targetBranchId: activeAction === 'MOVE' ? actionParams.targetBranchId : undefined
        }
      };

      const response = await ownerAPI.bulkEditRoomSchedule(roomId, request);
      
      //  FIX: Mostrar mensaje detallado del backend
      const successMessage = response?.message || 'Cambios aplicados exitosamente';
      const detailsMessage = response?.appointmentsToModify 
        ? ` (${response.appointmentsToModify} turnos modificados)`
        : '';
      showToast(successMessage + detailsMessage, 'success');
      
      // Reset
      setActiveAction(null);
      setSelectedProfessionals([]); //  Reset profesionales seleccionados
      //  V17: Eliminado - ya no hay qualifications
      setActionParams({
        newCapacity: '',
        targetRoomId: null,
        targetBranchId: null,
        notes: ''
      });
      
      // Refrescar appointments
      fetchFilteredAppointments();
      
      if (onSuccess) {
        onSuccess();
      }
    } catch (error) {
      logger.error('Error applying bulk edit', error);
      showToast('Error al aplicar cambios: ' + (error.response?.data?.message || error.message), 'error');
    } finally {
      setLoading(false);
    }
  };

  // Convertir appointments a formato esperado por AdvancedCalendar
  const formatAppointmentsForCalendar = useCallback((appointments, highlight = false) => {
    return appointments.map(apt => {
      // Asegurar formato ISO completo para las fechas
      const dateOnly = apt.date?.includes('T') ? apt.date.split('T')[0] : apt.date;
      
      //  FIX: Asegurar que startTime y endTime tengan formato HH:mm:ss
      const normalizeTime = (time) => {
        if (!time) return '00:00:00';
        // Si tiene formato HH:mm:ss, dejarlo
        if (time.split(':').length === 3) return time;
        // Si tiene formato HH:mm, agregar :00
        return `${time}:00`;
      };
      
      const startTimeNormalized = normalizeTime(apt.startTime);
      const endTimeNormalized = normalizeTime(apt.endTime);
      
      const startDateTime = `${dateOnly}T${startTimeNormalized}`;
      const endDateTime = `${dateOnly}T${endTimeNormalized}`;

      return {
        id: apt.id,
        title: apt.clientName || apt.professionalName || 'Disponible',
        start: startDateTime,
        end: endDateTime,
        date: dateOnly,
        startTime: startTimeNormalized,
        endTime: endTimeNormalized,
        type: apt.status === 'AVAILABLE' ? 'available' : 'booked',
        status: apt.status, //  IMPORTANTE: Pasar el status para que TimeSlot pueda aplicar available-slot o reserved-slot
        professionalName: apt.professionalName,
        professionalId: apt.professionalId,
        clientName: apt.clientName,
        // Resaltar appointments filtrados
        className: highlight ? 'highlight-filtered' : ''
        //  FIX PROBLEMA #5: NO pasar color inline, dejar que CSS lo maneje con className
        // Pasar color activa customStyle en TimeSlot que sobrescribe opacity con inline styles
      };
    });
  }, []); //  Sin dependencias, función pura

  // Appointments para el calendario: SOLO los filtrados
  const calendarAppointments = useMemo(() => {
    // Solo mostrar los appointments filtrados (resaltados en verde)
    return formatAppointmentsForCalendar(filteredAppointments, true);
  }, [filteredAppointments, formatAppointmentsForCalendar]);

  return (
    <div className="bulk-edit-view">
      <div className="bulk-edit-layout">
        {/* COLUMNA IZQUIERDA: Filtros + Acciones (30%) */}
        <div className="bulk-edit-sidebar">
          {/* Selector de Modo */}
          <div className="bulk-edit-section bulk-edit-section--mb">
            <h3 className="bulk-edit-section-title"> Origen de Filtros</h3>
            
            <div className="bulk-edit-mode-selector">
              <button
                className={`bulk-edit-mode-btn ${selectionMode === 'manual' ? 'active' : ''}`}
                onClick={() => {
                  setSelectionMode('manual');
                  setSelectedBatch(null);
                }}
              >
                 Filtros Manuales
              </button>
              <button
                className={`bulk-edit-mode-btn ${selectionMode === 'batch' ? 'active' : ''}`}
                onClick={() => setSelectionMode('batch')}
              >
                 Conjunto Guardado
              </button>
            </div>
          </div>
          
          {/* Modo: Conjunto Guardado - Mostrar tarjetas simplificadas */}
          {selectionMode === 'batch' ? (
            <>
{loadingBatches ? (
                <div style={{ padding: '2rem' }}>
                  <LoadingSpinnerBlock size="md" minHeight="160px" />
                </div>
              ) : batches.length === 0 ? (
                <div className="bulk-edit-batch-empty">
                  <p>No hay conjuntos guardados para esta sala.</p>
                  <p>Crea horarios desde "Agregar Horarios".</p>
                </div>
              ) : (
                <div className="bulk-edit-batch-list">
                  {batches.map(batch => (
                    <div 
                      key={batch.batchId}
                      onClick={() => handleSelectBatch(batch)}
                      className={`batch-card-wrapper ${selectedBatch?.batchId === batch.batchId ? 'selected' : ''}`}
                    >
                      <BatchCard
                        batch={batch}
                        simplified={true}
                      />
                    </div>
                  ))}
                </div>
              )}
            </>
          ) : (
            /* Modo: Filtros Manuales */
            <>
          {/* Sección: Filtros */}
          <div className="bulk-edit-section">
            <h3 className="bulk-edit-section-title"> Filtros</h3>
            
            <div className="bulk-edit-form-group">
              <label>Desde fecha:</label>
              <input
                type="date"
                value={filters.startDate}
                onChange={(e) => handleFilterChange('startDate', e.target.value)}
              />
            </div>

            <div className="bulk-edit-form-group">
              <label>Hasta fecha:</label>
              <input
                type="date"
                value={filters.endDate}
                onChange={(e) => handleFilterChange('endDate', e.target.value)}
              />
            </div>

            <div className="bulk-edit-form-group">
              <label>Desde hora (opcional):</label>
              <input
                type="time"
                value={filters.startTime}
                onChange={(e) => handleFilterChange('startTime', e.target.value)}
              />
            </div>

            <div className="bulk-edit-form-group">
              <label>Hasta hora (opcional):</label>
              <input
                type="time"
                value={filters.endTime}
                onChange={(e) => handleFilterChange('endTime', e.target.value)}
              />
            </div>

            <div className="bulk-edit-form-group">
              <label>Días de la semana:</label>
              <div className="bulk-edit-weekdays">
                {weekdays.map(day => (
                  <button
                    key={day.value}
                    className={`bulk-edit-weekday-btn ${filters.daysOfWeek.includes(day.value) ? 'active' : ''}`}
                    onClick={() => toggleWeekday(day.value)}
                  >
                    {day.label}
                  </button>
                ))}
              </div>
            </div>

            {availableProfessionals.length > 0 && (
              <div className="bulk-edit-form-group">
                <label>Profesionales:</label>
                <div className="bulk-edit-professionals">
                  {availableProfessionals.map(prof => (
                    <button
                      key={prof.id}
                      className={`bulk-edit-prof-btn ${filters.professionalIds.includes(prof.id) ? 'active' : ''}`}
                      onClick={() => toggleProfessional(prof.id)}
                    >
                      {prof.fullName}
                    </button>
                  ))}
                </div>
              </div>
            )}

            <div className="bulk-edit-form-group">
              <label className="bulk-edit-checkbox">
                <input
                  type="checkbox"
                  checked={filters.onlyAvailable}
                  onChange={(e) => handleFilterChange('onlyAvailable', e.target.checked)}
                />
                <span>Solo turnos disponibles</span>
              </label>
            </div>
          </div>
          </>
          )}

          {/* Sección: Acciones (SIEMPRE visible para ambos modos) */}
          <div className="bulk-edit-section">
            <h3 className="bulk-edit-section-title"> Acciones</h3>
            {filteredAppointments.length > 0 ? (
              <div className="bulk-edit-count-badge">
                {filteredAppointments.length} turnos seleccionados
              </div>
            ) : (
              <div className="bulk-edit-count-badge bulk-edit-count-badge--empty">
                Ningún turno seleccionado
              </div>
            )}
            
            <div className="bulk-edit-actions-grid">
              <button
                className={`bulk-edit-action-card ${activeAction === 'DELETE' ? 'active' : ''}`}
                onClick={() => handleActionSelect('DELETE')}
              >
                <span className="action-icon"></span>
                <span className="action-label">Eliminar</span>
              </button>

              <button
                className={`bulk-edit-action-card ${activeAction === 'REASSIGN' ? 'active' : ''}`}
                onClick={() => handleActionSelect('REASSIGN')}
              >
                <span className="action-icon"></span>
                <span className="action-label">Reasignar</span>
              </button>

              <button
                className={`bulk-edit-action-card ${activeAction === 'CAPACITY' ? 'active' : ''}`}
                onClick={() => handleActionSelect('CAPACITY')}
              >
                <span className="action-icon"></span>
                <span className="action-label">Capacidad</span>
              </button>

              <button
                className={`bulk-edit-action-card ${activeAction === 'MOVE' ? 'active' : ''}`}
                onClick={() => handleActionSelect('MOVE')}
              >
                <span className="action-icon"></span>
                <span className="action-label">Mover</span>
              </button>
            </div>

            {/* Parámetros específicos de cada acción */}
            {activeAction === 'DELETE' && (
              <div className="bulk-edit-action-params">
                <div className="bulk-edit-warning">
                  <strong> Atención:</strong> Solo se eliminarán turnos disponibles. Los reservados no se tocarán.
                </div>
              </div>
            )}

            {activeAction === 'REASSIGN' && (
              <div className="bulk-edit-action-params">
                {/*  V17: PROFESIONALES (sin filtro de qualifications) */}
                <label>
                  Nuevos profesionales:
                </label>
                {/* DEBUG INFO */}
                {availableProfessionals.length === 0 && (
                  <p className="bulk-edit-error-msg">
                     No se cargaron profesionales. Verifica que haya profesionales asignados a esta sala.
                  </p>
                )}
                {/*  UI igual que RoomScheduleModal: AutocompleteSelect + tags */}
                <AutocompleteSelect
                  value=""
                  onChange={(profId) => {
                    const prof = availableProfessionals.find(p => p.id === profId);
                    if (prof && !selectedProfessionals.find((p) => p.id === prof.id)) {
                      setSelectedProfessionals([...selectedProfessionals, prof]);
                    }
                  }}
                  options={availableProfessionals
                    .filter(prof => !selectedProfessionals.find(p => p.id === prof.id))
                    .map(prof => prof.id)}
                  formatOption={(profId) => {
                    const prof = availableProfessionals.find(p => p.id === profId);
                    return prof ? prof.fullName : '';
                  }}
                  placeholder="Seleccionar profesional..."
                />
                <div className="selected-professionals">
                  {selectedProfessionals.map((prof) => (
                    <div key={prof.id} className="professional-tag">
                      {prof.fullName}
                      <button
                        type="button"
                        className="remove-tag"
                        onClick={() =>
                          setSelectedProfessionals(selectedProfessionals.filter((p) => p.id !== prof.id))
                        }
                      >
                        
                      </button>
                    </div>
                  ))}
                </div>
              </div>
            )}

            {activeAction === 'CAPACITY' && (
              <div className="bulk-edit-action-params">
                {currentRoom && currentRoom.capacity && (
                  <p className="bulk-edit-capacity-hint">
                    Capacidad actual de la sala: <strong>{currentRoom.capacity}</strong> persona{currentRoom.capacity !== 1 ? 's' : ''}
                  </p>
                )}
                <label>Nueva capacidad de los turnos:</label>
                <input
                  type="number"
                  min="1"
                  max="100"
                  value={actionParams.newCapacity}
                  onChange={(e) => {
                    const newCap = parseInt(e.target.value) || 0;
                    setActionParams(prev => ({ ...prev, newCapacity: e.target.value }));
                    
                    //  Advertencia si supera la capacidad actual
                    if (currentRoom?.capacity && newCap > currentRoom.capacity) {
                      showToast(
                        ` La nueva capacidad (${newCap}) supera la capacidad de la sala (${currentRoom.capacity}). Podrás continuar pero ten en cuenta esta advertencia.`,
                        'warning'
                      );
                    }
                  }}
                  placeholder="Ej: 5"
                />
              </div>
            )}

            {activeAction === 'MOVE' && (
              <div className="bulk-edit-action-params">
                <label>Sucursal destino:</label>
                <select
                  value={selectedBranchId || ''}
                  onChange={(e) => {
                    const branchId = e.target.value ? parseInt(e.target.value) : null;
                    setSelectedBranchId(branchId);
                    setActionParams(prev => ({ ...prev, targetBranchId: branchId, targetRoomId: null }));
                  }}
                >
                  <option value="">Seleccionar...</option>
                  {availableBranches.map(branch => (
                    <option key={branch.id} value={branch.id}>{branch.name}</option>
                  ))}
                </select>

                {selectedBranchId && (
                  <>
                    <label className="bulk-edit-label-mt">Sala destino:</label>
                    <select
                      value={actionParams.targetRoomId || ''}
                      onChange={(e) => {
                        const roomId = e.target.value ? parseInt(e.target.value) : null;
                        setActionParams(prev => ({ ...prev, targetRoomId: roomId }));
                      }}
                    >
                      <option value="">Seleccionar...</option>
                      {availableRooms.map(room => (
                        <option key={room.id} value={room.id}>
                          {room.name} (Cap: {room.capacity || '∞'})
                        </option>
                      ))}
                    </select>
                  </>
                )}
              </div>
            )}

            {/* Notas (opcional para todas las acciones) */}
            {activeAction && (
              <div className="bulk-edit-action-params bulk-edit-action-params--mt">
                <label>Notas adicionales (opcional):</label>
                <input
                  type="text"
                  value={actionParams.notes}
                  onChange={(e) => setActionParams(prev => ({ ...prev, notes: e.target.value }))}
                  placeholder="Agregar comentario..."
                />
              </div>
            )}
          
            {/* Botón aplicar */}
            <button
              className="bulk-edit-apply-btn"
              onClick={handleApply}
              disabled={loading || !activeAction || filteredAppointments.length === 0}
            >
              {loading ? 'Aplicando...' : ' Aplicar Cambios'}
            </button>
          </div>
        </div>

        {/* COLUMNA DERECHA: Calendario (70%) */}
        <div className="bulk-edit-calendar-panel">
          {loadingAppointments ? (
            <div className="bulk-edit-loading">
              <LoadingSpinnerBlock minHeight="200px" />
            </div>
          ) : (
            <>
              {/* Leyenda */}
              <div className="bulk-edit-legend">
                <div className="legend-item">
                  <div className="legend-color legend-filtered"></div>
                  <span>Mostrando {filteredAppointments.length} turnos seleccionados</span>
                </div>
                {filteredAppointments.length > 0 && (
                  <div className="legend-item legend-info">
                     Rango: {new Date(filteredAppointments[0].date).toLocaleDateString('es-AR')} - {new Date(filteredAppointments[filteredAppointments.length - 1].date).toLocaleDateString('es-AR')}
                  </div>
                )}
              </div>

              <AdvancedCalendar
                appointments={calendarAppointments}
                schedule={{
                  1: { start: '00:00', end: '23:59' },
                  2: { start: '00:00', end: '23:59' },
                  3: { start: '00:00', end: '23:59' },
                  4: { start: '00:00', end: '23:59' },
                  5: { start: '00:00', end: '23:59' },
                  6: { start: '00:00', end: '23:59' },
                  7: { start: '00:00', end: '23:59' }
                }}
                defaultView="week"
                containerHeight="100%"
                canCreate={false}
                canEdit={false}
                canDelete={false}
                showModal={false}
                showToolbar={true}
                slotDuration={60}
                storageKeyPrefix={`room_${roomId}_bulk_edit_`}
                initialDate={calendarDate} //  Usar estado (NO new Date())
                onDateChange={setCalendarDate} //  Guardar cuando el usuario navega
              />
            </>
          )}
        </div>
      </div>
    </div>
  );
};

export default BulkEditView;
