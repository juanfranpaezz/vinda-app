import React, { useState, useEffect, useMemo } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { Building2, MapPin, UserCircle, Calendar, MapPinned, GraduationCap, Star, X, Filter } from 'lucide-react';
import { unifiedSearchAPI } from '../services/api/unifiedSearchAPI';
import { branchAPI } from '../services/api/branchAPI';
import { publicAvailabilityAPI } from '../services/api/publicAvailabilityAPI';
import { SkeletonCard } from '../components/ui/Skeleton';
import BranchSelectorModal from '../components/search/BranchSelectorModal';
import BranchBookingModal from '../components/booking/BranchBookingModal';
import ProfessionalBookingModal from '../components/booking/ProfessionalBookingModal';
import FavoriteStar from '../components/ui/FavoriteStar';
import useFavorites from '../hooks/useFavorites';
import { useAuth } from '../state/AuthContext';
import { showToast } from '../utils/showToast';
import logger from '../utils/logger';
import { useAIScreenContext } from '../hooks/useAIScreenContext';
import './UnifiedSearchPage.css';

// PV-08: Category filter chips (matches backend Company.category values)
const CATEGORY_CHIPS = [
  { value: 'FITNESS',        label: 'Fitness',            icon: '' },
  { value: 'BELLEZA',        label: 'Belleza',            icon: '' },
  { value: 'PELUQUERIA',     label: 'Peluquería',         icon: '' },
  { value: 'SALUD_GENERAL',  label: 'Medicina',           icon: '' },
  { value: 'PSICOLOGIA',     label: 'Psicología',         icon: '' },
  { value: 'NUTRICION',      label: 'Nutrición',          icon: '' },
  { value: 'KINESIOLOGIA',   label: 'Kinesiología',       icon: '' },
  { value: 'ODONTOLOGIA',    label: 'Odontología',        icon: '' },
  { value: 'VETERINARIA',    label: 'Veterinaria',        icon: '' },
  { value: 'EDUCACION',      label: 'Educación',          icon: '' },
];

/**
 * Página de búsqueda unificada.
 * Busca simultáneamente en sucursales, profesionales y empresas.
 * Muestra tarjetas iniciales cuando no hay búsqueda activa.
 */
