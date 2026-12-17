import React, { useState, useEffect, useCallback } from 'react';
import { useParams, useNavigate, useLocation } from 'react-router-dom';
import { publicCompaniesAPI } from '../services/api/publicCompaniesAPI';
import { useAuth } from '../state/AuthContext';
import Skeleton, { SkeletonCard, SkeletonAvatar } from '../components/ui/Skeleton';
import { getOrCreateChatRoom } from '../services/api/chatAPI';
import { showToast } from '../utils/showToast';
import BlockedClientBanner from '../components/client/BlockedClientBanner';
// FIX-HC-1 (2026-05-22 Agent C4a): import del BranchBookingModal para bifurcación V1.0 Laura.
// Cuando company.manualConfirmationRequired === true, renderizamos el modal directo desde
// esta página en lugar del flujo legacy de selección sucursal → sala → SelectAppointmentSlot.
// Sin esto, el link de Instagram /reservar/{lauraCompanyId} entra al flujo automático y
// María nunca pasa por el form filtro + BookingWelcome + flujo Laura.
import BranchBookingModal from '../components/booking/BranchBookingModal';
import './BookingLandingPage.css';

/**
 * Página de aterrizaje para reservas compartidas por link o QR.
 *
 * Rutas:
 *   /reservar/:companyId                    → selector de sucursal (o auto-selección si hay 1)
 *   /reservar/:companyId/sucursal/:branchId → muestra directamente los espacios de esa sucursal
 *
 * Flujo:
 *   1. Carga datos públicos de la empresa
 *   2. Si hay branchId en URL → muestra sus espacios directamente
 *   3. Si hay 1 sola sucursal → la selecciona automáticamente
 *   4. Si hay N sucursales → muestra un selector visual
 *   5. Al elegir espacio → navega al flujo de reserva estándar
 *      (requiere login; si no hay sesión redirige con returnUrl)
 */

