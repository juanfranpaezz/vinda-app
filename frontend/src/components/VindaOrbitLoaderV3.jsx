import React, { useEffect, useRef, useMemo } from 'react';
import styles from './vindaOrbitLoaderV3.module.css';

// Funciones de easing
const easingFunctions = {
  linear: (t) => t,
  easeIn: (t) => t * t,
  easeOut: (t) => t * (2 - t),
  easeInOut: (t) => t < 0.5 ? 2 * t * t : -1 + (4 - 2 * t) * t,
  easeInOutSine: (t) => -(Math.cos(Math.PI * t) - 1) / 2,
  easeInOutCubic: (t) => t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2,
  easeInOutQuint: (t) => t < 0.5 ? 16 * t * t * t * t * t : 1 - Math.pow(-2 * t + 2, 5) / 2,
  loaderClassic: (t) => t < 0.5 ? 16 * t * t * t * t * t : 1 + 16 * (--t) * t * t * t * t,
  backInOut: (t) => {
    const c1 = 1.70158;
    const c2 = c1 * 1.525;
    return t < 0.5
      ? (Math.pow(2 * t, 2) * ((c2 + 1) * 2 * t - c2)) / 2
      : (Math.pow(2 * t - 2, 2) * ((c2 + 1) * (t * 2 - 2) + c2) + 2) / 2;
  },
  elasticSoft: (t) => {
    const c4 = (2 * Math.PI) / 3;
    return t === 0 ? 0 : t === 1 ? 1 :
      t < 0.5
        ? -(Math.pow(2, 20 * t - 10) * Math.sin((20 * t - 11.125) * c4)) / 2
        : (Math.pow(2, -20 * t + 10) * Math.sin((20 * t - 11.125) * c4)) / 2 + 1;
  },
  stepPulse: (t) => {
    // Suave step con interpolación sinusoidal
    const steps = 4;
    const stepSize = 1 / steps;
    const step = Math.floor(t / stepSize);
    const localT = (t - step * stepSize) / stepSize;
    const smoothT = -(Math.cos(Math.PI * localT) - 1) / 2;
    return (step + smoothT) * stepSize;
  }
};

