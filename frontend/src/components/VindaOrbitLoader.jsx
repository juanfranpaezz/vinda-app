import React from 'react';
import styles from './vindaOrbitLoader.module.css';

const VindaOrbitLoader = ({
  size = 100,
  color = '#0f3a5a',
  speed = 2.5,
  className = '',
  fullscreen = false,
}) => {
  const loaderContent = (
    <svg
      className={`${styles.loader} ${className}`}
      width={size}
      height={size}
      viewBox="0 0 1000 1000"
      role="status"
      aria-label="En progreso"
      style={{
        '--loader-color': color,
        '--loader-speed': `${speed}s`,
      }}
    >
      {/* Arco trasero (detrás de la V) */}
      <path
        className={styles.orbitBack}
        d="M 28 530 A 452 116 0 0 1 932 530"
        fill="none"
        stroke="currentColor"
        strokeWidth="8"
        strokeLinecap="round"
        pathLength="1000"
      />

      {/* V estática */}
      <g className={styles.vShape}>
        <path
          d="M 205 249 L 483 704 L 778 245"
          fill="none"
          stroke="currentColor"
          strokeWidth="56"
          strokeLinecap="round"
          strokeLinejoin="round"
        />
      </g>

      {/* Arco delantero (delante de la V) - animado */}
      <path
        className={styles.orbitFront}
        d="M 932 530 A 452 116 0 0 1 28 530"
        fill="none"
        stroke="currentColor"
        strokeWidth="8"
        strokeLinecap="round"
        pathLength="1000"
      />
    </svg>
  );

  if (fullscreen) {
    return <div className={styles.overlay}>{loaderContent}</div>;
  }

  return loaderContent;
};

export default VindaOrbitLoader;

