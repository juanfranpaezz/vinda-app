/**
 * useVoiceInput — Custom hook for browser-native voice input (Web Speech API).
 *
 * Uses SpeechRecognition with webkitSpeechRecognition fallback.
 * Returns voice capture controls and state for integration into chat UIs.
 *
 * @param {Object} options
 * @param {string}  [options.lang='es-AR']          — Recognition language
 * @param {Function} [options.onTranscript]         — Called with final transcript text
 * @param {Function} [options.onError]              — Called on recognition error
 * @param {boolean}  [options.autoSend=true]        — Auto-call onTranscript after delay
 * @param {number}   [options.autoSendDelay=1500]   — ms to wait before auto-send
 * @param {number}   [options.silenceTimeout=8000]  — ms of silence before auto-stop
 */
import { useState, useRef, useCallback, useEffect } from 'react';

const SpeechRecognition =
  typeof window !== 'undefined'
    ? window.SpeechRecognition || window.webkitSpeechRecognition
    : null;

const SPEECH_LANG = 'es-AR';

export default function useVoiceInput({
  lang = SPEECH_LANG,
  onTranscript,
  onError,
  autoSend = true,
  autoSendDelay = 1500,
  silenceTimeout = 8000,
} = {}) {
  const [isListening, setIsListening] = useState(false);
  const [transcript, setTranscript] = useState('');
  const [interimTranscript, setInterimTranscript] = useState('');
  const [error, setError] = useState(null);

  const recognitionRef = useRef(null);
  const silenceTimerRef = useRef(null);
  const autoSendTimerRef = useRef(null);
  const isStoppingRef = useRef(false);

  const isSupported = !!SpeechRecognition;

  // Cleanup timers
  const clearTimers = useCallback(() => {
    if (silenceTimerRef.current) {
      clearTimeout(silenceTimerRef.current);
      silenceTimerRef.current = null;
    }
    if (autoSendTimerRef.current) {
      clearTimeout(autoSendTimerRef.current);
      autoSendTimerRef.current = null;
    }
  }, []);

  const stopListening = useCallback(() => {
    clearTimers();
    isStoppingRef.current = true;
    if (recognitionRef.current) {
      try {
        recognitionRef.current.stop();
      } catch {
        // Already stopped
      }
    }
    setIsListening(false);
    setInterimTranscript('');
  }, [clearTimers]);

  const startListening = useCallback(() => {
    if (!isSupported) return;
    if (isListening) {
      stopListening();
      return;
    }

    // Reset state
    setError(null);
    setTranscript('');
    setInterimTranscript('');
    isStoppingRef.current = false;

    const recognition = new SpeechRecognition();
    recognition.lang = lang;
    recognition.continuous = false;
    recognition.interimResults = true;
    recognition.maxAlternatives = 1;

    recognition.onstart = () => {
      setIsListening(true);
      // Silence timeout — auto-stop if nothing heard
      silenceTimerRef.current = setTimeout(() => {
        if (!isStoppingRef.current) {
          stopListening();
        }
      }, silenceTimeout);
    };

    recognition.onresult = (event) => {
      // Reset silence timer on any result
      if (silenceTimerRef.current) {
        clearTimeout(silenceTimerRef.current);
        silenceTimerRef.current = setTimeout(() => {
          if (!isStoppingRef.current) {
            stopListening();
          }
        }, silenceTimeout);
      }

      let interim = '';
      let final = '';

      for (let i = event.resultIndex; i < event.results.length; i++) {
        const result = event.results[i];
        if (result.isFinal) {
          final += result[0].transcript;
        } else {
          interim += result[0].transcript;
        }
      }

      if (interim) {
        setInterimTranscript(interim);
      }

      if (final) {
        setTranscript(final);
        setInterimTranscript('');
        clearTimers();
        setIsListening(false);

        // Auto-send after delay
        if (autoSend && onTranscript) {
          autoSendTimerRef.current = setTimeout(() => {
            onTranscript(final);
          }, autoSendDelay);
        }
      }
    };

    recognition.onerror = (event) => {
      clearTimers();
      setIsListening(false);
      setInterimTranscript('');

      let errorMsg = null;
      switch (event.error) {
        case 'not-allowed':
        case 'permission-denied':
          errorMsg =
            'Necesitamos acceso al microfono para voz. Podes habilitarlo en la configuracion del navegador.';
          break;
        case 'no-speech':
          errorMsg =
            'No escuche nada. Toca el microfono e intenta de nuevo.';
          break;
        case 'network':
          errorMsg =
            'Sin conexion. La voz necesita internet para funcionar.';
          break;
        case 'aborted':
          // User-initiated abort, no error message
          return;
        default:
          errorMsg = `Error de reconocimiento de voz (${event.error}).`;
      }

      setError(errorMsg);
      if (onError) onError(errorMsg);
    };

    recognition.onend = () => {
      setIsListening(false);
      setInterimTranscript('');
      recognitionRef.current = null;
    };

    recognitionRef.current = recognition;

    try {
      recognition.start();
    } catch (err) {
      setError('No se pudo iniciar el reconocimiento de voz.');
      setIsListening(false);
    }
  }, [
    isSupported,
    isListening,
    lang,
    silenceTimeout,
    autoSend,
    autoSendDelay,
    onTranscript,
    onError,
    stopListening,
    clearTimers,
  ]);

  // Cleanup on unmount
  useEffect(() => {
    return () => {
      clearTimers();
      if (recognitionRef.current) {
        try {
          recognitionRef.current.abort();
        } catch {
          // noop
        }
      }
    };
  }, [clearTimers]);

  return {
    isListening,
    isSupported,
    transcript,
    interimTranscript,
    startListening,
    stopListening,
    error,
    clearError: () => setError(null),
    cancelAutoSend: () => {
      if (autoSendTimerRef.current) {
        clearTimeout(autoSendTimerRef.current);
        autoSendTimerRef.current = null;
      }
    },
  };
}
