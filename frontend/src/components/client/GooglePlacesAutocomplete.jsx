import React, { useEffect, useRef, useState } from 'react';

const SCRIPT_MARKER = 'data-vinda-google-places';

/**
 * Autocompletado de direcciones (Google Places) si existe VITE_GOOGLE_MAPS_API_KEY.
 * Sin API key el padre debe renderizar un input de texto plano.
 */
export default function GooglePlacesAutocomplete({
  value,
  onChange,
  onPlaceResolved,
  disabled,
  placeholder,
  inputStyle,
}) {
  const inputRef = useRef(null);
  const listenerRef = useRef(null);
  const acRef = useRef(null);
  const [ready, setReady] = useState(false);
  const apiKey = import.meta.env.VITE_GOOGLE_MAPS_API_KEY;

  useEffect(() => {
    if (!apiKey || typeof window === 'undefined') return;

    const done = () =>
      window.google?.maps?.places ? setReady(true) : setReady(false);

    if (window.google?.maps?.places) {
      done();
      return;
    }

    const existing = document.querySelector(`script[${SCRIPT_MARKER}]`);
    if (existing) {
      existing.addEventListener('load', done);
      return () => existing.removeEventListener('load', done);
    }

    const s = document.createElement('script');
    s.setAttribute(SCRIPT_MARKER, '1');
    s.async = true;
    s.src = `https://maps.googleapis.com/maps/api/js?key=${encodeURIComponent(apiKey)}&libraries=places&language=es`;
    s.onload = () => done();
    s.onerror = () => setReady(false);
    document.head.appendChild(s);
  }, [apiKey]);

  useEffect(() => {
    if (!ready || !inputRef.current || !window.google?.maps?.places) return;

    const ac = new window.google.maps.places.Autocomplete(inputRef.current, {
      fields: ['formatted_address', 'place_id', 'geometry', 'name'],
      types: ['establishment', 'geocode'],
    });
    acRef.current = ac;

    listenerRef.current = ac.addListener('place_changed', () => {
      const p = ac.getPlace();
      const addr = p.formatted_address || p.name || '';
      onChange?.(addr);
      const loc = p.geometry?.location;
      if (loc) {
        onPlaceResolved?.({
          placeId: p.place_id || null,
          lat: typeof loc.lat === 'function' ? loc.lat() : loc.lat,
          lng: typeof loc.lng === 'function' ? loc.lng() : loc.lng,
        });
      } else {
        onPlaceResolved?.({ placeId: p.place_id || null, lat: null, lng: null });
      }
    });

    return () => {
      if (listenerRef.current && window.google?.maps?.event) {
        window.google.maps.event.removeListener(listenerRef.current);
      }
      listenerRef.current = null;
      acRef.current = null;
    };
  }, [ready, onChange, onPlaceResolved]);

  if (!apiKey) return null;

  return (
    <input
      ref={inputRef}
      type="text"
      value={value}
      onChange={(e) => {
        onChange(e.target.value);
        onPlaceResolved?.({ placeId: null, lat: null, lng: null });
      }}
      disabled={disabled}
      placeholder={placeholder}
      style={inputStyle}
      autoComplete="off"
    />
  );
}
