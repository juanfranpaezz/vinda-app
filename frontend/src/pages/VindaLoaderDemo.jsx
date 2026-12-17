import React, { useState, useEffect } from 'react';
import VindaOrbitLoaderV3 from '../components/VindaOrbitLoaderV3';
import { showToast } from '../utils/showToast';
import { showConfirm } from '../utils/showConfirm';
import { LoadingSpinnerBlock } from '../components/ui/LoadingSpinner';
import logger from '../utils/logger';
// NEW-03 W-B10b: privacy-mode crash protection
import { safeGetItem, safeSetItem } from '../utils/safeLocalStorage';
import './VindaLoaderDemo.css';

// URL base de la API
const API_BASE_URL = `${import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080/api'}/loader-presets`;

// Hardcoded seed presets — fallback when backend is unreachable.
// Must match LoaderPresetSeeder.java exactly.
const SEED_PRESETS = [
  {
    id: 'seed-logo',
    name: 'VINDA LOGO',
    config: {
      size: 80, speed: 2.4, strokeV: 36, strokeOrbit: 36, vAngle: 60,
      dotRadius: 33, dotVisible: false, orbitYOffset: -70, orbitScale: 0.96,
      easingMode: 'linear', easingIntensity: 100,
      outlineEnabled: true, outlineVWidth: 18, outlineOrbitWidth: 18,
      backgroundColor: 'transparent', color: '#0f3a5a',
      floatEnabled: false, floatIntensity: 'medium', floatSpeed: 'normal', floatPattern: 'smooth',
    },
  },
  {
    id: 'seed-definitivo',
    name: 'VINDA DEFINITIVO',
    config: {
      size: 140, speed: 2.5, strokeV: 56, strokeOrbit: 8, vAngle: 57,
      dotRadius: 12, dotVisible: true, orbitYOffset: 0, orbitScale: 1.0,
      easingMode: 'linear', easingIntensity: 100,
      outlineEnabled: true, outlineVWidth: 2, outlineOrbitWidth: 2,
      backgroundColor: '#ffffff', color: '#0f3a5a',
      floatEnabled: false, floatIntensity: 'medium', floatSpeed: 'normal', floatPattern: 'smooth',
    },
  },
];

// Valores preset (los valores exactos de la V3 actual)
const PRESET = {
  size: 140,
  speed: 2.5,
  strokeV: 56,
  strokeOrbit: 8,
  vAngle: 57,
  dotRadius: 12,
  orbitYOffset: 0,
  orbitScale: 1.0,
  easingMode: 'linear',
  easingIntensity: 100,
  outlineEnabled: true,
  outlineVWidth: 2,
  outlineOrbitWidth: 2,
  backgroundColor: '#ffffff',
  color: '#0f3a5a',
  dotVisible: true,
  // 🎈 Opciones de flotación
  floatEnabled: false,
  floatIntensity: 'medium',
  floatSpeed: 'normal',
  floatPattern: 'smooth',
};

// Configuración de rangos
const RANGES = {
  size: { min: 24, max: 420, step: 1 },
  speed: { min: 0.3, max: 12.0, step: 0.1 },
  strokeV: { min: 2, max: 90, step: 1 },
  strokeOrbit: { min: 1, max: 90, step: 1 },
  vAngle: { min: 35, max: 80, step: 1 },
  dotRadius: { min: 1, max: 60, step: 1 },
  orbitYOffset: { min: -220, max: 220, step: 1 },
  orbitScale: { min: 0.5, max: 1.6, step: 0.01 },
  easingIntensity: { min: 0, max: 100, step: 1 },
  outlineVWidth: { min: 0, max: 30, step: 1 },
  outlineOrbitWidth: { min: 0, max: 30, step: 1 },
};

const EASING_OPTIONS = [
  { value: 'linear', label: 'Linear (constante)' },
  { value: 'easeIn', label: 'EaseIn' },
  { value: 'easeOut', label: 'EaseOut' },
  { value: 'easeInOut', label: 'EaseInOut (suave)' },
  { value: 'easeInOutSine', label: 'EaseInOutSine' },
  { value: 'easeInOutCubic', label: 'EaseInOutCubic' },
  { value: 'easeInOutQuint', label: 'EaseInOutQuint' },
  { value: 'loaderClassic', label: 'LoaderClassic (marcado)' },
  { value: 'backInOut', label: 'BackInOut (elástico leve)' },
  { value: 'elasticSoft', label: 'ElasticSoft' },
  { value: 'stepPulse', label: 'StepPulse (pulsos)' },
];