const UnifiedSearchPage = () => {
  const navigate = useNavigate();
  const [searchParams, setSearchParams] = useSearchParams();
  const { isAuthenticated } = useAuth();
  const { favorites, isFavorite, toggleFavorite } = useFavorites();
  const [showOnlyFavorites, setShowOnlyFavorites] = useState(false);

  const [query, setQuery] = useState(searchParams.get('q') || '');
  useAIScreenContext({ screen: 'search', query });
  const [selectedCategory, setSelectedCategory] = useState(null); // PV-08
  const [results, setResults] = useState([]);
  const [initialCards, setInitialCards] = useState([]); // Tarjetas iniciales
  const [facets, setFacets] = useState(null);
  const [loading, setLoading] = useState(false);
  const [activeTab, setActiveTab] = useState(searchParams.get('type') || 'ALL');
  const [totalResults, setTotalResults] = useState(0);
  const [executionTime, setExecutionTime] = useState(null);
  
  // Modales
  const [branchBookingModalOpen, setBranchBookingModalOpen] = useState(false);
  const [professionalBookingModalOpen, setProfessionalBookingModalOpen] = useState(false);
  const [selectedBranch, setSelectedBranch] = useState(null);
  const [selectedProfessional, setSelectedProfessional] = useState(null);
  const [selectedCompany, setSelectedCompany] = useState(null);
  const [branchSelectorOpen, setBranchSelectorOpen] = useState(false);
  const [companyForBranchSelector, setCompanyForBranchSelector] = useState(null);

  // Cargar tarjetas iniciales al montar el componente
  useEffect(() => {
    loadInitialCards();
  }, []);

  // Buscar al cargar la página si hay query
  useEffect(() => {
    const initialQuery = searchParams.get('q');
    if (initialQuery) {
      performSearch(initialQuery, activeTab);
    }
  }, []);

  const loadInitialCards = async () => {
    try {
      const cards = await publicAvailabilityAPI.getInitialSearchCards(20);
      setInitialCards(cards);
    } catch (error) {
      logger.error('Error loading initial cards', error);
    }
  };

  const performSearch = async (searchQuery, type = 'ALL') => {
    if (!searchQuery || searchQuery.trim().length === 0) {
      setResults([]);
      setFacets(null);
      return;
    }

    try {
      setLoading(true);
      // Siempre enviamos type=ALL al backend para recibir todos los tipos y
      // filtrar client-side. Esto permite que los INDEPENDENT aparezcan en los
      // 3 tabs (Empresas / Sucursales / Profesionales) sin duplicados.
      const response = await unifiedSearchAPI.search({
        q: searchQuery,
        type: 'ALL',
        pageSize: 50,
      });

      setResults(response.results || []);
      setFacets(response.facets || null);
      setTotalResults(response.totalResults || 0);
      setExecutionTime(response.executionTimeMs);

      // Actualizar URL
      setSearchParams({ q: searchQuery, type: type });
    } catch (error) {
      logger.error('Error en búsqueda', error);
      if (error.message && error.message.includes('Failed to fetch')) {
        showToast('Backend no disponible. Verifica que el servidor esté corriendo en puerto 8080.', 'error');
      } else {
        showToast(`Error al realizar la búsqueda: ${error.message || 'Desconocido'}`, 'error');
      }
      setResults([]);
    } finally {
      setLoading(false);
    }
  };

  const handleSearch = (e) => {
    e.preventDefault();
    performSearch(query, activeTab);
  };

  //  NUEVA: Búsqueda automática al escribir (con debounce)
  useEffect(() => {
    const debounceTimer = setTimeout(() => {
      if (query.trim().length > 0) {
        performSearch(query, activeTab);
      } else {
        setResults([]);
        setFacets(null);
      }
    }, 300); // 300ms de delay para evitar llamadas excesivas

    return () => clearTimeout(debounceTimer);
  }, [query, activeTab]);

  const handleTabChange = (newTab) => {
    setActiveTab(newTab);
    if (query) {
      performSearch(query, newTab);
    }
  };

  /**
   * Genera un hash simple de la query actual para el payload de click tracking.
   * No es criptográfico — sólo sirve para agrupar clicks por sesión de búsqueda
   * sin capturar PII. El backend no valida el formato; sólo requiere @NotBlank.
   * Usamos djb2 en base36 — liviano, sin import extra, suficiente para deduplicar.
   */
  const hashQuery = (q) => {
    if (!q) return 'empty';
    let h = 5381;
    for (let i = 0; i < q.length; i++) {
      h = ((h << 5) + h) ^ q.charCodeAt(i);
      h = h >>> 0; // Mantener en rango uint32
    }
    return h.toString(36);
  };

  /**
   * Reporta un click al endpoint POST /api/search/click para métricas.
   * Vector-DB analysis 2026-04-25 Rec 2: alimenta vinda.search.clicks.total.
   * Fire-and-forget: nunca bloquea ni propaga errores al usuario.
   *
   * @param {Object} result - Tarjeta clickeada (debe tener .type e .id)
   * @param {number} position - Índice 1-based dentro del array de resultados mostrados
   */
  const trackSearchClick = (result, position) => {
    // Guard: position debe cumplir @Min(1) del backend
    const safePosition = Math.max(1, position);
    unifiedSearchAPI.reportClick({
      queryHash: hashQuery(query),
      position: safePosition,
      resultType: result.type ?? 'UNKNOWN',
      resultId: result.id ?? null,
    }).catch(() => {
      // Silencioso: métricas nunca deben interrumpir el flujo principal
    });
  };

  const handleBookingClick = async (result) => {
    // COMPANY: no navegar; la tarjeta tiene dos botones (Ver empresa / Sacar turno).
    if (result.type === 'COMPANY') return;

    // INDEPENDENT y CLINIC_PROFESSIONAL van al modal de profesional con branch pre-seleccionada.
    if (result.presentationMode === 'INDEPENDENT' || result.type === 'PROFESSIONAL') {
      const branchId = result.typeSpecificData?.branchId ?? result.branchId ?? null;
      setSelectedProfessional({
        id: result.id,
        fullName: result.name,
        name: result.name,
        initialBranchId: branchId,
        companyId: result.companyId ?? null,
      });
      setProfessionalBookingModalOpen(true);
      return;
    }

    if (result.type === 'BRANCH') {
      try {
        const branchData = await branchAPI.getById(result.id);
        setSelectedBranch(branchData);
        setSelectedCompany(branchData.company || { id: result.companyId, name: result.subtitle });
        setBranchBookingModalOpen(true);
      } catch (error) {
        logger.error('Error loading branch data', error);
        showToast('Error al cargar información de la sucursal', 'error');
      }
    }
  };

  const handleCompanyVerEmpresa = (companyId) => {
    navigate(`/company/${companyId}`);
  };

  const handleCompanySacarTurno = (result) => {
    setCompanyForBranchSelector({ id: result.id, name: result.name });
    setBranchSelectorOpen(true);
  };

  const handleBranchSelected = (branchData) => {
    setSelectedBranch(branchData);
    setSelectedCompany(branchData.company || { id: branchData.company?.id, name: branchData.company?.name });
    setBranchSelectorOpen(false);
    setCompanyForBranchSelector(null);
    setBranchBookingModalOpen(true);
  };

  const handleBookingComplete = (appointment) => {
    logger.debug('Booking completed', { id: appointment?.id });
    showToast('Turno reservado exitosamente', 'success');
    // Opcional: Redirigir a mis turnos
    // navigate('/client/appointments');
  };

  /**
   * Deduplica tarjetas en el tab ALL según el modo de presentación:
   *
   * INDEPENDENT: elimina COMPANY + BRANCH de esa empresa (el profesional los reemplaza).
   * CLINIC:      elimina solo la COMPANY de esa empresa (el BRANCH queda como tarjeta canónica).
   */
  const deduplicateResults = (cards) => {
    const independentCompanyIds = new Set(
      cards.filter(c => c.presentationMode === 'INDEPENDENT').map(c => c.companyId).filter(Boolean)
    );
    const clinicCompanyIds = new Set(
      cards.filter(c => c.presentationMode === 'CLINIC').map(c => c.companyId).filter(Boolean)
    );

    const suppressCompany = new Set([...independentCompanyIds, ...clinicCompanyIds]);
    if (suppressCompany.size === 0) return cards;

    return cards.filter(card => {
      if (card.type === 'COMPANY' && suppressCompany.has(card.id)) return false;
      // Solo INDEPENDENT elimina la BRANCH; CLINIC la conserva como tarjeta canónica
      if (card.type === 'BRANCH' && independentCompanyIds.has(card.companyId)) return false;
      return true;
    });
  };

  /**
   * Determina si una tarjeta debe mostrarse en el tab activo.
   *
   * INDEPENDENT   → aparece en los 3 tabs (Empresas, Sucursales, Profesionales)
   * CLINIC        → aparece en BRANCH tab (natural) Y en COMPANY tab
   * CLINIC_PROFESSIONAL → solo en PROFESSIONAL tab (no cross-tab)
   * DEFAULT       → solo en su propio tab
   */
  const matchesTab = (card, tab) => {
    if (tab === 'ALL') return true;
    if (card.type === tab) return true;
    if (card.presentationMode === 'INDEPENDENT' && (tab === 'COMPANY' || tab === 'BRANCH')) return true;
    if (card.presentationMode === 'CLINIC' && card.type === 'BRANCH' && tab === 'COMPANY') return true;
    return false;
  };

  // Filtrar tarjetas iniciales según el tab activo + favoritos + categoría + deduplicación
  const filteredInitialCards = useMemo(() => {
    let cards = initialCards.filter(card => matchesTab(card, activeTab));
    if (activeTab === 'ALL') cards = deduplicateResults(cards);

    // PV-08: Filter by selected category
    if (selectedCategory) {
      cards = cards.filter(c => c.category === selectedCategory);
    }

    const withFav = cards.map(c => ({ ...c, _isFavorite: isFavorite(c.type, c.id) }));
    const filtered = showOnlyFavorites ? withFav.filter(c => c._isFavorite) : withFav;

    return [...filtered].sort((a, b) => {
      if (a._isFavorite && !b._isFavorite) return -1;
      if (!a._isFavorite && b._isFavorite) return 1;
      return 0;
    });
  }, [initialCards, activeTab, favorites, showOnlyFavorites, isFavorite, selectedCategory]);

  // Para resultados de búsqueda: enriquecer con _isFavorite + aplicar tab + categoría + deduplicar
  const enrichedResults = useMemo(() => {
    let filtered = results.filter(r => matchesTab(r, activeTab));
    if (activeTab === 'ALL') filtered = deduplicateResults(filtered);
    // PV-08: Filter by selected category
    if (selectedCategory) {
      filtered = filtered.filter(r => r.category === selectedCategory);
    }
    return filtered.map(r => ({ ...r, _isFavorite: isFavorite(r.type, r.id) }));
  }, [results, activeTab, favorites, isFavorite, selectedCategory]);

  const favoritesCount = useMemo(
    () => initialCards.filter(c => isFavorite(c.type, c.id)).length,
    [initialCards, favorites, isFavorite]
  );

  const getCardTypeConfig = (item) => {
    if (item.type === 'COMPANY')
      return { label: 'Empresa', borderColor: 'var(--color-brand)', bgBadge: 'var(--color-blue-50)', colorBadge: 'var(--color-blue-900)', icon: <Building2 className="vinda-icon" size={22} /> };
    if (item.type === 'BRANCH')
      return { label: 'Sucursal', borderColor: 'var(--color-gray-500)', bgBadge: 'var(--color-gray-100)', colorBadge: 'var(--color-black)', icon: <MapPin className="vinda-icon" size={22} /> };
    return { label: 'Profesional', borderColor: 'var(--color-black)', bgBadge: 'var(--color-gray-50)', colorBadge: 'var(--color-black)', icon: <UserCircle className="vinda-icon" size={22} /> };
  };

  return (
    <div className="usp-container">
      {/* Search Bar */}
      <div className="usp-search-bar">
        <form onSubmit={handleSearch}>
          <div className="usp-input-wrapper">
            <input
              type="text"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Buscar por profesional, especialidad, empresa o ubicación..."
              className="usp-input"
              autoFocus
            />
            <button
              type="submit"
              className="usp-search-btn"
              disabled={loading}
            >
              {loading ? 'Buscando...' : 'Buscar'}
            </button>
          </div>
        </form>
      </div>

      {/* Tabs - Visible siempre, no solo cuando hay resultados */}
      <div className="usp-tabs">
        <button
          className={`usp-tab${activeTab === 'ALL' ? ' usp-tab--active' : ''}`}
          onClick={() => handleTabChange('ALL')}
        >
          Todos {facets?.total ? `(${facets.total})` : ''}
        </button>
        <button
          className={`usp-tab${activeTab === 'COMPANY' ? ' usp-tab--active' : ''}`}
          onClick={() => handleTabChange('COMPANY')}
        >
          Empresas {facets?.companies ? `(${facets.companies})` : ''}
        </button>
        <button
          className={`usp-tab${activeTab === 'BRANCH' ? ' usp-tab--active' : ''}`}
          onClick={() => handleTabChange('BRANCH')}
        >
          Sucursales {facets?.branches ? `(${facets.branches})` : ''}
        </button>
        <button
          className={`usp-tab${activeTab === 'PROFESSIONAL' ? ' usp-tab--active' : ''}`}
          onClick={() => handleTabChange('PROFESSIONAL')}
        >
          Profesionales {facets?.professionals ? `(${facets.professionals})` : ''}
        </button>
      </div>

      {/* PV-08: Category filter chips */}
      <div className="usp-category-chips">
        {CATEGORY_CHIPS.map((cat) => (
          <button
            key={cat.value}
            type="button"
            className={`usp-category-chip${selectedCategory === cat.value ? ' usp-category-chip--active' : ''}`}
            onClick={() => setSelectedCategory(selectedCategory === cat.value ? null : cat.value)}
          >
            <span>{cat.icon}</span> {cat.label}
          </button>
        ))}
        {selectedCategory && (
          <button
            type="button"
            className="usp-category-chip usp-category-chip--clear"
            onClick={() => setSelectedCategory(null)}
          >
            <X size={14} /> Limpiar
          </button>
        )}
      </div>

      {/* Stats */}
      {!loading && results.length > 0 && (
        <div className="usp-stats">
          {totalResults} resultado{totalResults !== 1 ? 's' : ''} encontrado{totalResults !== 1 ? 's' : ''}
          {executionTime && ` en ${executionTime}ms`}
        </div>
      )}

      {/* Loading — skeleton cards en lugar de spinner */}
      {loading && (
        <div className="usp-grid" aria-busy="true" aria-label="Cargando resultados">
          {Array.from({ length: 6 }, (_, i) => (
            <SkeletonCard key={i} height="140px" />
          ))}
        </div>
      )}

      {/* Results Grid - Búsqueda activa (5A: tarjetas diferenciadas; 5B: empresa con dos botones) */}
      {!loading && query && results.length > 0 && (
        <div className="usp-grid">
          {enrichedResults.map((result, idx) => {
            const config = getCardTypeConfig(result);
            const isCompany = result.type === 'COMPANY';
            const address = ['INDEPENDENT', 'CLINIC_PROFESSIONAL'].includes(result.presentationMode)
              ? result.typeSpecificData?.branchAddress
              : result.address;
            return (
              <div
                key={`${result.type}-${result.id}`}
                onClick={isCompany ? undefined : () => {
                  // Vector-DB 2026-04-25 Rec 2: track click antes de abrir el modal
                  trackSearchClick(result, idx + 1);
                  handleBookingClick(result);
                }}
                className={`usp-card${isCompany ? ' usp-card--company' : ' usp-card--clickable'}`}
                style={{
                  borderColor: result._isFavorite ? 'var(--color-blue-400)' : config.borderColor,
                  boxShadow: result._isFavorite ? '0 4px 16px rgba(15,58,90,0.12)' : undefined,
                }}
              >
                {isAuthenticated && (
                  <FavoriteStar
                    isFavorite={result._isFavorite}
                    onToggle={() => toggleFavorite(result.type, result.id)}
                  />
                )}
                <div className="usp-card-badge-row">
                  <span>{config.icon}</span>
                  <span
                    className="usp-card-type-badge"
                    style={{ backgroundColor: config.bgBadge, color: config.colorBadge }}
                  >
                    {config.label}
                  </span>
                </div>
                <h4 className="usp-card-name">{result.name}</h4>
                {result.subtitle && (
                  <p className="usp-card-subtitle">{result.subtitle}</p>
                )}
                {result.presentationMode === 'CLINIC_PROFESSIONAL' && result.typeSpecificData?.clinicName && (
                  <div className="usp-card-clinic">
                    <MapPinned className="vinda-icon" size={12} /> {result.typeSpecificData.clinicName}
                  </div>
                )}
                {address && (
                  <div className="usp-card-address">
                    <MapPin className="vinda-icon" size={12} /> {address}
                  </div>
                )}
                {result.tags && result.tags.length > 0 && (
                  <div className="usp-card-tags">
                    {result.tags.slice(0, 3).map((tag, idx) => (
                      <span key={idx} className="usp-card-tag">{tag}</span>
                    ))}
                  </div>
                )}
                {isCompany ? (
                  <div className="usp-card-actions">
                    <button
                      type="button"
                      className="usp-card-btn usp-card-btn--outline"
                      onClick={(e) => { e.stopPropagation(); trackSearchClick(result, idx + 1); handleCompanyVerEmpresa(result.id); }}
                    >
                      Ver empresa
                    </button>
                    <button
                      type="button"
                      className="usp-card-btn usp-card-btn--primary"
                      onClick={(e) => { e.stopPropagation(); trackSearchClick(result, idx + 1); handleCompanySacarTurno(result); }}
                    >
                      Sacar turno
                    </button>
                  </div>
                ) : (
                  <button
                    type="button"
                    className="usp-card-btn usp-card-btn--block"
                    style={{ backgroundColor: config.borderColor, color: '#fff', marginTop: '0.75rem' }}
                  >
                    {config.label === 'Profesional' ? 'Ver turnos' : 'Sacar turno'}
                  </button>
                )}
              </div>
            );
          })}
        </div>
      )}

      {/* Empty State - Solo cuando hay búsqueda activa sin resultados */}
      {!loading && query && enrichedResults.length === 0 && (
        <div className="usp-empty">
          <p className="usp-empty-emoji"></p>
          <h3 className="usp-no-results-title">
            No se encontraron resultados
          </h3>
          <p>
            {selectedCategory
              ? `No hay resultados en la categoría seleccionada. Probá limpiando el filtro o buscando con otros términos.`
              : 'Intentá con otros términos de búsqueda'}
          </p>
          {selectedCategory && (
            <button
              type="button"
              className="usp-category-chip usp-category-chip--clear usp-chip-clear-mt"
              onClick={() => setSelectedCategory(null)}
            >
              <X size={14} /> Limpiar filtro de categoría
            </button>
          )}
        </div>
      )}

      {/* Initial State - Mostrar tarjetas iniciales cuando NO hay búsqueda */}
      {!loading && !query && (
        <>
          <div className="usp-initial-header">
            <h3 className="usp-initial-header__title">
              <Calendar className="vinda-icon" size={22} /> Solicitar Turno
            </h3>
            <p className="usp-initial-header__subtitle">
              Seleccioná una empresa, profesional o sucursal
            </p>
          </div>

          {/* Filtro de favoritos */}
          {isAuthenticated && (
            <div className="usp-filters-bar">
              <label className="usp-favorites-toggle">
                <input
                  type="checkbox"
                  checked={showOnlyFavorites}
                  onChange={(e) => setShowOnlyFavorites(e.target.checked)}
                />
                <Star className="vinda-icon" size={16} fill={showOnlyFavorites ? 'currentColor' : 'none'} />
                {showOnlyFavorites
                  ? `Favoritos (${favoritesCount})`
                  : `Solo favoritos${favoritesCount > 0 ? ` (${favoritesCount})` : ''}`}
              </label>
            </div>
          )}

          {filteredInitialCards.length > 0 ? (
            <div className="usp-grid">
              {filteredInitialCards.map((card, cardIdx) => {
                const config = getCardTypeConfig(card);
                const isCompany = card.type === 'COMPANY';
                const cardAddress = ['INDEPENDENT', 'CLINIC_PROFESSIONAL'].includes(card.presentationMode)
                  ? card.branchAddress
                  : card.address;
                const payload = {
                  type: card.type,
                  id: card.id,
                  name: card.name,
                  companyId: card.companyId,
                  presentationMode: card.presentationMode,
                  branchId: card.branchId,
                  typeSpecificData: card.branchId ? { branchId: card.branchId, roomId: card.roomId, branchAddress: card.branchAddress } : undefined,
                };
                return (
                  <div
                    key={`${card.type}-${card.id}`}
                    data-testid={card.id != null ? `card-${(card.type || 'item').toLowerCase()}-${card.id}` : undefined}
                    onClick={isCompany ? undefined : () => {
                      // Vector-DB 2026-04-25 Rec 2: track click en tarjetas iniciales
                      trackSearchClick(card, cardIdx + 1);
                      handleBookingClick(payload);
                    }}
                    className={`usp-card${isCompany ? ' usp-card--company' : ' usp-card--clickable'}`}
                    style={{
                      borderColor: card._isFavorite ? 'var(--color-blue-400)' : config.borderColor,
                      boxShadow: card._isFavorite ? '0 4px 16px rgba(15,58,90,0.12)' : undefined,
                    }}
                  >
                    {isAuthenticated && (
                      <FavoriteStar isFavorite={card._isFavorite} onToggle={() => toggleFavorite(card.type, card.id)} />
                    )}
                    <div className="usp-card-badge-row">
                      <span>{config.icon}</span>
                      <span
                        className="usp-card-type-badge"
                        style={{ backgroundColor: config.bgBadge, color: config.colorBadge }}
                      >
                        {config.label}
                      </span>
                    </div>
                    <h4 className="usp-card-name">{card.name}</h4>
                    {(card.description || card.subtitle) && (
                      <p className="usp-card-subtitle">{card.description || card.subtitle}</p>
                    )}
                    {card.specialty && (
                      <div className="usp-card-address">
                        <GraduationCap className="vinda-icon" size={12} /> {card.specialty}
                      </div>
                    )}
                    {cardAddress && (
                      <div className="usp-card-address">
                        <MapPin className="vinda-icon" size={12} /> {cardAddress}
                      </div>
                    )}
                    {card.companyName && !['INDEPENDENT', 'CLINIC_PROFESSIONAL'].includes(card.presentationMode) && (
                      <div className="usp-card-address">
                        <Building2 className="vinda-icon" size={12} /> {card.companyName}
                      </div>
                    )}
                    {isCompany ? (
                      <div className="usp-card-actions">
                        {/* Vector-DB 2026-04-25 Rec 2: track click en botones empresa tarjetas iniciales */}
                        <button type="button" className="usp-card-btn usp-card-btn--outline" onClick={(e) => { e.stopPropagation(); trackSearchClick(card, cardIdx + 1); handleCompanyVerEmpresa(card.id); }}>Ver empresa</button>
                        <button type="button" className="usp-card-btn usp-card-btn--primary" onClick={(e) => { e.stopPropagation(); trackSearchClick(card, cardIdx + 1); handleCompanySacarTurno(payload); }}>Sacar turno</button>
                      </div>
                    ) : (
                      <button
                        type="button"
                        className="usp-card-btn usp-card-btn--block usp-chip-clear-mt"
                        style={{ backgroundColor: config.borderColor, color: '#fff' }}
                      >
                        {config.label === 'Profesional' ? 'Ver turnos' : 'Sacar turno'}
                      </button>
                    )}
                  </div>
                );
              })}
            </div>
          ) : (
            <div className="usp-empty">
              {showOnlyFavorites ? (
                <>
                  <p className="usp-empty-emoji"></p>
                  <p>Aún no tenés favoritos. Marcá con estrella las tarjetas que más usás.</p>
                </>
              ) : selectedCategory ? (
                <>
                  <p className="usp-empty-emoji"></p>
                  <p>No hay resultados en esta categoría.</p>
                  <button
                    type="button"
                    className="usp-category-chip usp-category-chip--clear usp-chip-clear-mt"
                    onClick={() => setSelectedCategory(null)}
                  >
                    <X size={14} /> Limpiar filtro
                  </button>
                </>
              ) : (
                <>
                  <p className="usp-empty-emoji"></p>
                  <p>No hay {
                    activeTab === 'COMPANY' ? 'empresas' :
                    activeTab === 'BRANCH' ? 'sucursales' :
                    activeTab === 'PROFESSIONAL' ? 'profesionales' :
                    'resultados'
                  } disponibles todavía.</p>
                </>
              )}
            </div>
          )}
        </>
      )}

      {/* 5B: Selector de sucursal al elegir "Sacar turno" desde tarjeta de empresa */}
      <BranchSelectorModal
        isOpen={branchSelectorOpen}
        onClose={() => { setBranchSelectorOpen(false); setCompanyForBranchSelector(null); }}
        companyId={companyForBranchSelector?.id}
        companyName={companyForBranchSelector?.name}
        onSelectBranch={handleBranchSelected}
      />

      {/* Branch Booking Modal */}
      {branchBookingModalOpen && selectedBranch && selectedCompany && (
        <BranchBookingModal
          isOpen={branchBookingModalOpen}
          onClose={() => setBranchBookingModalOpen(false)}
          branch={selectedBranch}
          company={selectedCompany}
          onBookingComplete={handleBookingComplete}
        />
      )}

      {/* Professional Booking Modal (Nuevo) */}
      {professionalBookingModalOpen && selectedProfessional && (
        <ProfessionalBookingModal
          isOpen={professionalBookingModalOpen}
          onClose={() => setProfessionalBookingModalOpen(false)}
          professional={selectedProfessional}
          onBookingComplete={handleBookingComplete}
        />
      )}
    </div>
  );
};

export default UnifiedSearchPage;

