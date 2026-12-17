import React, { useState } from 'react';
import { generateWhatsAppUrl } from '../../utils/shareUtils';

/**
 * WhatsApp share button — opens wa.me link in a new tab.
 *
 * Props:
 *   message  {string}          Pre-filled share message
 *   size     {'sm' | 'md'}     Button size. Default: 'md'
 *   variant  {'icon' | 'full'} 'icon' = icon only; 'full' = icon + text. Default: 'full'
 *   className {string}         Optional extra CSS class
 */
const WhatsAppShareButton = ({
  message,
  size = 'md',
  variant = 'full',
  className = '',
}) => {
  const [isHovered, setIsHovered] = useState(false);

  const handleShare = () => {
    if (!message) return;
    const url = generateWhatsAppUrl(message);
    window.open(url, '_blank', 'noopener,noreferrer');
  };

  // WhatsApp brand color — the only green in the app, per brand spec
  const WA_GREEN = '#25D366';
  const WA_GREEN_DARK = '#1ebe5d';

  const sizePx = size === 'sm' ? 16 : 20;

  const buttonStyle = {
    display: 'inline-flex',
    alignItems: 'center',
    justifyContent: 'center',
    gap: '0.5rem',
    backgroundColor: isHovered ? WA_GREEN_DARK : WA_GREEN,
    color: '#ffffff',
    border: 'none',
    borderRadius: '4px',
    padding: size === 'sm' ? '0.4rem 0.75rem' : '0.6rem 1.1rem',
    fontSize: size === 'sm' ? '0.8rem' : '0.875rem',
    fontWeight: '600',
    fontFamily: 'inherit',
    cursor: 'pointer',
    transition: 'background-color 180ms ease',
    textDecoration: 'none',
    whiteSpace: 'nowrap',
    outline: 'none',
  };

  // WhatsApp SVG icon — speech bubble with phone
  const WhatsAppIcon = () => (
    <svg
      width={sizePx}
      height={sizePx}
      viewBox="0 0 24 24"
      fill="currentColor"
      aria-hidden="true"
      xmlns="http://www.w3.org/2000/svg"
    >
      <path d="M17.472 14.382c-.297-.149-1.758-.867-2.03-.967-.273-.099-.471-.148-.67.15-.197.297-.767.966-.94 1.164-.173.199-.347.223-.644.075-.297-.15-1.255-.463-2.39-1.475-.883-.788-1.48-1.761-1.653-2.059-.173-.297-.018-.458.13-.606.134-.133.298-.347.446-.52.149-.174.198-.298.298-.497.099-.198.05-.371-.025-.52-.075-.149-.669-1.612-.916-2.207-.242-.579-.487-.5-.669-.51-.173-.008-.371-.01-.57-.01-.198 0-.52.074-.792.372-.272.297-1.04 1.016-1.04 2.479 0 1.462 1.065 2.875 1.213 3.074.149.198 2.096 3.2 5.077 4.487.709.306 1.262.489 1.694.625.712.227 1.36.195 1.871.118.571-.085 1.758-.719 2.006-1.413.248-.694.248-1.289.173-1.413-.074-.124-.272-.198-.57-.347m-5.421 7.403h-.004a9.87 9.87 0 01-5.031-1.378l-.361-.214-3.741.982.998-3.648-.235-.374a9.86 9.86 0 01-1.51-5.26c.001-5.45 4.436-9.884 9.888-9.884 2.64 0 5.122 1.03 6.988 2.898a9.825 9.825 0 012.893 6.994c-.003 5.45-4.437 9.884-9.885 9.884m8.413-18.297A11.815 11.815 0 0012.05 0C5.495 0 .16 5.335.157 11.892c0 2.096.547 4.142 1.588 5.945L.057 24l6.305-1.654a11.882 11.882 0 005.683 1.448h.005c6.554 0 11.89-5.335 11.893-11.893a11.821 11.821 0 00-3.48-8.413z" />
    </svg>
  );

  return (
    <button
      type="button"
      style={buttonStyle}
      onClick={handleShare}
      onMouseEnter={() => setIsHovered(true)}
      onMouseLeave={() => setIsHovered(false)}
      className={className}
      aria-label="Compartir por WhatsApp"
      disabled={!message}
    >
      <WhatsAppIcon />
      {variant === 'full' && <span>Compartir por WhatsApp</span>}
    </button>
  );
};

export default WhatsAppShareButton;
