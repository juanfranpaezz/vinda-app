import React, { useState, useEffect, useMemo } from 'react';
import { branchAPI } from '../../../services/api/branchAPI';
import { getPriceDisplay } from '../../../services/api/serviceAPI';
import { LoadingSpinnerBlock } from '../../ui/LoadingSpinner';
import ErrorMessage from '../../ui/ErrorMessage';
import { showToast } from '../../../utils/showToast';
import logger from '../../../utils/logger';
// sanitizeServiceInfoHtml removed: infoBlockContent is now plain text only (CEO 2026-05-10).
// Legacy content stored as HTML will be shown as-is (visible tags) — acceptable tradeoff;
// owners can re-save with plain text. jsoup sanitizer on backend remains for defense-in-depth.
import './styles.css';

/**
 * Paso 0: Selector de servicio
 *
 * @param {Object} props
 * @param {number} props.branchId - ID de la sucursal
 * @param {Function} props.onServiceSelect - Callback al seleccionar servicio
 * @param {Array<number>} [props.filteredServiceIds] - V1.0 Laura: lista de service IDs permitidos
 *   por el routing del BookingFormStep (filtra los servicios visibles antes del search).
 *   null/undefined → muestra TODOS los servicios (comportamiento backward-compat).
 *   [] (vacío) → muestra empty state empático "no hay servicios para tu consulta".
 *   [id1, id2, ...] → filtra services para mostrar solo esos IDs.
 * @param {Object} [props.company] - V1.0 Laura (FIX-F-1 2026-05-22): para construir CTA wa.me
 *   en empty state cuando filteredServiceIds resulta en 0. Usa company.phone (público) o
 *   se degrada gracefully si no hay teléfono.
 */