const VindaLoaderDemo = () => {
  // Estado para el loader configurable
  const [config, setConfig] = useState({ ...PRESET });
  const [linkOutlines, setLinkOutlines] = useState(false);
  
  // Estado para invertir colores
  const [colorsInverted, setColorsInverted] = useState(false);
  const [originalColors, setOriginalColors] = useState({ 
    color: PRESET.color, 
    backgroundColor: PRESET.backgroundColor 
  });

  // Estado para presets guardados
  const [savedPresets, setSavedPresets] = useState([]);
  const [presetName, setPresetName] = useState('');
  const [selectedPreset, setSelectedPreset] = useState('');
  const [isLoadingPresets, setIsLoadingPresets] = useState(true);

  // Cargar presets del backend al montar el componente
  useEffect(() => {
    fetchPresets();
    // Intentar migrar datos de localStorage si existen
    migrateLocalStorageToBackend();
  }, []);

  // Función para obtener presets del backend
  const fetchPresets = async () => {
    try {
      setIsLoadingPresets(true);
      const response = await fetch(API_BASE_URL);
      if (response.ok) {
        const data = await response.json();
        // If the backend returned an empty array (seeder hasn't run yet),
        // merge with seed presets so the user always sees them.
        if (Array.isArray(data) && data.length > 0) {
          setSavedPresets(data);
        } else {
          logger.warn('Backend returned empty preset list — using seed fallback');
          setSavedPresets(SEED_PRESETS);
        }
      } else {
        logger.error('Error fetching presets', null, { status: response.status });
        setSavedPresets(SEED_PRESETS);
      }
    } catch (error) {
      logger.error('Error connecting to backend for presets', error);
      // Si falla, intentar cargar desde localStorage como fallback (privacy-safe via safeGetItem)
      const stored = safeGetItem('vindaLoaderPresets');
      if (stored) {
        try {
          const parsed = JSON.parse(stored);
          if (Array.isArray(parsed) && parsed.length > 0) {
            setSavedPresets(parsed);
            return;
          }
        } catch { /* ignore parse errors */ }
      }
      // Last resort: use hardcoded seed presets
      setSavedPresets(SEED_PRESETS);
    } finally {
      setIsLoadingPresets(false);
    }
  };

  // Migrar datos de localStorage al backend (solo una vez)
  const migrateLocalStorageToBackend = async () => {
    const stored = safeGetItem('vindaLoaderPresets');
    const migrated = safeGetItem('vindaLoaderPresetsMigrated');

    if (stored && !migrated) {
      try {
        const localPresets = JSON.parse(stored);
        
        if (localPresets.length > 0) {
          logger.debug('Migrando presets de localStorage al backend...');
          
          for (const preset of localPresets) {
            await fetch(API_BASE_URL, {
              method: 'POST',
              headers: {
                'Content-Type': 'application/json',
              },
              body: JSON.stringify({
                name: preset.name,
                config: preset.config
              })
            });
          }
          
          // Marcar como migrado
          safeSetItem('vindaLoaderPresetsMigrated', 'true');
          logger.debug('Migración completada exitosamente');
          
          // Recargar presets desde el backend
          await fetchPresets();
        }
      } catch (error) {
        logger.error('Error durante la migración', error);
      }
    }
  };

  const handleReset = () => {
    setConfig({ ...PRESET });
    setColorsInverted(false);
    setOriginalColors({ color: PRESET.color, backgroundColor: PRESET.backgroundColor });
  };

  // Guardar preset actual
  const savePreset = async () => {
    if (!presetName.trim()) {
      showToast('Por favor ingresa un nombre para el preset', 'warning');
      return;
    }
    
    const newPreset = {
      name: presetName.trim(),
      config: { ...config }
    };
    
    try {
      const response = await fetch(API_BASE_URL, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
        },
        body: JSON.stringify(newPreset)
      });
      
      if (response.ok) {
        const saved = await response.json();
        setSavedPresets(prev => [...prev, saved]);
        setPresetName('');
        showToast(`Preset "${saved.name}" guardado exitosamente`, 'success');
      } else {
        showToast('Error al guardar el preset', 'error');
      }
    } catch (error) {
      logger.error('Error saving preset', error);
      showToast('Error de conexión al guardar el preset', 'error');
    }
  };

  // Cargar preset guardado
  const loadPreset = (presetId) => {
    const preset = savedPresets.find(p => p.id === presetId);
    if (preset) {
      setConfig({ ...PRESET, ...preset.config, dotVisible: preset.config.dotVisible !== false });
      setSelectedPreset(presetId);
      // Resetear inversión de colores
      setColorsInverted(false);
      setOriginalColors({ 
        color: preset.config.color, 
        backgroundColor: preset.config.backgroundColor 
      });
    }
  };

  // Eliminar preset guardado
  const deletePreset = async (presetId) => {
    if (!await showConfirm('¿Estás seguro de eliminar este preset?', { title: 'Eliminar preset', confirmText: 'Eliminar', danger: true })) return;
    
    try {
      const response = await fetch(`${API_BASE_URL}/${presetId}`, {
        method: 'DELETE'
      });
      
      if (response.ok) {
        setSavedPresets(prev => prev.filter(p => p.id !== presetId));
        
        if (selectedPreset === presetId) {
          setSelectedPreset('');
        }
      } else {
        showToast('Error al eliminar el preset', 'error');
      }
    } catch (error) {
      logger.error('Error deleting preset', error);
      showToast('Error de conexión al eliminar el preset', 'error');
    }
  };

  
  const toggleColorInversion = () => {
    if (!colorsInverted) {
      // Guardar colores actuales y hacer swap
      setOriginalColors({ 
        color: config.color, 
        backgroundColor: config.backgroundColor 
      });
      setConfig(prev => ({
        ...prev,
        color: prev.backgroundColor,
        backgroundColor: prev.color
      }));
      setColorsInverted(true);
    } else {
      // Restaurar colores originales
      setConfig(prev => ({
        ...prev,
        color: originalColors.color,
        backgroundColor: originalColors.backgroundColor
      }));
      setColorsInverted(false);
    }
  };

  const updateConfig = (key, value) => {
    setConfig(prev => {
      const newConfig = { ...prev, [key]: value };
      
      // Si linkOutlines está activo y se cambió un outline, sincronizar
      if (linkOutlines && (key === 'outlineVWidth' || key === 'outlineOrbitWidth')) {
        newConfig.outlineVWidth = value;
        newConfig.outlineOrbitWidth = value;
      }
      
      return newConfig;
    });
  };

  // Clamp value to min/max
  const clampValue = (key, value) => {
    const { min, max} = RANGES[key];
    return Math.max(min, Math.min(max, value));
  };

  // Handle number input change
  const handleNumberInput = (key, rawValue) => {
    // Permitir vacío mientras escribe
    if (rawValue === '' || rawValue === '-') {
      setConfig(prev => ({ ...prev, [key]: rawValue }));
      return;
    }
    
    // Manejar coma decimal como punto
    const normalizedValue = typeof rawValue === 'string' ? rawValue.replace(',', '.') : rawValue;
    
    const numValue = parseFloat(normalizedValue);
    if (!isNaN(numValue)) {
      const clamped = clampValue(key, numValue);
      setConfig(prev => ({ ...prev, [key]: clamped }));
    }
  };

  // Handle blur (normalizar valor)
  const handleNumberBlur = (key) => {
    const currentValue = config[key];
    if (currentValue === '' || currentValue === '-' || isNaN(parseFloat(currentValue))) {
      // Restaurar preset value si está vacío
      setConfig(prev => ({ ...prev, [key]: PRESET[key] }));
    } else {
      // Asegurar que esté dentro de rango
      const clamped = clampValue(key, parseFloat(currentValue));
      setConfig(prev => ({ ...prev, [key]: clamped }));
    }
  };

  // Componente reutilizable para control con slider + input
  const NumberControl = ({ label, configKey, unit = '' }) => {
    const range = RANGES[configKey];
    const value = config[configKey];
    const displayValue = typeof value === 'number' ? value : '';
    
    return (
      <div className="control-group">
        <label>
          <span className="control-label">
            {label}: <strong>{typeof value === 'number' ? value.toFixed(range.step < 1 ? 2 : 0) : '—'}{unit}</strong>
          </span>
          <div className="control-inputs">
            <input
              type="range"
              min={range.min}
              max={range.max}
              step={range.step}
              value={typeof value === 'number' ? value : range.min}
              onChange={(e) => updateConfig(configKey, parseFloat(e.target.value))}
              className="control-slider"
            />
            <input
              type="number"
              min={range.min}
              max={range.max}
              step={range.step}
              value={displayValue}
              onChange={(e) => handleNumberInput(configKey, e.target.value)}
              onBlur={() => handleNumberBlur(configKey)}
              className="control-number-input"
            />
          </div>
        </label>
      </div>
    );
  };

  return (
    <div className="loader-demo-container">
      {/* Sección única: Configuración del Loader */}
      <div className="demo-section highlight-section">
        <h2>⚙️ VINDA Loader V3 - Configuración</h2>
        
        <div className="main-config-layout">
          {/* Controles */}
          <div className="controls-panel">
            <h3>Ajustes</h3>
            
            <div className="controls-scroll">
              <NumberControl label="Tamaño" configKey="size" unit="px" />
              <NumberControl label="Velocidad" configKey="speed" unit="s" />
              
              <div className="control-group">
                <label>
                  <span className="control-label">Dinámica Velocidad:</span>
                  <select
                    value={config.easingMode}
                    onChange={(e) => updateConfig('easingMode', e.target.value)}
                    className="control-select"
                  >
                    {EASING_OPTIONS.map(opt => (
                      <option key={opt.value} value={opt.value}>{opt.label}</option>
                    ))}
                  </select>
                </label>
              </div>
              
              <NumberControl label="Intensidad Dinámica" configKey="easingIntensity" unit="%" />
              
              <NumberControl label="Grosor V" configKey="strokeV" unit="px" />
              <NumberControl label="Grosor Órbita" configKey="strokeOrbit" unit="px" />
              <NumberControl label="Ángulo V" configKey="vAngle" unit="°" />
              <NumberControl label="Tamaño Dot" configKey="dotRadius" unit="px" />
              
              <div className="control-group">
                <label>
                  <span className="control-label">Dot Visible:</span>
                  <div className="control-toggle">
                    <input
                      type="checkbox"
                      checked={config.dotVisible}
                      onChange={(e) => updateConfig('dotVisible', e.target.checked)}
                      className="control-checkbox"
                    />
                    <span>{config.dotVisible ? 'ON' : 'OFF'}</span>
                  </div>
                </label>
              </div>

              <NumberControl label="Altura Órbita" configKey="orbitYOffset" unit="px" />
              <NumberControl label="Tamaño Órbita" configKey="orbitScale" unit="×" />
              
              <div className="control-group">
                <label>
                  <span className="control-label">Outline (Contorno):</span>
                  <div className="control-toggle">
                    <input
                      type="checkbox"
                      checked={config.outlineEnabled}
                      onChange={(e) => updateConfig('outlineEnabled', e.target.checked)}
                      className="control-checkbox"
                    />
                    <span>{config.outlineEnabled ? 'ON' : 'OFF'}</span>
                  </div>
                </label>
              </div>
              
              {config.outlineEnabled && (
                <>
                  <div className="control-group">
                    <label>
                      <span className="control-label">Link Outlines:</span>
                      <div className="control-toggle">
                        <input
                          type="checkbox"
                          checked={linkOutlines}
                          onChange={(e) => {
                            setLinkOutlines(e.target.checked);
                            if (e.target.checked) {
                              // Sincronizar al activar
                              const avgOutline = Math.round((config.outlineVWidth + config.outlineOrbitWidth) / 2);
                              setConfig(prev => ({
                                ...prev,
                                outlineVWidth: avgOutline,
                                outlineOrbitWidth: avgOutline
                              }));
                            }
                          }}
                          className="control-checkbox"
                        />
                        <span>{linkOutlines ? 'ON' : 'OFF'}</span>
                      </div>
                    </label>
                  </div>
                  
                  <NumberControl label="Outline V" configKey="outlineVWidth" unit="px" />
                  {!linkOutlines && (
                    <NumberControl label="Outline Órbita" configKey="outlineOrbitWidth" unit="px" />
                  )}
                </>
              )}

              {/* 🎈 Sección de Flotación */}
              <div className="control-divider"></div>
              <h4 style={{ marginTop: '1rem', marginBottom: '0.5rem', fontSize: '0.9rem', fontWeight: '600' }}>
                🎈 Flotación
              </h4>
              
              <div className="control-group">
                <label>
                  <span className="control-label">Activar Flotación:</span>
                  <div className="control-toggle">
                    <input
                      type="checkbox"
                      checked={config.floatEnabled}
                      onChange={(e) => updateConfig('floatEnabled', e.target.checked)}
                      className="control-checkbox"
                    />
                    <span>{config.floatEnabled ? 'ON' : 'OFF'}</span>
                  </div>
                </label>
              </div>
              
              {config.floatEnabled && (
                <>
                  <div className="control-group">
                    <label>
                      <span className="control-label">Intensidad:</span>
                      <select
                        value={config.floatIntensity}
                        onChange={(e) => updateConfig('floatIntensity', e.target.value)}
                        className="control-select"
                      >
                        <option value="subtle">Sutil</option>
                        <option value="medium">Medio</option>
                        <option value="strong">Fuerte</option>
                        <option value="extreme">Extremo</option>
                      </select>
                    </label>
                  </div>
                  
                  <div className="control-group">
                    <label>
                      <span className="control-label">Velocidad:</span>
                      <select
                        value={config.floatSpeed}
                        onChange={(e) => updateConfig('floatSpeed', e.target.value)}
                        className="control-select"
                      >
                        <option value="slow">Lento</option>
                        <option value="normal">Normal</option>
                        <option value="fast">Rápido</option>
                      </select>
                    </label>
                  </div>
                  
                  <div className="control-group">
                    <label>
                      <span className="control-label">Patrón:</span>
                      <select
                        value={config.floatPattern}
                        onChange={(e) => updateConfig('floatPattern', e.target.value)}
                        className="control-select"
                      >
                        <option value="smooth">Suave (Sinusoidal)</option>
                        <option value="bounce">Rebote (Gravedad)</option>
                        <option value="wave">Onda (Armónicos)</option>
                        <option value="pulse">Pulso (Expansivo)</option>
                      </select>
                    </label>
                  </div>
                </>
              )}

              <div className="control-divider"></div>

              <div className="control-group">
                <label>
                  <span className="control-label">Color Principal:</span>
                  <div className="color-control">
                    <input
                      type="color"
                      value={config.color}
                      onChange={(e) => {
                        updateConfig('color', e.target.value);
                        if (colorsInverted) setColorsInverted(false);
                      }}
                    />
                    <span className="color-hex">{config.color}</span>
                  </div>
                </label>
              </div>

              <div className="control-group">
                <label>
                  <span className="control-label">Color Fondo:</span>
                  <div className="color-control">
                    <input
                      type="color"
                      value={config.backgroundColor}
                      onChange={(e) => {
                        updateConfig('backgroundColor', e.target.value);
                        if (colorsInverted) setColorsInverted(false);
                      }}
                    />
                    <span className="color-hex">{config.backgroundColor}</span>
                  </div>
                </label>
              </div>

              <div className="control-group">
                <label>
                  <span className="control-label">Invertir Colores:</span>
                  <div className="control-toggle">
                    <input
                      type="checkbox"
                      checked={colorsInverted}
                      onChange={toggleColorInversion}
                      className="control-checkbox"
                    />
                    <span>{colorsInverted ? 'ON' : 'OFF'}</span>
                  </div>
                </label>
              </div>

              <button className="reset-button" onClick={handleReset}>
                🔄 Restaurar Preset
              </button>

              {/* Sección de Presets Guardados */}
              <div className="presets-section">
                <h4>💾 Presets Guardados</h4>
                
                <div className="save-preset-form">
                  <input
                    type="text"
                    placeholder="Nombre del preset..."
                    value={presetName}
                    onChange={(e) => setPresetName(e.target.value)}
                    onKeyPress={(e) => e.key === 'Enter' && savePreset()}
                    className="preset-name-input"
                  />
                  <button onClick={savePreset} className="save-preset-button">
                    💾 Guardar
                  </button>
                </div>

                {isLoadingPresets ? (
                  <div className="loading-presets-message">
                    <LoadingSpinnerBlock size="sm" minHeight="80px" />
                  </div>
                ) : savedPresets.length > 0 ? (
                  <div className="presets-list">
                    {savedPresets.map(preset => (
                      <div 
                        key={preset.id} 
                        className={`preset-item ${selectedPreset === preset.id ? 'active' : ''}`}
                      >
                        <button
                          onClick={() => loadPreset(preset.id)}
                          className="preset-load-button"
                          title={`Cargar preset: ${preset.name}`}
                        >
                          {preset.name}
                        </button>
                        <button
                          onClick={() => deletePreset(preset.id)}
                          className="preset-delete-button"
                          title="Eliminar preset"
                        >
                          🗑️
                        </button>
                      </div>
                    ))}
                  </div>
                ) : (
                  <p className="no-presets-message">
                    No hay presets guardados. Ajusta los valores y guarda tu configuración.
                  </p>
                )}
              </div>
            </div>
          </div>

          {/* Previews lado a lado */}
          <div className="preview-panels">
            <div className="preview-panel">
              <h3>Referencia (Preset)</h3>
              <div 
                className="loader-display preset-display" 
                style={{ backgroundColor: config.backgroundColor }}
              >
                <VindaOrbitLoaderV3
                  size={PRESET.size}
                  speed={PRESET.speed}
                  strokeV={PRESET.strokeV}
                  strokeOrbit={PRESET.strokeOrbit}
                  vAngle={PRESET.vAngle}
                  dotRadius={PRESET.dotRadius}
                  orbitYOffset={PRESET.orbitYOffset}
                  orbitScale={PRESET.orbitScale}
                  easingMode={PRESET.easingMode}
                  easingIntensity={PRESET.easingIntensity}
                  outlineEnabled={PRESET.outlineEnabled}
                  outlineVWidth={PRESET.outlineVWidth}
                  outlineOrbitWidth={PRESET.outlineOrbitWidth}
                  backgroundColor={config.backgroundColor}
                  color={PRESET.color}
                  dotVisible={PRESET.dotVisible}
                  floatEnabled={PRESET.floatEnabled}
                  floatIntensity={PRESET.floatIntensity}
                  floatSpeed={PRESET.floatSpeed}
                  floatPattern={PRESET.floatPattern}
                />
              </div>
              <div className="preset-values">
                <p>Tamaño: {PRESET.size}px | Velocidad: {PRESET.speed}s</p>
                <p>V: {PRESET.strokeV}px | Órbita: {PRESET.strokeOrbit}px</p>
                <p>Ángulo: {PRESET.vAngle}° | Dot: {PRESET.dotRadius}px</p>
                <p>Altura: {PRESET.orbitYOffset}px | Scale: {PRESET.orbitScale}×</p>
                <p>Easing: {PRESET.easingMode} ({PRESET.easingIntensity}%)</p>
                <p>Outline V: {PRESET.outlineVWidth}px | Órbita: {PRESET.outlineOrbitWidth}px</p>
                <p>🎈 Flotación: {PRESET.floatEnabled ? `${PRESET.floatIntensity} - ${PRESET.floatSpeed} - ${PRESET.floatPattern}` : 'OFF'}</p>
              </div>
            </div>

            <div className="preview-panel active-panel">
              <h3>Configurable (Live)</h3>
              <div 
                className="loader-display configurable-display" 
                style={{ backgroundColor: config.backgroundColor }}
              >
                <VindaOrbitLoaderV3
                  size={config.size}
                  speed={config.speed}
                  strokeV={config.strokeV}
                  strokeOrbit={config.strokeOrbit}
                  vAngle={config.vAngle}
                  dotRadius={config.dotRadius}
                  orbitYOffset={config.orbitYOffset}
                  orbitScale={config.orbitScale}
                  easingMode={config.easingMode}
                  easingIntensity={config.easingIntensity}
                  outlineEnabled={config.outlineEnabled}
                  outlineVWidth={config.outlineVWidth}
                  outlineOrbitWidth={config.outlineOrbitWidth}
                  backgroundColor={config.backgroundColor}
                  color={config.color}
                  dotVisible={config.dotVisible}
                  floatEnabled={config.floatEnabled}
                  floatIntensity={config.floatIntensity}
                  floatSpeed={config.floatSpeed}
                  floatPattern={config.floatPattern}
                />
              </div>
              <div className="preset-values">
                <p>Tamaño: {config.size}px | Velocidad: {config.speed}s</p>
                <p>V: {config.strokeV}px | Órbita: {config.strokeOrbit}px</p>
                <p>Ángulo: {config.vAngle}° | Dot: {config.dotRadius}px</p>
                <p>Altura: {config.orbitYOffset}px | Scale: {typeof config.orbitScale === 'number' ? config.orbitScale.toFixed(2) : '—'}×</p>
                <p>Easing: {config.easingMode} ({config.easingIntensity}%)</p>
                <p>Outline V: {config.outlineVWidth}px | Órbita: {config.outlineOrbitWidth}px</p>
                <p>🎈 Flotación: {config.floatEnabled ? `${config.floatIntensity} - ${config.floatSpeed} - ${config.floatPattern}` : 'OFF'}</p>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
};

export default VindaLoaderDemo;
