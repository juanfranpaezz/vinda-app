import React, { useState } from 'react';
import WhatsAppShareButton from '../ui/WhatsAppShareButton';
import { generateBusinessShareMessage } from '../../utils/shareUtils';

/**
 * ShareBusinessBanner — subtle strip shown on business public profiles.
 * Encourages visitors to share the business via WhatsApp.
 *
 * Props:
 *   businessName {string}  Display name of the business
 *   category     {string}  Primary service category (e.g. "peluquería", "gym")
 *   url          {string}  URL to the business public profile (defaults to current URL)
 *   className    {string}  Optional extra CSS class on the banner wrapper
 */
const ShareBusinessBanner = ({
  businessName,
  category,
  url,
  className = '',
}) => {
  const [isHovered, setIsHovered] = useState(false);

  const shareUrl = url || window.location.href;
  const message =
    businessName
      ? generateBusinessShareMessage(businessName, category || '', shareUrl)
      : null;

  const bannerStyle = {
    display: 'flex',
    alignItems: 'center',
    justifyContent: 'space-between',
    flexWrap: 'wrap',
    gap: '0.75rem',
    backgroundColor: isHovered ? '#eef4f9' : '#f4f8fb',
    border: '1px solid #d6e4ef',
    borderRadius: '6px',
    padding: '0.75rem 1.25rem',
    transition: 'background-color 150ms ease',
  };

  const textStyle = {
    margin: 0,
    fontSize: '0.875rem',
    color: '#0f3a5a',
    fontWeight: '500',
  };

  if (!message) return null;

  return (
    <div
      style={bannerStyle}
      className={className}
      role="complementary"
      aria-label="Compartir negocio"
      onMouseEnter={() => setIsHovered(true)}
      onMouseLeave={() => setIsHovered(false)}
    >
      <p style={textStyle}>¿Te gustó? Compartilo con alguien</p>
      <WhatsAppShareButton message={message} size="sm" variant="full" />
    </div>
  );
};

export default ShareBusinessBanner;
