// EmptyState: gap detectado R-52 2026-05-09 — mobile tenía EmptyStateCard.tsx pero frontend no tenía equivalente reutilizable
import React from 'react';
import PropTypes from 'prop-types';
import Button from './Button';

const styles = {
  container: {
    display: 'flex',
    flexDirection: 'column',
    alignItems: 'center',
    justifyContent: 'center',
    padding: 'var(--space-12) var(--space-6)',
    textAlign: 'center',
  },
  icon: {
    marginBottom: 'var(--space-4)',
    color: 'var(--color-text-tertiary)',
    fontSize: '3rem',
    lineHeight: 1,
  },
  title: {
    margin: 0,
    marginBottom: 'var(--space-2)',
    fontSize: 'var(--text-lg)',
    fontWeight: 'var(--font-semibold)',
    color: 'var(--color-text)',
    lineHeight: 'var(--leading-snug)',
  },
  description: {
    margin: 0,
    marginBottom: 'var(--space-6)',
    fontSize: 'var(--text-sm)',
    color: 'var(--color-text-secondary)',
    lineHeight: 'var(--leading-normal)',
    maxWidth: '320px',
  },
};

export function EmptyState({ icon, title, description, cta }) {
  return (
    <div style={styles.container}>
      {icon && (
        <div style={styles.icon} role="presentation" aria-hidden="true">
          {icon}
        </div>
      )}
      <h3 style={styles.title}>{title}</h3>
      {description && <p style={styles.description}>{description}</p>}
      {cta && (
        <Button variant="primary" onClick={cta.onClick}>
          {cta.label}
        </Button>
      )}
    </div>
  );
}

EmptyState.propTypes = {
  icon: PropTypes.node,
  title: PropTypes.string.isRequired,
  description: PropTypes.string,
  cta: PropTypes.shape({
    label: PropTypes.string.isRequired,
    onClick: PropTypes.func.isRequired,
  }),
};

export default EmptyState;