const BookingLandingPage = () => {
  const { companyId, branchId: branchIdParam } = useParams();
  const navigate  = useNavigate();
  const location  = useLocation();
  const { isAuthenticated, isClient } = useAuth();

  const [company,         setCompany]         = useState(null);
  const [loading,         setLoading]         = useState(true);
  const [error,           setError]           = useState(null);
  const [selectedBranch,  setSelectedBranch]  = useState(null);
  // Social proof: bookings this week (keyed by branchId)
  const [socialProof,     setSocialProof]     = useState({});

  // FIX-HC-1 (2026-05-22): estado para abrir BranchBookingModal en flujo Laura.
  // R-46: estado separado del modal vs selectedBranch — selectedBranch puede haber sido
  // elegida (1 sola branch auto-select) pero el modal solo abre si manualConfirmFlow=true.
  const [bookingModalBranch, setBookingModalBranch] = useState(null);
  const isManualConfirmFlow = company?.manualConfirmationRequired === true;

  // Carga datos de la empresa
  useEffect(() => {
    const load = async () => {
      try {
        setLoading(true);
        const data = await publicCompaniesAPI.getById(companyId);
        setCompany(data);

        // Determinar sucursal inicial
        const activeBranches = (data.branches || []).filter(b => b.isActive !== false);
        if (branchIdParam) {
          const found = activeBranches.find(b => String(b.id) === String(branchIdParam));
          if (found) setSelectedBranch(found);
        } else if (activeBranches.length === 1) {
          setSelectedBranch(activeBranches[0]);
        }

        // Social proof: fire-and-forget for all active branches
        activeBranches.forEach(b => {
          fetch(`/api/public/social-proof/branch/${b.id}/bookings-this-week`)
            .then(r => r.ok ? r.json() : null)
            .then(d => {
              if (d && typeof d.bookingsThisWeek === 'number') {
                setSocialProof(prev => ({ ...prev, [b.id]: d.bookingsThisWeek }));
              }
            })
            .catch(() => {});
        });
      } catch {
        setError('No pudimos cargar la información de esta empresa.');
      } finally {
        setLoading(false);
      }
    };
    load();
  }, [companyId, branchIdParam]);

  // FIX-HC-1 (2026-05-22): handler para botón "Reservar" en flujo Laura.
  // En lugar de navegar a SelectAppointmentSlot (que ignora la bifurcación manual),
  // abrimos el BranchBookingModal directo sobre esta página. Modal arranca en step 0
  // (BOOKING_FORM en flujo Laura) y maneja toda la state machine internamente.
  // R-46: el modal NO requiere room (a diferencia del flujo legacy) — la sala se
  // resuelve en el backend al confirmar el slot. Esto es coherente con el flujo
  // Laura donde el ROOM es transparente (Laura tiene 1 sala virtual).
  const handleOpenManualBookingModal = useCallback((branch) => {
    if (!isAuthenticated) {
      const path = `/reservar/${companyId}${branch.id ? `/sucursal/${branch.id}` : ''}`;
      navigate(`/login?returnUrl=${encodeURIComponent(path)}`, {
        state: { company, branch, returnPath: path },
      });
      return;
    }
    setBookingModalBranch(branch);
  }, [companyId, company, isAuthenticated, navigate]);

  const handleSelectRoom = useCallback((branch, room) => {
    // FIX-HC-1: bifurcación V1.0 Laura — si flujo manual, abrir modal en lugar de navegar.
    // El modal toma el control completo del flujo (form filtro + welcome + service +
    // professional + availability + confirmation + success tentativa).
    if (isManualConfirmFlow) {
      handleOpenManualBookingModal(branch);
      return;
    }
    // Flujo legacy (backward compat absoluta — empresas sin flag manual mantienen UX).
    const path = `/client/companies/${companyId}/branches/${branch.id}/rooms/${room.id}/select-slot`;
    if (!isAuthenticated) {
      navigate(`/login?returnUrl=${encodeURIComponent(path)}`, {
        state: { company, branch, room, returnPath: path },
      });
      return;
    }
    navigate(path, { state: { company, branch, room } });
  }, [companyId, company, isAuthenticated, navigate, isManualConfirmFlow, handleOpenManualBookingModal]);

  // FIX-HC-1: handler de cierre del modal de booking manual. Si el cliente cerró
  // sin reservar, mantenemos la página en el estado actual (selectedBranch elegida).
  // Si reservó exitosamente, también cerramos — la pantalla TENTATIVA dentro del modal
  // ya mostró confirmación + speech + info de Andy.
  const handleCloseBookingModal = useCallback(() => {
    setBookingModalBranch(null);
  }, []);

  const handleBookingComplete = useCallback((appointment) => {
    // El BookingSuccessTentative ya muestra confirmación dentro del modal.
    // Acá solo mostramos un toast sutil — el cliente puede cerrar el modal cuando quiera.
    // R-46: NO navegamos automáticamente a /client/agenda — el cliente puede querer
    // ver el speech tentativo + info de contacto Andy primero. Decisión UX (MARKETING).
    if (appointment?.id) {
      showToast('Pedido enviado. Te contactamos a la brevedad.', 'success');
    }
  }, []);

  if (loading) {
    return (
      <div className="blp-skeleton-wrapper" aria-busy="true" aria-label="Cargando">
        {/* Logo + nombre */}
        <div className="blp-skeleton-header">
          <SkeletonAvatar size={56} />
          <div className="blp-skeleton-header-text">
            <Skeleton width="55%" height="1.25rem" style={{ marginBottom: '0.5rem' }} />
            <Skeleton width="35%" height="0.875rem" />
          </div>
        </div>
        {/* Sucursales / espacios */}
        <div className="blp-skeleton-list">
          {Array.from({ length: 3 }, (_, i) => (
            <SkeletonCard key={i} height="80px" />
          ))}
        </div>
      </div>
    );
  }

  if (error || !company) {
    return (
      <div className="blp-error">
        <div className="blp-error-icon"></div>
        <h2 className="blp-error-title">Empresa no encontrada</h2>
        <p className="blp-error-msg">{error || 'Este enlace de reserva ya no está disponible.'}</p>
        <button onClick={() => navigate('/companies')} className="blp-error-btn">
          Ver otras empresas
        </button>
      </div>
    );
  }

  const activeBranches = (company.branches || []).filter(b => b.isActive !== false);

  return (
    <div className="blp-root">

      {/* ── Header de empresa ─────────────────────────────────────────────── */}
      <div className="blp-company-header">
        {/* Portada */}
        {company.coverPictureUrl && (
          <div className="blp-cover" style={{ backgroundImage: `url(${company.coverPictureUrl})` }} />
        )}
        {!company.coverPictureUrl && (
          <div className="blp-cover--placeholder" />
        )}

        <div className="blp-company-info">
          {/* Avatar */}
          <div className={company.coverPictureUrl ? 'blp-avatar-wrapper--with-cover' : 'blp-avatar-wrapper--no-cover'}>
            <div
              className="blp-avatar"
              style={company.profilePictureUrl ? { backgroundImage: `url(${company.profilePictureUrl})` } : undefined}
            >
              {!company.profilePictureUrl && (company.name?.charAt(0) || '?')}
            </div>
          </div>

          <h1 className="blp-company-name">
            {company.name}
          </h1>
          {company.description && (
            <p className="blp-company-desc">
              {company.description}
            </p>
          )}

          {/* Empresa cerrada temporalmente */}
          {company.isTemporarilyClosed && (
            <div className="blp-closed-badge">
               {company.closureMessage || 'Empresa temporalmente cerrada'}
              {company.reopensAt && ` · Reabre el ${new Date(company.reopensAt).toLocaleDateString('es-AR')}`}
            </div>
          )}
        </div>
      </div>

      {/* ── Contenido principal ──────────────────────────────────────────── */}
      <div className="blp-content">
        {/* [UX-LOCK] Auth hint for unauthenticated users — shown to reduce surprise at login gate */}
        {!isAuthenticated && (
          <div className="blp-auth-hint">
            <span className="blp-auth-hint-icon"></span>
            <span>
              Necesitás una cuenta para reservar.{' '}
              <a href={`/register?returnUrl=${encodeURIComponent(location.pathname + location.search)}`}
                className="blp-auth-hint-link">
                Registrate gratis
              </a>
              {' '}o{' '}
              <a href={`/login?returnUrl=${encodeURIComponent(location.pathname + location.search)}`}
                className="blp-auth-hint-link">
                iniciá sesión
              </a>.
            </span>
          </div>
        )}
        {isClient && isAuthenticated && (
          <BlockedClientBanner companyId={companyId} companyName={company.name} />
        )}
        {company.isTemporarilyClosed ? (
          <div className="blp-closed-state">
            <div className="blp-closed-icon"></div>
            <p className="blp-closed-msg">
              {company.closureMessage || 'Las reservas no están disponibles en este momento.'}
            </p>
            {company.reopensAt && (
              <p className="blp-closed-reopen">
                Reabrimos el {new Date(company.reopensAt + 'T00:00:00').toLocaleDateString('es-AR', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' })}.
              </p>
            )}
            {isAuthenticated && company.defaultBranchId && company.chatEnabled !== false && (
              <button
                onClick={async () => {
                  try {
                    const room = await getOrCreateChatRoom(company.defaultBranchId);
                    navigate('/chat', { state: { openRoomId: room.id } });
                  } catch (err) {
                    const status = err?.response?.status ?? err?.status;
                    if (status === 400) {
                      showToast('El chat no está disponible en esta empresa.', 'error');
                    } else {
                      showToast('No se pudo abrir el chat.', 'error');
                    }
                  }
                }}
                className="blp-btn-chat"
              >
                 Contactar empresa
              </button>
            )}
          </div>
        ) : activeBranches.length === 0 ? (
          <div className="blp-empty-state">
            <p className="blp-empty-msg">Esta empresa no tiene sucursales disponibles por el momento.</p>
          </div>
        ) : !selectedBranch ? (
          // ── Selector de sucursal ────────────────────────────────────────
          <>
            <div className="blp-branch-section-header">
              <h2 className="blp-branch-section-title">
                ¿En qué sucursal querés reservar?
              </h2>
              <p className="blp-branch-section-sub">
                Elegí la ubicación más conveniente para vos.
              </p>
            </div>
            <div className="blp-branch-list">
              {activeBranches.map((branch) => (
                <button key={branch.id} onClick={() => setSelectedBranch(branch)}
                  className="blp-branch-btn"
                >
                  <div>
                    <div className="blp-branch-name">
                      {branch.name}
                    </div>
                    {branch.address && (
                      <div className="blp-branch-meta"> {branch.address}</div>
                    )}
                    {branch.isVirtual && (
                      <div className="blp-branch-meta"> Atención Virtual</div>
                    )}
                    {branch.phone && (
                      <div className="blp-branch-meta"> {branch.phone}</div>
                    )}
                    {(branch.rooms?.length > 0) && (
                      <div className="blp-branch-count">
                        {branch.rooms.length} espacio{branch.rooms.length > 1 ? 's' : ''} disponible{branch.rooms.length > 1 ? 's' : ''}
                      </div>
                    )}
                  </div>
                  <span className="blp-branch-arrow">›</span>
                </button>
              ))}
            </div>
          </>
        ) : (
          // ── Espacios de la sucursal seleccionada ────────────────────────
          <>
            {/* Breadcrumb de vuelta */}
            {activeBranches.length > 1 && (
              <button onClick={() => setSelectedBranch(null)} className="blp-back-btn">
                ← Cambiar sucursal
              </button>
            )}

            <div className="blp-room-section-header">
              <h2 className="blp-room-section-title">
                {selectedBranch.name}
              </h2>
              {selectedBranch.address && (
                <p className="blp-room-section-addr">
                   {selectedBranch.address}
                </p>
              )}
            </div>

            {/* Social proof badge for selected branch */}
            {(() => {
              const wc = socialProof[selectedBranch.id];
              if (typeof wc === 'number' && wc >= 3) {
                return (
                  <div className="blp-social-proof">
                     {wc} {wc === 1 ? 'persona reservó' : 'personas reservaron'} esta semana
                  </div>
                );
              }
              return null;
            })()}

            {/* FIX-HC-1 (2026-05-22): bifurcación V1.0 Laura.
                En flujo manual confirm, el ROOM es transparente para el cliente (Laura tiene
                1 sala virtual configurada por backend, no requiere elección). Mostramos UN
                solo botón "Sacar turno" que abre el BranchBookingModal directamente. El modal
                arranca por el form filtro (BOOKING_FORM step 0) y maneja toda la state machine.

                En flujo legacy (backward compat absoluta), mantenemos el selector de rooms
                tradicional. NO modificar el branch legacy — empresas existentes dependen de él. */}
            {isManualConfirmFlow ? (
              <div className="blp-manual-cta">
                <button
                  onClick={() => handleOpenManualBookingModal(selectedBranch)}
                  className="blp-room-cta blp-manual-cta-btn"
                >
                  Sacar turno
                </button>
                <p className="blp-manual-cta-hint">
                  Te vamos a hacer unas preguntas cortas para asignarte el turno ideal.
                </p>
              </div>
            ) : (!selectedBranch.rooms || selectedBranch.rooms.length === 0) ? (
              <div className="blp-empty-state">
                <p className="blp-empty-msg">Esta sucursal no tiene espacios disponibles en este momento.</p>
              </div>
            ) : (
              <div className="blp-room-list">
                <p className="blp-room-sub">
                  Elegí el espacio para ver los horarios disponibles.
                </p>
                {selectedBranch.rooms.map((room) => (
                  <div key={room.id} className="blp-room-card">
                    <div className="blp-room-info">
                      <div className="blp-room-name">{room.name}</div>
                      {room.description && (
                        <div className="blp-room-desc">
                          {room.description}
                        </div>
                      )}
                      {room.capacity && (
                        <div className="blp-room-capacity">
                          Capacidad: {room.capacity} persona{room.capacity > 1 ? 's' : ''}
                        </div>
                      )}
                    </div>
                    <button
                      onClick={() => handleSelectRoom(selectedBranch, room)}
                      className="blp-room-cta"
                    >
                      Ver horarios →
                    </button>
                  </div>
                ))}
              </div>
            )}
          </>
        )}

        {/* Footer con link al perfil completo */}
        <div className="blp-footer">
          <button
            onClick={() => navigate(`/companies/${companyId}`)}
            className="blp-footer-btn"
          >
            Ver perfil completo de {company.name}
          </button>
        </div>
      </div>

      {/* FIX-HC-1 (2026-05-22 Agent C4a): BranchBookingModal en flujo V1.0 Laura.
          R-46: pasamos `company` completo (no solo CompanyBasicInfo) — el modal necesita
          .username + .manualConfirmationRequired + .bookingWelcomeMessage + .services +
          .minProfessionalsRequired + emergencyConfig que vienen del CompanyPublicDTO completo
          fetched arriba. La branch que pasamos es la activa (selectedBranch). */}
      {bookingModalBranch && (
        <BranchBookingModal
          isOpen={!!bookingModalBranch}
          onClose={handleCloseBookingModal}
          branch={bookingModalBranch}
          company={company}
          onBookingComplete={handleBookingComplete}
        />
      )}
    </div>
  );
};

export default BookingLandingPage;