const ServiceSelector = ({ branchId, onServiceSelect, filteredServiceIds = null, company = null }) => {
  const [services, setServices] = useState([]);
  const [loading, setLoading] = useState(true);
  // Estado de error para fetch — permite retry con <ErrorMessage> (WAVE H5).
  const [loadError, setLoadError] = useState(false);
  const [searchQuery, setSearchQuery] = useState('');
  // LF-7: estado del modal de información del servicio
  const [infoModalService, setInfoModalService] = useState(null); // Service object or null

  useEffect(() => {
    loadServices();
  }, [branchId]);

  const loadServices = async () => {
    try {
      setLoading(true);
      setLoadError(false); // Limpiar error previo antes de reintentar
      const data = await branchAPI.getServices(branchId);
      setServices(data || []);
    } catch (error) {
      logger.error('[ServiceSelector] Error loading services', error);
      // R-46: setLoadError para mostrar <ErrorMessage onRetry> — el toast solo no da retry visible (WAVE H5).
      setLoadError(true);
      setServices([]);
    } finally {
      setLoading(false);
    }
  };

  // V1.0 Laura: aplicar filtro de routing PRIMERO (antes del search por texto).
  // R-46: orden importa — si filtramos por search primero y después por filteredServiceIds,
  // el contador "no se encontraron servicios para 'X'" muestra mensaje incorrecto al cliente
  // (le diría que no hay match en su búsqueda cuando en realidad el routing ya filtró todo).
  const routingFilteredServices = useMemo(() => {
    if (filteredServiceIds == null) return services; // backward compat (null/undefined → todos)
    if (filteredServiceIds.length === 0) return []; // empty state empático
    const allowedIds = new Set(filteredServiceIds);
    return services.filter((s) => allowedIds.has(s.id));
  }, [services, filteredServiceIds]);

  // Filtrar servicios por búsqueda (sobre el set ya filtrado por routing)
  const filteredServices = useMemo(() => {
    if (!searchQuery.trim()) return routingFilteredServices;

    const query = searchQuery.toLowerCase();
    return routingFilteredServices.filter(service =>
      service.name.toLowerCase().includes(query) ||
      service.category?.toLowerCase().includes(query)
    );
  }, [routingFilteredServices, searchQuery]);

  // Agrupar por categoría (si existe) — sobre el set filtrado por routing
  const categories = useMemo(() => {
    const cats = new Set();
    routingFilteredServices.forEach(s => {
      if (s.category) cats.add(s.category);
    });
    return Array.from(cats);
  }, [routingFilteredServices]);

  const handleServiceClick = (service) => {
    onServiceSelect(service);
  };

  if (loading) {
    return (
      <div className="service-selector-loading">
        <LoadingSpinnerBlock minHeight="160px" />
      </div>
    );
  }

  if (loadError) {
    return (
      <ErrorMessage
        message="No pudimos cargar los servicios. Revisá tu conexión e intentá de nuevo."
        onRetry={loadServices}
      />
    );
  }

  if (services.length === 0) {
    return (
      <div className="service-selector-empty">
        <div className="empty-icon"></div>
        <h3>No hay servicios configurados</h3>
        <p>Esta sucursal aún no tiene servicios configurados.</p>
        <div className="bbm-owner-hint">
          {/* FIX-F-CRIT-A (CR-3 Marketing 2026-05-22): voseo criollo argentino.
              Antes: "¿Eres el dueño...?" / "Ve a Mis Servicios..." / "que ofreces" / "tu sucursal".
              CEO directive: castellano argentino consistente. */}
          <p className="bbm-owner-hint__title">
             ¿Sos el dueño de esta empresa?
          </p>
          <p className="bbm-owner-hint__body">
            Andá a <strong>Mis Servicios</strong> en el menú principal para configurar los servicios que ofrecés.
            Esto permitirá que los clientes puedan reservar turnos en tu sucursal.
          </p>
        </div>
      </div>
    );
  }

  // V1.0 Laura: el routing del formulario filtró todo. Empty state empático con CTA acción.
  // FIX-F-1 (CR-1 María 2026-05-22): copy refresh + CTA wa.me activo. La clienta de Laura,
  // ansiosa, no debe quedar en pantalla muerta — le damos UN botón claro para "Contactanos"
  // que abre wa.me con mensaje pre-rellenado, O un fallback "Volver a las preguntas" si
  // no hay teléfono público disponible.
  // R-46: company.phone es PÚBLICO (está en CompanyPublicDTO). NO usamos coordinatorWhatsapp
  // (R1 SECURITY — dato interno del owner, NO se expone en API pública). Para Laura V1.0
  // se asume que ella configura companyPhone = WhatsApp Andy (o un número público de contacto).
  if (routingFilteredServices.length === 0) {
    const companyName = company?.name || 'esta empresa';
    const phone = company?.phone;
    // Construir wa.me URL: phone en formato libre → solo dígitos para wa.me.
    // Si phone empieza con + o tiene espacios/dashes, los limpiamos.
    const phoneDigits = phone ? String(phone).replace(/[^0-9]/g, '') : null;
    const waMessage = `Hola, llené el formulario en ${companyName} y no me apareció un servicio compatible. ¿Me podrían ayudar?`;
    const waUrl = phoneDigits && phoneDigits.length >= 7
      ? `https://wa.me/${phoneDigits}?text=${encodeURIComponent(waMessage)}`
      : null;

    return (
      <div className="service-selector-empty">
        <div className="empty-icon"></div>
        <h3>Capaz necesitamos charlar antes</h3>
        <p>
          Por lo que nos contaste, no encontramos un servicio que coincida exactamente con lo que necesitás.
          Mandanos un mensaje y vemos cómo te podemos ayudar.
        </p>
        {waUrl && (
          <a
            href={waUrl}
            target="_blank"
            rel="noopener noreferrer"
            className="service-selector-empty__cta"
            style={{
              display: 'inline-block',
              marginTop: 'var(--spacing-md, 1rem)',
              padding: '0.75rem 1.5rem',
              background: 'var(--color-primary, #0f3a5a)',
              color: '#fff',
              borderRadius: 'var(--radius-md, 8px)',
              textDecoration: 'none',
              fontWeight: 600,
              minHeight: 'var(--min-touch-target, 44px)',
              lineHeight: '1.5',
            }}
          >
            Contactanos
          </a>
        )}
      </div>
    );
  }

  return (
    <>
    <div className="service-selector">
      {/* Search input */}
      <div className="service-selector-search">
        <input
          type="text"
          placeholder="¿Qué servicio buscás?"
          value={searchQuery}
          onChange={(e) => setSearchQuery(e.target.value)}
          className="service-selector-search-input"
          autoFocus
        />
      </div>

      {/* Chips de categorías (si existen) */}
      {categories.length > 0 && (
        <div className="service-selector-categories">
          {categories.map(cat => (
            <button
              key={cat}
              className="service-category-chip"
              onClick={() => setSearchQuery(cat)}
            >
              {cat}
            </button>
          ))}
        </div>
      )}

      {/* Lista de servicios */}
      <div className="service-selector-list">
        {filteredServices.length === 0 ? (
          <div className="service-selector-no-results">
            <p>No se encontraron servicios para "{searchQuery}"</p>
          </div>
        ) : (
          filteredServices.map(service => (
            <div
              key={service.id}
              className="service-card"
              onClick={() => handleServiceClick(service)}
            >
              <div className="service-card-header">
                <h3 className="service-card-name">{service.name}</h3>
                <div className="service-card-header-right">
                  {service.isMostRequested && (
                    <span className="service-badge-most-requested">Más pedido</span>
                  )}
                  {/* LF-7: botón (i) solo cuando el owner configuró un bloque informativo.
                      stopPropagation evita seleccionar el servicio al hacer clic en (i). */}
                  {service.infoBlockEnabled && service.infoBlockContent && (
                    <button
                      className="service-info-btn"
                      aria-label={`Más información sobre ${service.name}`}
                      title="Más información"
                      onClick={(e) => {
                        e.stopPropagation();
                        setInfoModalService(service);
                      }}
                    >
                      i
                    </button>
                  )}
                </div>
              </div>

              <div className="service-card-details">
                {service.durationMinutes && (
                  <span className="service-detail">
                     {service.durationMinutes}min
                  </span>
                )}
                {/* Multi-moneda (CEO Q8=B 2026-05-10):
                    getPriceDisplay() lee service.prices[] — muestra ARS por defecto,
                    cae a USD si no hay ARS, o "Precio a consultar" si prices está vacío.
                    [UX-LOCK] Pesos como default del cliente — mayoría de clientes de Laura
                    son argentinos. Elección explícita ARS/USD queda para V1.5 (Voto P2=A). */}
                <span className="service-detail">
                   {getPriceDisplay(service.prices)}
                </span>
              </div>

              {service.category && (
                <span className="service-category">{service.category}</span>
              )}
            </div>
          ))
        )}
      </div>
    </div>

      {/* LF-7: Modal de información del servicio (plain-text render — CEO 2026-05-10).
          infoBlockContent es texto plano. white-space:pre-wrap preserva saltos de línea
          sin interpretar HTML. dangerouslySetInnerHTML eliminado; ya no necesario. */}
      {infoModalService && (
        <div
          className="service-info-modal-overlay"
          onClick={() => setInfoModalService(null)}
          role="dialog"
          aria-modal="true"
          aria-label={`Información sobre ${infoModalService.name}`}
        >
          <div
            className="service-info-modal"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="service-info-modal__header">
              <h3 className="service-info-modal__title">{infoModalService.name}</h3>
              <button
                className="service-info-modal__close"
                onClick={() => setInfoModalService(null)}
                aria-label="Cerrar"
              >
                ×
              </button>
            </div>
            {/* Plain text — white-space:pre-wrap preserva saltos de línea del owner. */}
            <div
              className="service-info-modal__content"
              style={{ whiteSpace: 'pre-wrap' }}
            >
              {infoModalService.infoBlockContent}
            </div>
            <div className="service-info-modal__footer">
              <button
                className="service-info-modal__select-btn"
                onClick={() => {
                  setInfoModalService(null);
                  handleServiceClick(infoModalService);
                }}
              >
                Seleccionar este servicio
              </button>
            </div>
          </div>
        </div>
      )}
    </>
  );
};

export default ServiceSelector;

