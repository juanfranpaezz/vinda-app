import React, { useState, useEffect } from 'react';
import {
  getServices,
  createService,
  updateService,
  deleteService,
  activateService,
  searchServices,
  buildPricesPayload,
  getPriceDisplay,
  parsePricesFromResponse,
} from '../../services/api/serviceAPI';
import { ownerAPI } from '../../services/api/ownerAPI';
import { getPaypalStatus } from '../../services/api/paymentAPI';
import { useAuth } from '../../state/AuthContext';
import { showToast } from '../../utils/showToast';
import logger from '../../utils/logger';
// sanitizeServiceInfoHtml import removed: form now sends plain text only (CEO 2026-05-10).
// The backend jsoup sanitizer and client-side DOMPurify (sanitizeHtml.js) remain intact
// as defense-in-depth for any legacy HTML already stored in the DB.
import { LoadingSpinnerBlock } from '../ui/LoadingSpinner';
import ErrorMessage from '../ui/ErrorMessage';
import Button from '../ui/Button';
import Card from '../ui/Card';
import Input from '../ui/Input';
import Modal from '../ui/Modal';
import './ServicesManagement.css';

export const ServicesManagement = () => {
  const { currentCompany } = useAuth();
  const [allServices, setAllServices] = useState([]); // Todos los servicios (activos e inactivos)
  const [services, setServices] = useState([]); // Servicios filtrados
  const [loading, setLoading] = useState(true);
  // Estado de error para fetch inicial — permite retry con <ErrorMessage> (WAVE H5).
  const [loadError, setLoadError] = useState(false);
  const [searchTerm, setSearchTerm] = useState('');
  const [filter, setFilter] = useState('all'); // 'all' | 'active' | 'archived' -  FIX: Default a 'all' para ver todos
  const [showModal, setShowModal] = useState(false);
  const [editingService, setEditingService] = useState(null);
  const [formData, setFormData] = useState({
    name: '',
    description: '',
    durationMinutes: 60,
    //  V17: Eliminado breakAfterMinutes - los servicios no tienen descanso
    maxCapacity: 1,
    // Multi-moneda (CEO Q8=B 2026-05-10): se reemplaza price+currency por prices: List<ServicePriceRequestDTO>.
    // El estado del formulario usa campos auxiliares arsEnabled/arsAmount/usdEnabled/usdAmount
    // que buildPricesPayload() convierte al formato del backend antes de enviar.
    arsEnabled: true,   // ARS activo por defecto — la mayoría de los owners de VINDA cobran en pesos
    arsAmount: '',
    usdEnabled: false,
    usdAmount: '',
    isActive: true,
    isDefaultForNewProfessionals: false, //  V18: Auto-asignación a nuevos profesionales
    // MercadoPago deposit fields (D4 + LF-1 2026-04-28)
    depositRequired: false,
    // LF-1: modo de seña. 'PERCENT' = porcentaje del precio; 'FIXED' = monto fijo (legacy D4).
    // Default PERCENT: el negocio configura el % y VINDA calcula el monto al reservar.
    // NO hardcodear 35% — ese es el valor de Laura, configurable por el owner.
    depositMode: 'PERCENT',
    depositPercent: null,
    depositAmount: null,
    // E-004 Opción B (2026-04-20): columnas reales para dynamic slots metadata
    // isMostRequested: badge social proof "Más pedido" en ServiceSelector del cliente (Cialdini)
    // creditCost: costo en créditos para sistemas de paquetes; default 1
    isMostRequested: false,
    creditCost: 1,
    // defaultMeetingUrl ELIMINADO (2026-05-10). Ver Branch.meetingUrl en sección Sucursales.
    // LF-7 Info Block (2026-04-28): bloque HTML configurable por el owner
    infoBlockEnabled: false,
    infoBlockContent: '',
  });
  
  // G1 — Estado PayPal para aviso suave en formulario de servicio (Bloque G 2026-05-11).
  // paypalConnected: null = sin consultar, true = conectado, false = no conectado.
  // paypalCheckDone: true cuando ya se hizo la consulta en esta sesión del modal,
  // para no repetirla si el owner toca el checkbox varias veces.
  const [paypalConnected, setPaypalConnected] = useState(null);
  const [paypalCheckDone, setPaypalCheckDone] = useState(false);

  //  V17: Estados para gestión de profesionales por servicio
  const [showProfessionalsModal, setShowProfessionalsModal] = useState(false);
  const [selectedServiceForProfessionals, setSelectedServiceForProfessionals] = useState(null);
  const [professionals, setProfessionals] = useState([]);
  const [serviceProfessionals, setServiceProfessionals] = useState([]); // Profesionales que tienen este servicio
  const [loadingProfessionals, setLoadingProfessionals] = useState(false);
  
  //  V18: Estados para modal de confirmación de remoción
  const [showRemoveConfirmModal, setShowRemoveConfirmModal] = useState(false);
  const [pendingRemoval, setPendingRemoval] = useState(null); // { professionalId, professionalName, previewData }

  useEffect(() => {
    loadServices();
  }, []);

  const loadServices = async () => {
    try {
      setLoading(true);
      setLoadError(false); // Limpiar error previo antes de reintentar
      //  V17: Cargar todos los servicios (activos e inactivos)
      const data = await getServices();

      //  FIX #21-25: Validar y normalizar isActive en el frontend
      const normalizedData = data.map(service => {
        //  FIX: Asegurar que isActive sea boolean explícito
        let isActive = service.isActive;
        if (isActive === null || isActive === undefined) {
          logger.warn('Service has null/undefined isActive, defaulting to true', { serviceId: service.id });
          isActive = true;
        }
        // Convertir a boolean primitivo si es necesario
        return {
          ...service,
          isActive: Boolean(isActive)
        };
      });

      setAllServices(normalizedData);
      // Los filtros se aplican automáticamente con useEffect
    } catch (error) {
      logger.error('Error loading services', error);
      // R-46: setLoadError para mostrar <ErrorMessage onRetry> — el toast solo no da retry visible (WAVE H5).
      setLoadError(true);
    } finally {
      setLoading(false);
    }
  };

  //  V17: Efecto para aplicar filtros cuando cambian
  useEffect(() => {
    if (allServices.length === 0) return;

    let filtered = [...allServices];

    //  FIX #1-5: Filtrar por estado con manejo robusto de null/undefined
    if (filter === 'active') {
      //  FIX: Manejar null/undefined como false, solo true es activo
      filtered = filtered.filter(s => s.isActive === true || s.isActive === Boolean(true));
    } else if (filter === 'archived') {
      //  FIX: Manejar null/undefined como archivado, solo false explícito es archivado
      filtered = filtered.filter(s => !s.isActive || s.isActive === false || s.isActive === null || s.isActive === undefined);
    }
    // 'all' no filtra por estado - muestra todos

    // Filtrar por búsqueda
    if (searchTerm && searchTerm.trim()) {
      const searchLower = searchTerm.toLowerCase();
      filtered = filtered.filter(s => 
        s.name.toLowerCase().includes(searchLower) ||
        (s.description && s.description.toLowerCase().includes(searchLower))
      );
    }

    setServices(filtered);
  }, [filter, searchTerm, allServices]);

  const handleSearch = (term) => {
    setSearchTerm(term);
    // Los filtros se aplican automáticamente con useEffect
  };

  const handleOpenModal = (service = null) => {
    if (service) {
      //  Validación: No permitir editar servicios archivados
      if (!service.isActive) {
        showToast('No se puede editar un servicio archivado. Reactívalo primero.', 'warning');
        return;
      }
      
      setEditingService(service);
      // Prellenar precios desde la respuesta del backend (multi-moneda Q8=B).
      // parsePricesFromResponse convierte el array prices[] a los 4 campos del formulario.
      const parsedPrices = parsePricesFromResponse(service.prices);
      setFormData({
        name: service.name,
        description: service.description || '',
        durationMinutes: service.durationMinutes,
        //  V17: Eliminado breakAfterMinutes
        maxCapacity: service.maxCapacity,
        // Multi-moneda: precargar desde service.prices (no desde service.price que ya no existe)
        arsEnabled: parsedPrices.arsEnabled,
        arsAmount: parsedPrices.arsAmount,
        usdEnabled: parsedPrices.usdEnabled,
        usdAmount: parsedPrices.usdAmount,
        isActive: service.isActive,
        isDefaultForNewProfessionals: service.isDefaultForNewProfessionals || false, //  V18
        // MercadoPago deposit fields (D4 + LF-1 2026-04-28)
        depositRequired: service.depositRequired || false,
        // LF-1: cargar modo guardado; fallback a 'PERCENT' para servicios legacy sin modo.
        depositMode: service.depositMode || 'PERCENT',
        depositPercent: service.depositPercent ?? null,
        depositAmount: service.depositAmount ?? null,
        // E-004 Opción B: cargar valores actuales desde la entity
        isMostRequested: service.isMostRequested || false,
        creditCost: service.creditCost || 1,
        // defaultMeetingUrl ELIMINADO (2026-05-10). Ver Branch.meetingUrl.
        // LF-7 Info Block (2026-04-28): cargar valores actuales del servicio
        infoBlockEnabled: service.infoBlockEnabled || false,
        infoBlockContent: service.infoBlockContent || '',
      });
    } else {
      setEditingService(null);
      setFormData({
        name: '',
        description: '',
        durationMinutes: 60,
        //  V17: Eliminado breakAfterMinutes - los servicios no tienen descanso
        maxCapacity: 1,
        // Multi-moneda: defaults para nuevo servicio (ARS activo, USD desactivado)
        arsEnabled: true,
        arsAmount: '',
        usdEnabled: false,
        usdAmount: '',
        isActive: true,
        isDefaultForNewProfessionals: false, //  V18
        // MercadoPago deposit fields (D4 + LF-1 2026-04-28)
        depositRequired: false,
        depositMode: 'PERCENT', // LF-1: default modo porcentaje para servicios nuevos
        depositPercent: null,
        depositAmount: null,
        // E-004 Opción B: defaults para nuevo servicio
        isMostRequested: false,
        creditCost: 1,
        // defaultMeetingUrl ELIMINADO (2026-05-10). Ver Branch.meetingUrl.
        // LF-7 Info Block (2026-04-28): apagado por defecto en nuevo servicio
        infoBlockEnabled: false,
        infoBlockContent: '',
      });
    }
    setShowModal(true);
  };

  const handleCloseModal = () => {
    setShowModal(false);
    setEditingService(null);
    // G1 — Resetear estado PayPal al cerrar el modal: si el owner conectó PayPal
    // en otra pestaña y vuelve a crear un servicio, queremos consultar de nuevo.
    setPaypalConnected(null);
    setPaypalCheckDone(false);
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    
    //  FIX S10: Validaciones frontend antes de enviar
    const duration = parseInt(formData.durationMinutes);
    
    if (isNaN(duration) || duration <= 0) {
      showToast('La duración debe ser mayor a 0 minutos', 'warning');
      return;
    }
    
    if (duration > 1440) {
      showToast('La duración no puede ser mayor a 1440 minutos (24 horas)', 'warning');
      return;
    }
    
    //  FIX S11: Validación de capacidad
    const capacity = parseInt(formData.maxCapacity);

    if (isNaN(capacity) || capacity <= 0) {
      showToast('La capacidad debe ser al menos 1', 'warning');
      return;
    }

    // Validación multi-moneda: al menos una moneda activa con monto > 0.
    // El backend también valida, pero el frontend da el mensaje antes de la llamada de red.
    const pricesPayload = buildPricesPayload(formData);
    if (pricesPayload.length === 0) {
      showToast('Necesitás cargar al menos un precio para tu servicio', 'warning');
      return;
    }

    try {
      // Construir payload sin los campos auxiliares del formulario (arsEnabled, arsAmount, etc.)
      // y con la lista `prices` que el backend espera.
      const { arsEnabled, arsAmount, usdEnabled, usdAmount, ...restFormData } = formData;
      const payload = { ...restFormData, prices: pricesPayload };

      if (editingService) {
        await updateService(editingService.id, payload);
        showToast('Servicio actualizado exitosamente', 'success');
      } else {
        await createService(payload);
        showToast('Servicio creado exitosamente', 'success');
      }
      
      handleCloseModal();
      loadServices();
    } catch (error) {
      logger.error('Error saving service', error);

      const errorMessage = error.response?.data?.message || error.response?.data || 'Error al guardar servicio';

      //  FIX: Si es un error de nombre duplicado, mostrar como warning
      if (typeof errorMessage === 'string' && errorMessage.includes('Ya existe un servicio con el nombre')) {
        showToast(errorMessage, 'warning');
      } else {
        showToast(typeof errorMessage === 'string' ? errorMessage : 'Error al guardar servicio', 'error');
      }

      // BUG-FIX 2026-05-28 (defense-in-depth): recargar lista en el catch del CREATE.
      // El backend ahora envuelve todo en @Transactional para rollback completo, pero si
      // alguna vez un path deja datos parciales (ej: futuro endpoint que se agregue al chain
      // sin transacción coherente), el owner verá la lista coherente con la realidad de DB en
      // lugar del state local stale. Solo en CREATE — en UPDATE el servicio ya existe y la
      // recarga no aporta nada relevante en path de error.
      if (!editingService) {
        loadServices();
      }
    }
  };

  const handleDeactivate = async (serviceId) => {
    if (!confirm('¿Está seguro de archivar este servicio?')) return;

    try {
      await deleteService(serviceId);
      showToast('Servicio archivado', 'success');
      loadServices();
    } catch (error) {
      logger.error('Error deactivating service', error);
      showToast('Error al archivar servicio: ' + error.message, 'error');
    }
  };

  const handleActivate = async (serviceId) => {
    try {
      await activateService(serviceId);
      showToast('Servicio reactivado', 'success');
      loadServices();
    } catch (error) {
      logger.error('Error activating service', error);
      showToast('Error al reactivar servicio: ' + error.message, 'error');
    }
  };

  /**
   * Para mostrar el precio en la tarjeta del listado de servicios (panel dueño).
   * Muestra todos los precios activos del servicio separados por " / ".
   * El dueño ve todos los precios configurados, no solo el default del cliente.
   *
   * Ejemplo: "$15.000 / USD $50,00"
   */
  const formatServicePrices = (prices) => {
    if (!prices || prices.length === 0) return 'Sin precio configurado';
    const active = prices.filter(p => p.active !== false);
    if (active.length === 0) return 'Sin precio configurado';
    return active.map(p => {
      if (p.currency === 'ARS') {
        return new Intl.NumberFormat('es-AR', { style: 'currency', currency: 'ARS' }).format(p.amount);
      }
      if (p.currency === 'USD') {
        return `USD $${Number(p.amount).toLocaleString('es-AR', { minimumFractionDigits: 2 })}`;
      }
      return `${p.currency} ${Number(p.amount).toLocaleString('es-AR')}`;
    }).join(' / ');
  };

  //  V17: Gestionar profesionales de un servicio
  const handleManageProfessionals = async (service) => {
    setSelectedServiceForProfessionals(service);
    setShowProfessionalsModal(true);
    await loadProfessionalsForService(service.id);
  };

  const loadProfessionalsForService = async (serviceId) => {
    if (!currentCompany?.companyId) {
      showToast('No hay empresa seleccionada', 'error');
      return;
    }

    setLoadingProfessionals(true);
    try {
      // Cargar todos los profesionales de la empresa
      const allProfs = await ownerAPI.getProfessionals(currentCompany.companyId);
      setProfessionals(allProfs);

      //  V17: Cargar profesionales que tienen este servicio asignado
      // Hacemos llamadas en paralelo para mejorar el rendimiento
      const profServicesPromises = allProfs.map(prof => 
        ownerAPI.getProfessionalServices(prof.id)
          .then(services => ({ profId: prof.id, services }))
          .catch(err => {
            logger.warn('Error loading services for professional', null, { professionalId: prof.id });
            return { profId: prof.id, services: [] };
          })
      );

      const profServicesResults = await Promise.all(profServicesPromises);
      const profsWithService = profServicesResults
        .filter(result => result.services.some(s => s.id === serviceId))
        .map(result => result.profId);
      
      setServiceProfessionals(profsWithService);
    } catch (error) {
      logger.error('Error loading professionals', error);
      showToast('Error al cargar profesionales: ' + error.message, 'error');
    } finally {
      setLoadingProfessionals(false);
    }
  };

  const handleToggleProfessionalService = async (professionalId) => {
    if (!selectedServiceForProfessionals) return;

    const hasService = serviceProfessionals.includes(professionalId);
    
    if (hasService) {
      //  V18: Obtener preview antes de mostrar modal de confirmación
      try {
        const prof = professionals.find(p => p.id === professionalId);
        const previewData = await ownerAPI.previewServiceRemoval(professionalId, selectedServiceForProfessionals.id);
        
        setPendingRemoval({
          professionalId,
          professionalName: prof?.fullName || prof?.name || 'Profesional',
          previewData
        });
        setShowRemoveConfirmModal(true);
      } catch (error) {
        logger.error('Error getting removal preview', error);
        showToast('Error al obtener información de impacto: ' + error.message, 'error');
      }
    } else {
      // Asignar servicio directamente
      try {
        await ownerAPI.assignServiceToProfessional(professionalId, selectedServiceForProfessionals.id);
        setServiceProfessionals(prev => [...prev, professionalId]);
        showToast('Servicio asignado al profesional', 'success');
      } catch (error) {
        logger.error('Error assigning service', error);
        showToast('Error al asignar servicio: ' + error.message, 'error');
      }
    }
  };
  
  /**
   *  V18: Confirmar y ejecutar remoción de servicio.
   */
  const handleConfirmRemoveService = async () => {
    if (!pendingRemoval || !selectedServiceForProfessionals) return;
    
    try {
      const result = await ownerAPI.removeServiceFromProfessional(
        pendingRemoval.professionalId, 
        selectedServiceForProfessionals.id
      );
      
      setServiceProfessionals(prev => prev.filter(id => id !== pendingRemoval.professionalId));
      
      // Mostrar resultado detallado
      if (result.hasOrphanedReservedAppointments) {
        showToast(
          ` ${result.message}`,
          'warning',
          8000
        );
      } else {
        showToast(result.message || 'Servicio removido del profesional', 'success');
      }
    } catch (error) {
      logger.error('Error removing service', error);
      showToast('Error al remover servicio: ' + error.message, 'error');
    } finally {
      setShowRemoveConfirmModal(false);
      setPendingRemoval(null);
    }
  };

  /**
   *  V18: Seleccionar o deseleccionar todos los profesionales del servicio.
   */
  const handleToggleAllProfessionals = async () => {
    if (!selectedServiceForProfessionals || professionals.length === 0) return;

    const allSelected = serviceProfessionals.length === professionals.length;
    
    try {
      if (allSelected) {
        // Deseleccionar todos
        const removePromises = serviceProfessionals.map(profId => 
          ownerAPI.removeServiceFromProfessional(profId, selectedServiceForProfessionals.id)
        );
        await Promise.all(removePromises);
        setServiceProfessionals([]);
        showToast('Servicio removido de todos los profesionales', 'success');
      } else {
        // Seleccionar todos
        const professionalIdsToAdd = professionals
          .filter(prof => !serviceProfessionals.includes(prof.id))
          .map(prof => prof.id);
        
        const assignPromises = professionalIdsToAdd.map(profId =>
          ownerAPI.assignServiceToProfessional(profId, selectedServiceForProfessionals.id)
        );
        await Promise.all(assignPromises);
        
        setServiceProfessionals(professionals.map(prof => prof.id));
        showToast('Servicio asignado a todos los profesionales', 'success');
      }
    } catch (error) {
      logger.error('Error toggling all professionals', error);
      showToast('Error al actualizar servicios: ' + error.message, 'error');
      // Recargar estado actual para sincronizar
      await loadProfessionalsForService(selectedServiceForProfessionals.id);
    }
  };

  const handleCloseProfessionalsModal = () => {
    setShowProfessionalsModal(false);
    setSelectedServiceForProfessionals(null);
    setProfessionals([]);
    setServiceProfessionals([]);
  };

  if (loading) {
    return <div className="loading"><LoadingSpinnerBlock minHeight="240px" /></div>;
  }

  if (loadError) {
    return (
      <ErrorMessage
        message="No pudimos cargar los servicios. Revisá tu conexión e intentá de nuevo."
        onRetry={loadServices}
      />
    );
  }

  return (
    <div className="services-management">
      <div className="services-header">
        <h2>Gestión de Servicios</h2>
        <Button onClick={() => handleOpenModal()}>
          + Nuevo Servicio
        </Button>
      </div>

      <div className="services-filters">
        <div className="services-search">
          <Input
            type="text"
            placeholder="Buscar servicios..."
            value={searchTerm}
            onChange={(e) => handleSearch(e.target.value)}
          />
        </div>
        <div className="services-filter-buttons">
          <button
            className={`filter-btn ${filter === 'all' ? 'active' : ''}`}
            onClick={() => setFilter('all')}
          >
            Todos ({allServices.length})
          </button>
          <button
            className={`filter-btn ${filter === 'active' ? 'active' : ''}`}
            onClick={() => setFilter('active')}
          >
            Activos ({allServices.filter(s => s.isActive === true || s.isActive === Boolean(true)).length})
          </button>
          <button
            className={`filter-btn ${filter === 'archived' ? 'active' : ''}`}
            onClick={() => setFilter('archived')}
          >
            Archivados ({allServices.filter(s => !s.isActive || s.isActive === false || s.isActive === null || s.isActive === undefined).length})
          </button>
        </div>
      </div>

      <div className="services-grid">
        {services.length === 0 ? (
          <div className="empty-state">
            <p>No hay servicios registrados</p>
            <Button onClick={() => handleOpenModal()}>
              Crear primer servicio
            </Button>
          </div>
        ) : (
          services.map(service => (
            <Card key={service.id} className="service-card">
              <div className="service-header">
                <h3>{service.name}</h3>
                <div className="service-header-badges">
                  {/* E-004: badge admin refleja el estado real de la columna isMostRequested */}
                  {service.isMostRequested && (
                    <span className="service-badge-most-requested">Más pedido</span>
                  )}
                  <span className={`service-status ${service.isActive ? 'active' : 'inactive'}`}>
                    {service.isActive ? 'Activo' : 'Inactivo'}
                  </span>
                </div>
              </div>

              {service.description && (
                <p className="service-description">{service.description}</p>
              )}

              <div className="service-details">
                <div className="detail-item">
                  <span className="detail-label">Duración:</span>
                  <span className="detail-value">{service.durationMinutes} min</span>
                </div>
                
                {/*  V17: Eliminado descanso - los servicios no tienen descanso */}
                
                <div className="detail-item">
                  <span className="detail-label">Capacidad:</span>
                  <span className="detail-value">
                    {service.maxCapacity === 1 ? 'Individual' : `${service.maxCapacity} personas`}
                  </span>
                </div>

                <div className="detail-item">
                  <span className="detail-label">Precio:</span>
                  <span className="detail-value price">{formatServicePrices(service.prices)}</span>
                </div>
              </div>

              <div className="service-actions">
                <Button 
                  variant="secondary" 
                  size="small"
                  onClick={() => handleOpenModal(service)}
                  disabled={!service.isActive} //  Deshabilitar si está archivado
                  title={!service.isActive ? 'Reactiva el servicio para editarlo' : 'Editar servicio'}
                >
                  Editar
                </Button>
                
                <Button 
                  variant="info" 
                  size="small"
                  onClick={() => handleManageProfessionals(service)}
                  title="Gestionar profesionales asignados a este servicio"
                >
                   Profesionales
                </Button>
                
                {/*  V17: Solo mostrar el botón correspondiente según el estado */}
                {service.isActive ? (
                  <Button 
                    variant="danger" 
                    size="small"
                    onClick={() => handleDeactivate(service.id)}
                  >
                    Archivar
                  </Button>
                ) : (
                  <Button 
                    variant="success" 
                    size="small"
                    onClick={() => handleActivate(service.id)}
                  >
                    Reactivar
                  </Button>
                )}
              </div>
            </Card>
          ))
        )}
      </div>

      {showModal && (
        <Modal
          isOpen={showModal}
          onClose={handleCloseModal}
          title={editingService ? 'Editar Servicio' : 'Nuevo Servicio'}
        >
          <form onSubmit={handleSubmit} className="service-form">
            <div className="form-group">
              <label htmlFor="name">Nombre del Servicio *</label>
              <Input
                id="name"
                type="text"
                required
                value={formData.name}
                onChange={(e) => setFormData({ ...formData, name: e.target.value })}
                placeholder="Ej: Consulta Individual"
              />
            </div>

            <div className="form-group">
              <label htmlFor="description">Descripción</label>
              <textarea
                id="description"
                value={formData.description}
                onChange={(e) => setFormData({ ...formData, description: e.target.value })}
                placeholder="Descripción del servicio (opcional)"
                rows="3"
              />
            </div>

            <div className="form-row">
              <div className="form-group">
                <label htmlFor="durationMinutes">Duración (minutos) *</label>
                <Input
                  id="durationMinutes"
                  type="number"
                  required
                  min="1"
                  max="1440"
                  value={formData.durationMinutes}
                  onChange={(e) => setFormData({ ...formData, durationMinutes: parseInt(e.target.value) })}
                />
                <small>Mínimo: 1 minuto, Máximo: 1440 minutos (24 horas)</small>
              </div>

              {/*  V17: Eliminado campo de descanso - los servicios no tienen descanso */}
            </div>

            <div className="form-row">
              <div className="form-group">
                <label htmlFor="maxCapacity">Capacidad máxima *</label>
                <Input
                  id="maxCapacity"
                  type="number"
                  required
                  min="1"
                  value={formData.maxCapacity}
                  onChange={(e) => setFormData({ ...formData, maxCapacity: parseInt(e.target.value) })}
                />
                <small>1 = Individual, &gt;1 = Grupal</small>
              </div>
            </div>

            {/* ── Precios multi-moneda (CEO Q8=B 2026-05-10) ──
                El owner elige qué monedas activa y carga un monto por moneda.
                Al desmarcar una moneda, el campo de monto se oculta y el valor se descarta
                al enviar — así no quedan precios huérfanos en el backend.
                Validación: al menos una moneda activa con monto > 0 (también validado en backend). */}
            <div className="form-group form-group--prices-section">
              <label className="form-group__section-label">
                ¿En qué monedas cobrás este servicio?
              </label>

              {/* Fila de checkboxes lado a lado */}
              <div className="form-group__currency-checkboxes">
                <label className="checkbox-label">
                  <input
                    type="checkbox"
                    checked={formData.arsEnabled}
                    onChange={(e) => {
                      const checked = e.target.checked;
                      setFormData({
                        ...formData,
                        arsEnabled: checked,
                        // Descartar el monto al desmarcar para no enviar datos basura al backend
                        arsAmount: checked ? formData.arsAmount : '',
                      });
                    }}
                  />
                  <span>ARS (Pesos)</span>
                </label>
                <label className="checkbox-label">
                  <input
                    type="checkbox"
                    checked={formData.usdEnabled}
                    onChange={async (e) => {
                      const checked = e.target.checked;
                      setFormData({
                        ...formData,
                        usdEnabled: checked,
                        // Descartar el monto al desmarcar para no enviar datos basura al backend
                        usdAmount: checked ? formData.usdAmount : '',
                      });

                      // G1 — Consultar estado PayPal la primera vez que el owner activa USD,
                      // una sola vez por sesión del modal (paypalCheckDone evita llamadas repetidas).
                      // Sin PayPal conectado el servicio se crea igual — es solo aviso informativo (Q4=sin barrera).
                      if (checked && !paypalCheckDone) {
                        setPaypalCheckDone(true);
                        try {
                          const status = await getPaypalStatus();
                          setPaypalConnected(status?.connected === true);
                        } catch {
                          // Si el endpoint falla, preferimos NO mostrar el aviso antes que bloquear al owner.
                          // El aviso es informativo — su ausencia no es crítica.
                          setPaypalConnected(true);
                        }
                      }
                    }}
                  />
                  <span>USD (Dólares)</span>
                </label>
              </div>

              {/* G2 — Aviso suave PayPal: visible cuando USD está activo y PayPal no está conectado.
                  [UX-LOCK] Amarillo informativo (no rojo): el servicio SE CREA IGUAL, no es un error.
                  Q4=sin barrera (CEO 2026-05-11) — solo informar, nunca bloquear el submit.
                  Se oculta automáticamente si el owner desmarca USD o si PayPal ya está conectado. */}
              {formData.usdEnabled && paypalConnected === false && (
                <div
                  className="services-paypal-warning"
                  role="alert"
                  aria-live="polite"
                >
                  <span className="services-paypal-warning__icon" aria-hidden="true">⚠️</span>
                  <span className="services-paypal-warning__text">
                    Para cobrar en dólares necesitás PayPal conectado. Tu servicio se va a crear igual,
                    pero los clientes del exterior no van a poder pagar en USD hasta que conectes PayPal.{' '}
                    <a
                      href="/owner/company-settings?tab=integrations"
                      className="services-paypal-warning__link"
                    >
                      Conectar ahora →
                    </a>
                  </span>
                </div>
              )}

              {/* Campos de monto — solo visibles cuando la moneda está activada */}
              <div className="form-group__currency-amounts">
                {formData.arsEnabled && (
                  <div className="form-group__currency-amount-row">
                    <label htmlFor="arsAmount">Precio en pesos (ARS) *</label>
                    <Input
                      id="arsAmount"
                      type="number"
                      min="0.01"
                      step="0.01"
                      placeholder="Ej: 15000"
                      value={formData.arsAmount}
                      onChange={(e) => setFormData({ ...formData, arsAmount: e.target.value })}
                    />
                  </div>
                )}
                {formData.usdEnabled && (
                  <div className="form-group__currency-amount-row">
                    <label htmlFor="usdAmount">Precio en dólares (USD) *</label>
                    <Input
                      id="usdAmount"
                      type="number"
                      min="0.01"
                      step="0.01"
                      placeholder="Ej: 50"
                      value={formData.usdAmount}
                      onChange={(e) => setFormData({ ...formData, usdAmount: e.target.value })}
                    />
                  </div>
                )}
              </div>

              <small className="form-group__hint">
                Podés cobrar en pesos, en dólares o en ambas monedas según el cliente.
              </small>
            </div>

            {/*  V18: Checkbox para auto-asignación a nuevos profesionales */}
            <div className="form-group">
              <label className="checkbox-label">
                <input
                  type="checkbox"
                  checked={formData.isDefaultForNewProfessionals}
                  onChange={(e) => setFormData({ ...formData, isDefaultForNewProfessionals: e.target.checked })}
                />
                <span>Asignar automáticamente a nuevos profesionales</span>
              </label>
              <small className="form-group__hint">
                Si está marcado, este servicio se asignará automáticamente a profesionales que acepten invitaciones
              </small>
            </div>

            {/* E-004 Opción B (2026-04-20): badge social proof + créditos */}
            {/* isMostRequested: muestra badge "Más pedido" en la vista pública del cliente */}
            <div className="form-group form-group--dynamic-flags">
              <label className="form-group__section-label">
                Destacar en reservas online
              </label>
              <label className="checkbox-label">
                <input
                  type="checkbox"
                  checked={formData.isMostRequested}
                  onChange={(e) => setFormData({ ...formData, isMostRequested: e.target.checked })}
                />
                <span>Mostrar como "Más pedido"</span>
              </label>
              <small className="form-group__hint">
                Muestra un badge en la lista de servicios que ven los clientes al reservar.
                Usalo para destacar el servicio más popular y aumentar conversiones.
              </small>
            </div>

            {/* Sistema de créditos: el campo existe en el backend (creditCost en Service entity)
                pero la infraestructura de cobro por créditos no está implementada todavía.
                Se muestra deshabilitado para que el owner sepa que la feature viene — sin
                ocultarla del DOM. No puede seleccionarse ni modificarse hasta que el sistema
                esté operativo. [UX-LOCK] Próximamente — CEO decisión 2026-05-12. */}
            <div
              className="form-group form-group--disabled"
              title="El sistema de créditos estará disponible próximamente"
            >
              <label htmlFor="creditCost" className="form-group__label-with-badge">
                Costo en créditos
                <span className="form-group__coming-soon-badge" aria-label="Próximamente disponible">
                  Próximamente
                </span>
              </label>
              <Input
                id="creditCost"
                type="number"
                min="1"
                value={formData.creditCost}
                onChange={(e) => setFormData({ ...formData, creditCost: parseInt(e.target.value) || 1 })}
                disabled
              />
              <small className="form-group__hint">
                Próximamente vas a poder cobrar este servicio en créditos (paquetes de sesiones).
                Por ahora usá el precio en pesos o dólares.
              </small>
            </div>

            {/* MercadoPago: configuración de seña (D4 + LF-1 2026-04-28)
                LF-1: el owner puede elegir seña por PORCENTAJE del precio o MONTO FIJO.
                [UX-LOCK] Default PERCENT: la mayoría de negocios cobra % del total.
                Monto fijo (legacy D4) sigue disponible para retrocompatibilidad.
                NO hardcodear ningún valor — el owner configura su propio %. */}
            <div className="form-group form-group--mp-section">
              <label className="form-group__section-label">
                Pago online con MercadoPago
              </label>
              <label className="checkbox-label">
                <input
                  type="checkbox"
                  checked={formData.depositRequired}
                  onChange={(e) => {
                    const checked = e.target.checked;
                    setFormData({
                      ...formData,
                      depositRequired: checked,
                      // BUG-FIX 2026-05-28: al desactivar el toggle, restablecer depositMode al
                      // default 'PERCENT' para que la UI quede consistente si se reactiva. El
                      // backend ahora ignora depositMode cuando depositRequired=false (gate en
                      // ServiceController), pero limpiar acá es defense-in-depth para que el
                      // payload sea coherente con el state visual.
                      depositMode: checked ? formData.depositMode : 'PERCENT',
                      depositPercent: checked ? formData.depositPercent : null,
                      depositAmount: checked ? formData.depositAmount : null,
                    });
                  }}
                />
                <span>Requerir seña al reservar</span>
              </label>
              <small className="form-group__hint">
                El cliente debe pagar online al confirmar el turno (solo si la empresa tiene MercadoPago conectado)
              </small>

              {formData.depositRequired && (
                <div className="form-group__deposit-config">
                  {/* LF-1: selector de modo — radio buttons PORCENTAJE / MONTO FIJO */}
                  <div className="form-group__deposit-mode">
                    <span className="form-group__deposit-mode-label">Tipo de seña:</span>
                    <label className="radio-label">
                      <input
                        type="radio"
                        name="depositMode"
                        value="PERCENT"
                        checked={formData.depositMode === 'PERCENT'}
                        onChange={() => setFormData({
                          ...formData,
                          depositMode: 'PERCENT',
                          // Al cambiar a PERCENT, limpiar monto fijo (XOR invariant)
                          depositAmount: null,
                        })}
                      />
                      <span>Porcentaje del precio</span>
                    </label>
                    <label className="radio-label">
                      <input
                        type="radio"
                        name="depositMode"
                        value="FIXED"
                        checked={formData.depositMode === 'FIXED'}
                        onChange={() => setFormData({
                          ...formData,
                          depositMode: 'FIXED',
                          // Al cambiar a FIXED, limpiar porcentaje (XOR invariant)
                          depositPercent: null,
                        })}
                      />
                      <span>Monto fijo (ARS)</span>
                    </label>
                  </div>

                  {/* Campo condicional: porcentaje (solo cuando depositMode = PERCENT) */}
                  {formData.depositMode === 'PERCENT' && (
                    <div className="form-group__deposit-percent">
                      <label className="form-group__deposit-label">
                        Porcentaje de la seña (%) — ej: 35 para cobrar el 35% del precio
                      </label>
                      <input
                        type="number"
                        min="1"
                        max="100"
                        step="0.01"
                        placeholder="Ej: 35"
                        value={formData.depositPercent ?? ''}
                        onChange={(e) => setFormData({
                          ...formData,
                          depositPercent: e.target.value ? parseFloat(e.target.value) : null,
                        })}
                        className="form-group__deposit-input"
                      />
                      {/* Vista previa del monto de seña calculado sobre el precio en ARS.
                          Solo aplica cuando hay precio ARS configurado — la seña en VINDA
                          se calcula sobre el precio en pesos (MercadoPago Argentina). */}
                      {formData.depositPercent && formData.arsEnabled && Number(formData.arsAmount) > 0 && (
                        <small className="form-group__deposit-preview">
                          Seña estimada:{' '}
                          {new Intl.NumberFormat('es-AR', { style: 'currency', currency: 'ARS' })
                            .format((Number(formData.arsAmount) * formData.depositPercent) / 100)}
                          {' '}({formData.depositPercent}% de {new Intl.NumberFormat('es-AR', { style: 'currency', currency: 'ARS' }).format(Number(formData.arsAmount))})
                        </small>
                      )}
                    </div>
                  )}

                  {/* Campo condicional: monto fijo (solo cuando depositMode = FIXED) */}
                  {formData.depositMode === 'FIXED' && (
                    <div className="form-group__deposit-amount">
                      <label className="form-group__deposit-label">
                        Monto de la seña (ARS) — dejar vacío para cobrar el precio completo
                      </label>
                      <input
                        type="number"
                        min="0"
                        step="0.01"
                        placeholder="Ej: 1000"
                        value={formData.depositAmount ?? ''}
                        onChange={(e) => setFormData({
                          ...formData,
                          depositAmount: e.target.value ? parseFloat(e.target.value) : null,
                        })}
                        className="form-group__deposit-input"
                      />
                    </div>
                  )}
                </div>
              )}
            </div>

            {/* Bloque "Sesión virtual" ELIMINADO (2026-05-10 CEO Q3).
                El link de sesión virtual se configura ahora por sucursal/sala virtual
                en la sección de Sucursales. */}

            {/* LF-7 Info Block (2026-04-28 → plain-text 2026-05-10).
                CEO decision 2026-05-10: campo de texto plano, sin HTML.
                Owners no-técnicos no deben escribir etiquetas. Saltos de línea
                se preservan con white-space:pre-wrap en el render del cliente.
                El sanitizer backend (jsoup) y DOMPurify en ServiceSelector se mantienen
                como defensa-en-profundidad para contenido legacy. */}
            <div className="form-group form-group--info-block-section">
              <label className="form-group__section-label">
                Información adicional del servicio
              </label>
              <label className="checkbox-label">
                <input
                  type="checkbox"
                  checked={formData.infoBlockEnabled}
                  onChange={(e) => setFormData({ ...formData, infoBlockEnabled: e.target.checked })}
                />
                <span>Mostrar botón de información en la vista del cliente</span>
              </label>
              <small className="form-group__hint">
                Cuando está activo, los clientes ven un ícono (i) junto al servicio al reservar.
                Al tocarlo, se abre un panel con el texto que escribas abajo.
              </small>

              {formData.infoBlockEnabled && (
                <div className="form-group__info-block-editor">
                  <label className="form-group__info-block-label">
                    Contenido del panel informativo
                  </label>
                  <textarea
                    className="form-group__info-block-textarea"
                    rows="6"
                    placeholder={"Describí tu servicio acá.\n• ¿Qué incluye?\n• ¿Qué necesita el cliente saber antes?"}
                    value={formData.infoBlockContent}
                    onChange={(e) => setFormData({ ...formData, infoBlockContent: e.target.value })}
                  />
                  {/* Plain text only — no HTML. Saltos de línea con Enter, punto. */}
                  <small className="form-group__hint">
                    Texto plano. Podés usar saltos de línea (Enter) para organizar el contenido.
                    No se admite formato HTML ni Markdown.
                  </small>

                  {/* Vista previa en texto plano — white-space:pre-wrap preserva saltos de línea
                      sin interpretar HTML. Reemplaza dangerouslySetInnerHTML (CEO 2026-05-10). */}
                  {formData.infoBlockContent && formData.infoBlockContent.trim() && (
                    <div className="form-group__info-block-preview">
                      <span className="form-group__info-block-preview-label">Vista previa:</span>
                      <div
                        className="form-group__info-block-preview-content"
                        style={{ whiteSpace: 'pre-wrap' }}
                      >
                        {formData.infoBlockContent}
                      </div>
                    </div>
                  )}
                </div>
              )}
            </div>

            <div className="form-actions">
              <Button type="button" variant="secondary" onClick={handleCloseModal}>
                Cancelar
              </Button>
              <Button type="submit">
                {editingService ? 'Actualizar' : 'Crear'}
              </Button>
            </div>
          </form>
        </Modal>
      )}

      {/*  V17: Modal para gestionar profesionales de un servicio */}
      {showProfessionalsModal && selectedServiceForProfessionals && (
        <Modal
          isOpen={showProfessionalsModal}
          onClose={handleCloseProfessionalsModal}
          title={`Profesionales - ${selectedServiceForProfessionals.name}`}
        >
          <div className="professionals-service-management">
            {loadingProfessionals ? (
              <div className="loading"><LoadingSpinnerBlock minHeight="180px" /></div>
            ) : professionals.length === 0 ? (
              <div className="empty-state">
                <p>No hay profesionales en la empresa</p>
              </div>
            ) : (
              <>
                <p className="modal-description">
                  Seleccioná los profesionales que pueden ofrecer este servicio.
                </p>
                
                {/*  V18: Botón para seleccionar/deseleccionar todos */}
                <div className="professionals-toggle-all">
                  <Button
                    variant="info"
                    size="small"
                    onClick={handleToggleAllProfessionals}
                    className="professionals-toggle-all__btn"
                  >
                    {serviceProfessionals.length === professionals.length ? ' Deseleccionar Todos' : ' Seleccionar Todos'}
                  </Button>
                </div>
                
                <div className="professionals-list">
                  {professionals.map(prof => {
                    const hasService = serviceProfessionals.includes(prof.id);
                    return (
                      <div key={prof.id} className="professional-item">
                        <label className="professional-checkbox">
                          <input
                            type="checkbox"
                            checked={hasService}
                            onChange={() => handleToggleProfessionalService(prof.id)}
                          />
                          <span className="professional-name">{prof.fullName || prof.name}</span>
                          {prof.email && (
                            <span className="professional-email">{prof.email}</span>
                          )}
                        </label>
                      </div>
                    );
                  })}
                </div>
                <div className="modal-footer">
                  <Button onClick={handleCloseProfessionalsModal}>
                    Cerrar
                  </Button>
                </div>
              </>
            )}
          </div>
        </Modal>
      )}
      
      {/*  V18: Modal de confirmación para remover servicio */}
      {showRemoveConfirmModal && pendingRemoval && selectedServiceForProfessionals && (
        <div className="remove-confirm-overlay">
          <div className="remove-confirm-modal">
            <div className="remove-confirm-modal__header">
              <span className="remove-confirm-modal__icon"></span>
              <h3 className="remove-confirm-modal__title">
                Confirmar remoción de servicio
              </h3>
            </div>

            <div className="remove-confirm-modal__body">
              <p className="remove-confirm-modal__text">
                Estás por remover el servicio <strong>"{selectedServiceForProfessionals.name}"</strong> de{' '}
                <strong>{pendingRemoval.professionalName}</strong>.
              </p>

              {pendingRemoval.previewData && pendingRemoval.previewData.totalAffectedAppointments > 0 && (
                <div className="remove-confirm-modal__impact remove-confirm-modal__impact--warning">
                  <p className="remove-confirm-modal__impact-title">
                     Impacto en turnos:
                  </p>
                  <ul className="remove-confirm-modal__impact-list">
                    <li><strong>{pendingRemoval.previewData.totalAffectedAppointments}</strong> turno(s) total afectado(s)</li>
                    {pendingRemoval.previewData.deletedAvailableAppointments > 0 && (
                      <li>
                        <strong>{pendingRemoval.previewData.deletedAvailableAppointments}</strong> turno(s) <strong>sin reservas</strong> serán eliminados automáticamente
                      </li>
                    )}
                    {pendingRemoval.previewData.orphanedReservedAppointments > 0 && (
                      <li className="remove-confirm-modal__orphaned-warning">
                         <strong>{pendingRemoval.previewData.orphanedReservedAppointments}</strong> turno(s) <strong>con reservas</strong> quedarán sin profesional asignado y requerirán reasignación manual
                      </li>
                    )}
                  </ul>
                </div>
              )}

              {(!pendingRemoval.previewData || pendingRemoval.previewData.totalAffectedAppointments === 0) && (
                <div className="remove-confirm-modal__impact remove-confirm-modal__impact--info">
                  <p className="remove-confirm-modal__impact-safe">
                    Este profesional no tiene turnos agendados con este servicio.
                  </p>
                </div>
              )}

              <p className="remove-confirm-modal__disclaimer">
                Esta acción no se puede deshacer fácilmente.
              </p>
            </div>

            <div className="remove-confirm-modal__actions">
              <button
                onClick={() => {
                  setShowRemoveConfirmModal(false);
                  setPendingRemoval(null);
                }}
                className="remove-confirm-modal__cancel-btn"
              >
                Cancelar
              </button>
              <button
                onClick={handleConfirmRemoveService}
                className="remove-confirm-modal__confirm-btn"
              >
                Sí, remover servicio
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

export default ServicesManagement;

