/**
 * useTextToSpeech — Custom hook for browser-native text-to-speech (SpeechSynthesis API).
 *
 * Provides opt-in TTS for AI responses with Spanish voice preference.
 */
import { useState, useRef, useCallback, useEffect } from 'react';

const synth = typeof window !== 'undefined' ? window.speechSynthesis : null;

export default function useTextToSpeech({ lang = 'es-AR' } = {}) {
  const [isEnabled, setIsEnabled] = useState(false);
  const [isSpeaking, setIsSpeaking] = useState(false);
  const utteranceRef = useRef(null);

  const isSupported = !!synth;

  // Find the best Spanish voice
  const getVoice = useCallback(() => {
    if (!synth) return null;
    const voices = synth.getVoices();
    // Try es-AR first, then es-ES, then any es-*
    return (
      voices.find((v) => v.lang === 'es-AR') ||
      voices.find((v) => v.lang === 'es-ES') ||
      voices.find((v) => v.lang.startsWith('es')) ||
      null
    );
  }, []);

  const stop = useCallback(() => {
    if (synth) {
      synth.cancel();
    }
    setIsSpeaking(false);
    utteranceRef.current = null;
  }, []);

  const speak = useCallback(
    (text) => {
      if (!synth || !isEnabled || !text) return;

      // Stop any previous utterance
      stop();

      const utterance = new SpeechSynthesisUtterance(text);
      utterance.lang = lang;
      utterance.rate = 1.0;
      utterance.pitch = 1.0;

      const voice = getVoice();
      if (voice) {
        utterance.voice = voice;
      }

      utterance.onstart = () => setIsSpeaking(true);
      utterance.onend = () => setIsSpeaking(false);
      utterance.onerror = () => setIsSpeaking(false);

      utteranceRef.current = utterance;
      synth.speak(utterance);
    },
    [isEnabled, lang, getVoice, stop]
  );

  const toggle = useCallback(() => {
    setIsEnabled((prev) => {
      if (prev) {
        // Turning off — stop current speech
        stop();
      }
      return !prev;
    });
  }, [stop]);

  // Cleanup on unmount
  useEffect(() => {
    return () => {
      if (synth) synth.cancel();
    };
  }, []);

  // Preload voices (some browsers load async)
  useEffect(() => {
    if (synth && synth.onvoiceschanged !== undefined) {
      synth.onvoiceschanged = () => {};
    }
  }, []);

  return {
    isEnabled,
    isSpeaking,
    isSupported,
    speak,
    stop,
    toggle,
  };
}