const VindaOrbitLoaderV3 = ({
  size = 100,
  color = '#0f3a5a',
  speed = 2.5,
  strokeV = 56,
  strokeOrbit = 8,
  vAngle = 57, // Ángulo de apertura de la V en grados
  dotRadius = 12,
  orbitYOffset = 0, // Offset vertical de la órbita
  orbitScale = 1.0, // Escala de la órbita (mantiene ratio)
  easingMode = 'linear', // 'linear' | 'easeInOut' | 'loaderClassic'
  easingIntensity = 100, // 0-100
  outlineEnabled = true,
  outlineVWidth = 2,
  outlineOrbitWidth = 2,
  backgroundColor = '#ffffff',
  dotVisible = true,
  className = '',
  fullscreen = false,
  //  Nuevas opciones de flotación
  floatEnabled = false, // Activar flotación
  floatIntensity = 'medium', // 'subtle' | 'medium' | 'strong' | 'extreme'
  floatSpeed = 'normal', // 'slow' | 'normal' | 'fast'
  floatPattern = 'smooth', // 'smooth' | 'bounce' | 'wave' | 'pulse'
}) => {
  const dotBackRef = useRef(null);
  const dotFrontRef = useRef(null);
  const svgRef = useRef(null);
  const animationRef = useRef(null);
  const startTimeRef = useRef(null);

  //  Configuración de flotación
  const floatConfig = useMemo(() => {
    const intensityMap = {
      subtle: { amplitude: 5 },
      medium: { amplitude: 15 },
      strong: { amplitude: 30 },
      extreme: { amplitude: 50 }
    };
    
    const speedMap = {
      slow: 4000,    // 4 segundos por ciclo
      normal: 2500,  // 2.5 segundos
      fast: 1500     // 1.5 segundos
    };
    
    return {
      ...intensityMap[floatIntensity],
      cycleTime: speedMap[floatSpeed]
    };
  }, [floatIntensity, floatSpeed]);

  // Parámetros base de la órbita
  const cxBase = 500;
  const cyBase = 530;
  const rxBase = 452;
  const ryBase = 116;
  const ratio = ryBase / rxBase; // 0.257 - mantener constante
  
  // Parámetros calculados con offset y scale
  const cx = cxBase;
  const cy = cyBase + orbitYOffset;
  const rx = rxBase * orbitScale;
  const ry = rxBase * ratio * orbitScale;
  
  // Geometría de la V basada en el ángulo
  const vGeometry = useMemo(() => {
    const apexX = 500;
    const apexY = 720;
    const topY = 180;
    const height = apexY - topY;
    
    // Calcular spread basado en el ángulo
    // spread = height * tan(angle/2)
    const angleRad = (vAngle * Math.PI) / 180;
    const spread = height * Math.tan(angleRad / 2);
    
    const leftX = apexX - spread;
    const rightX = apexX + spread;
    
    return {
      leftTop: { x: leftX, y: topY },
      apex: { x: apexX, y: apexY },
      rightTop: { x: rightX, y: topY }
    };
  }, [vAngle]);

  // ViewBox dinámico para evitar recortes
  const viewBoxParams = useMemo(() => {
    const maxStroke = Math.max(strokeV, strokeOrbit);
    const maxOutline = Math.max(outlineVWidth, outlineOrbitWidth);
    const outline = outlineEnabled ? maxOutline : 0;
    const padding = (maxStroke + outline * 2 + dotRadius * 2) * orbitScale + 50;
    
    return {
      x: -padding,
      y: -padding,
      width: 1000 + padding * 2,
      height: 1000 + padding * 2,
    };
  }, [strokeV, strokeOrbit, dotRadius, orbitScale, outlineEnabled, outlineVWidth, outlineOrbitWidth]);

  useEffect(() => {
    // Verificar prefers-reduced-motion
    const prefersReducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    if (prefersReducedMotion) return;

    const easingFn = easingFunctions[easingMode] || easingFunctions.linear;
    const intensity = easingIntensity / 100; // 0 a 1

    const animate = (timestamp) => {
      if (!startTimeRef.current) startTimeRef.current = timestamp;
      const elapsed = timestamp - startTimeRef.current;
      // speed === 0: logo estático (una frame y salir)
      const progressLinear = speed === 0 ? 0 : (elapsed / (speed * 1000)) % 1;
      if (speed === 0) {
        // Posicionar dots una vez (t=0) y no volver a animar
        const t = 0;
        const x = cx + rx * Math.cos(t);
        const y = cy + ry * Math.sin(t);
        if (dotBackRef.current) {
          dotBackRef.current.setAttribute('cx', x);
          dotBackRef.current.setAttribute('cy', y);
          dotBackRef.current.style.opacity = '1';
        }
        if (dotFrontRef.current) {
          dotFrontRef.current.setAttribute('cx', x);
          dotFrontRef.current.setAttribute('cy', y);
          dotFrontRef.current.style.opacity = '0';
        }
        return;
      }

      // Aplicar easing con intensidad
      const progressEased = easingFn(progressLinear);
      const progress = progressLinear * (1 - intensity) + progressEased * intensity;
      
      // t en radianes (0 a 2π)
      const t = progress * Math.PI * 2;
      
      // Posición en la elipse
      const x = cx + rx * Math.cos(t);
      const y = cy + ry * Math.sin(t);
      
      // Depth: sin(t) da -1 (atrás) a +1 (adelante)
      const z = Math.sin(t);
      
      // Transición suave en la zona de cruce (z ≈ 0)
      const transitionBand = 0.15;
      
      if (z < -transitionBand) {
        // Completamente atrás
        if (dotBackRef.current) {
          dotBackRef.current.setAttribute('cx', x);
          dotBackRef.current.setAttribute('cy', y);
          dotBackRef.current.style.opacity = '1';
        }
        if (dotFrontRef.current) {
          dotFrontRef.current.style.opacity = '0';
        }
      } else if (z > transitionBand) {
        // Completamente adelante
        if (dotFrontRef.current) {
          dotFrontRef.current.setAttribute('cx', x);
          dotFrontRef.current.setAttribute('cy', y);
          dotFrontRef.current.style.opacity = '1';
        }
        if (dotBackRef.current) {
          dotBackRef.current.style.opacity = '0';
        }
      } else {
        // Zona de transición: ambos dots en la misma posición, interpolando opacity
        const normalizedZ = (z + transitionBand) / (2 * transitionBand); // 0 a 1
        const frontOpacity = normalizedZ;
        const backOpacity = 1 - normalizedZ;
        
        if (dotBackRef.current) {
          dotBackRef.current.setAttribute('cx', x);
          dotBackRef.current.setAttribute('cy', y);
          dotBackRef.current.style.opacity = backOpacity;
        }
        if (dotFrontRef.current) {
          dotFrontRef.current.setAttribute('cx', x);
          dotFrontRef.current.setAttribute('cy', y);
          dotFrontRef.current.style.opacity = frontOpacity;
        }
      }
      
      //  Aplicar flotación si está habilitada
      if (floatEnabled && svgRef.current) {
        const floatProgress = (elapsed / floatConfig.cycleTime) % 1;
        let floatY = 0;
        
        switch (floatPattern) {
          case 'smooth':
            // Movimiento sinusoidal suave
            floatY = Math.sin(floatProgress * Math.PI * 2) * floatConfig.amplitude;
            break;
            
          case 'bounce':
            // Rebote con efecto de gravedad
            const bounceT = (floatProgress % 1) * Math.PI * 2;
            floatY = Math.abs(Math.sin(bounceT)) * floatConfig.amplitude * -1;
            break;
            
          case 'wave':
            // Onda compleja con armónicos
            floatY = (Math.sin(floatProgress * Math.PI * 2) + 
                      Math.sin(floatProgress * Math.PI * 4) * 0.3) * 
                     floatConfig.amplitude * 0.7;
            break;
            
          case 'pulse':
            // Pulso expansivo-contractivo
            const pulseT = floatProgress * Math.PI * 2;
            floatY = Math.sin(pulseT) * floatConfig.amplitude;
            const scale = 1 + Math.sin(pulseT) * 0.05;
            svgRef.current.style.transform = `translateY(${floatY}px) scale(${scale})`;
            animationRef.current = requestAnimationFrame(animate);
            return;
        }
        
        svgRef.current.style.transform = `translateY(${floatY}px)`;
      }
      
      animationRef.current = requestAnimationFrame(animate);
    };

    animationRef.current = requestAnimationFrame(animate);

    return () => {
      if (animationRef.current) {
        cancelAnimationFrame(animationRef.current);
      }
    };
  }, [speed, cx, cy, rx, ry, dotRadius, easingMode, easingIntensity, floatEnabled, floatConfig, floatPattern]);

  const loaderContent = (
    <svg
      ref={svgRef}
      className={`${styles.loader} ${floatEnabled ? styles.floating : ''} ${className}`}
      width={size}
      height={size}
      viewBox={`${viewBoxParams.x} ${viewBoxParams.y} ${viewBoxParams.width} ${viewBoxParams.height}`}
      role="status"
      aria-label="En progreso"
      style={{
        '--loader-color': color,
        overflow: 'visible',
        transition: floatEnabled ? 'none' : undefined,
      }}
    >
      <defs>
        {/* Clip solo para arco delantero (mitad inferior) */}
        <clipPath id="clipFrontV3">
          <rect x="-1000" y={cy} width="3000" height="2000" />
        </clipPath>
      </defs>

      {/* Grupo trasero (behind): órbita COMPLETA sin clip — elimina seam */}
      <g className={styles.behind}>
        {outlineEnabled && outlineOrbitWidth > 0 && (
          <ellipse
            cx={cx}
            cy={cy}
            rx={rx}
            ry={ry}
            fill="none"
            stroke={backgroundColor}
            strokeWidth={strokeOrbit + outlineOrbitWidth * 2}
            strokeLinecap="round"
          />
        )}
        <ellipse
          cx={cx}
          cy={cy}
          rx={rx}
          ry={ry}
          fill="none"
          stroke="currentColor"
          strokeWidth={strokeOrbit}
          strokeLinecap="round"
          className={styles.orbitBack}
        />
        {/* Dot trasero - tamaño constante */}
        {dotVisible && (
          <circle
            ref={dotBackRef}
            cx={cx + rx}
            cy={cy}
            r={dotRadius}
            fill="currentColor"
            className={styles.dot}
          />
        )}
      </g>

      {/* V estática (middle) - configurable */}
      <g className={styles.vShape}>
        {/* Outline V */}
        {outlineEnabled && outlineVWidth > 0 && (
          <path
            d={`M ${vGeometry.leftTop.x} ${vGeometry.leftTop.y} L ${vGeometry.apex.x} ${vGeometry.apex.y} L ${vGeometry.rightTop.x} ${vGeometry.rightTop.y}`}
            fill="none"
            stroke={backgroundColor}
            strokeWidth={strokeV + outlineVWidth * 2}
            strokeLinecap="round"
            strokeLinejoin="round"
          />
        )}
        {/* V principal */}
        <path
          d={`M ${vGeometry.leftTop.x} ${vGeometry.leftTop.y} L ${vGeometry.apex.x} ${vGeometry.apex.y} L ${vGeometry.rightTop.x} ${vGeometry.rightTop.y}`}
          fill="none"
          stroke="currentColor"
          strokeWidth={strokeV}
          strokeLinecap="round"
          strokeLinejoin="round"
        />
      </g>

      {/* Grupo delantero (front) */}
      <g className={styles.front}>
        {/* Outline órbita delantera */}
        {outlineEnabled && outlineOrbitWidth > 0 && (
          <ellipse
            cx={cx}
            cy={cy}
            rx={rx}
            ry={ry}
            fill="none"
            stroke={backgroundColor}
            strokeWidth={strokeOrbit + outlineOrbitWidth * 2}
            strokeLinecap="round"
            clipPath="url(#clipFrontV3)"
          />
        )}
        {/* Órbita delantera - mismo color y grosor */}
        <ellipse
          cx={cx}
          cy={cy}
          rx={rx}
          ry={ry}
          fill="none"
          stroke="currentColor"
          strokeWidth={strokeOrbit}
          strokeLinecap="round"
          clipPath="url(#clipFrontV3)"
          className={styles.orbitFront}
        />
        {/* Dot delantero - tamaño constante */}
        {dotVisible && (
          <circle
            ref={dotFrontRef}
            cx={cx + rx}
            cy={cy}
            r={dotRadius}
            fill="currentColor"
            className={styles.dot}
          />
        )}
      </g>
    </svg>
  );

  if (fullscreen) {
    return <div className={styles.overlay}>{loaderContent}</div>;
  }

  return loaderContent;
};

export default VindaOrbitLoaderV3;
