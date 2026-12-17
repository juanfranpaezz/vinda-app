import React, { useState } from 'react';
import WhatsAppShareButton from '../ui/WhatsAppShareButton';
import {
  generateBookingShareMessage,
  copyToClipboard,
} from '../../utils/shareUtils';

/**
 * ShareBookingCard — shown in booking confirmation / success flows.
 *
 * Props:
 *   businessName {string}   Display name of the booked business
 *   url          {string}   URL to share (defaults to current page URL)
 *   className    {string}   Optional extra CSS class on the card wrapper
 */
const ShareBookingCard = ({ businessName, url, className = '' }) => {
  const [copied, setCopied] = useState(false);

  const shareUrl = url || window.location.href;
  const message = businessName
    ? generateBookingShareMessage(businessName, shareUrl)
    : null;

  const handleCopy = async () => {
    const success = await copyToClipboard(shareUrl);
    if (success) {
      setCopied(true);
      setTimeout(() => setCopied(false), 2500);
    }
  };

  // WAVE-C2 fix CAT05-V019 (audit 2026-04-25): hex hardcoded migrados a design tokens
  const cardStyle = {
    backgroundColor: 'var(--color-surface)',
    border: '1px solid var(--color-border)',
    borderRadius: 'var(--radius-sm)',
    padding: '1.25rem 1.5rem',
    display: 'flex',
    flexDirection: 'column',
    gap: '0.875rem',
  };

  const headingStyle = {
    margin: 0,
    fontSize: '0.9375rem',
    fontWeight: '600',
    color: 'var(--color-primary)',
    lineHeight: 1.4,
  };

  const actionsStyle = {
    display: 'flex',
    flexWrap: 'wrap',
    gap: '0.625rem',
    alignItems: 'center',
  };

  const copyButtonStyle = {
    display: 'inline-flex',
    alignItems: 'center',
    gap: '0.4rem',
    backgroundColor: 'transparent',
    color: 'var(--color-primary)',
    border: '1px solid var(--color-primary)',
    borderRadius: 'var(--radius-sm)',
    padding: '0.6rem 1rem',
    fontSize: '0.875rem',
    fontWeight: '500',
    fontFamily: 'inherit',
    cursor: 'pointer',
    transition: 'var(--transition-fast)',
    whiteSpace: 'nowrap',
    outline: 'none',
  };

  const copyButtonActiveStyle = {
    ...copyButtonStyle,
    backgroundColor: 'var(--color-primary)',
    color: 'var(--color-text-inverse)',
  };

  return (
    <div style={cardStyle} className={className} role="region" aria-label="Compartir negocio">
      <p style={headingStyle}>
        ¡Listo! ¿Querés compartir este lugar con alguien?
      </p>
      <div style={actionsStyle}>
        {message && (
          <WhatsAppShareButton message={message} size="md" variant="full" />
        )}
        <button
          type="button"
          style={copied ? copyButtonActiveStyle : copyButtonStyle}
          onClick={handleCopy}
          aria-label="Copiar link al portapapeles"
        >
          {/* Clipboard icon */}
          <svg
            width={16}
            height={16}
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            strokeWidth={2}
            strokeLinecap="round"
            strokeLinejoin="round"
            aria-hidden="true"
          >
            <rect x="9" y="9" width="13" height="13" rx="2" ry="2" />
            <path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1" />
          </svg>
          <span>{copied ? 'Link copiado' : 'Copiar link'}</span>
        </button>
      </div>
    </div>
  );
};

export default ShareBookingCard;
