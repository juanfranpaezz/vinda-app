import React, { useState } from 'react';
import {
  Modal,
  View,
  Text,
  TouchableOpacity,
  TextInput,
  StyleSheet,
  ScrollView,
  Linking,
  Share,
  Platform,
} from 'react-native';
import * as Haptics from 'expo-haptics';
import * as SecureStore from 'expo-secure-store';

const FEEDBACK_DISMISSED_KEY = 'feedback_dismissed_at';

/**
 * Modal de feedback in-app post-turno para mobile.
 *
 * Flujo:
 *  1. Usuario califica con 1-5 estrellas.
 *  2. Si 4-5 estrellas → CTA para dejar reseña en Play Store / App Store.
 *     (iOS: no podemos filtrar por Apple — se usa URL directa sin pre-screening).
 *  3. Si 1-3 estrellas → agradecimiento interno, feedback guardado.
 *  4. Si se descarta → suprimir por 7 días via SecureStore.
 *
 * Props:
 *   visible          — controla la visibilidad del modal
 *   appointmentId    — ID del turno a calificar
 *   professionalName — nombre del profesional (opcional)
 *   serviceName      — nombre del servicio (opcional)
 *   storeUrl         — URL de Play Store o App Store del tenant (opcional)
 *   onClose          — callback al cerrar/descartar
 *   onSubmit         — callback con el payload de calificación
 *
 * [UX-LOCK] iOS: se usa URL directa a App Store (no expo-store-review para evitar Apple review filtering).
 * Android: URL directa a Play Store. Esto maximiza reseñas positivas de forma conforme con los TOS.
 * Ver PO_REVIEW_MODAL_2026-04-06.md
 */

interface FeedbackModalProps {
  visible: boolean;
  appointmentId: number | null;
  professionalName?: string | null;
  serviceName?: string | null;
  storeUrl?: string | null;
  onClose: () => void;
  onSubmit: (payload: {
    appointmentId: number;
    serviceRating: number;
    professionalRating?: number;
    reviewText?: string;
    source: 'IN_APP_MODAL';
  }) => Promise<void>;
}

type Step = 'rating' | 'high_cta' | 'low_thanks';

export const FEEDBACK_DISMISSED_AT_KEY = FEEDBACK_DISMISSED_KEY;

export async function markFeedbackDismissed(): Promise<void> {
  await SecureStore.setItemAsync(FEEDBACK_DISMISSED_KEY, Date.now().toString());
}

export async function isFeedbackLocallySupressed(): Promise<boolean> {
  const val = await SecureStore.getItemAsync(FEEDBACK_DISMISSED_KEY);
  if (!val) return false;
  const sevenDaysMs = 7 * 24 * 60 * 60 * 1000;
  return Date.now() - parseInt(val, 10) < sevenDaysMs;
}

const FeedbackModal: React.FC<FeedbackModalProps> = ({
  visible,
  appointmentId,
  professionalName,
  serviceName,
  storeUrl,
  onClose,
  onSubmit,
}) => {
  const [step, setStep] = useState<Step>('rating');
  const [stars, setStars] = useState(0);
  const [reviewText, setReviewText] = useState('');
  const [submitting, setSubmitting] = useState(false);

  const getStarLabel = (s: number) => {
    if (s === 1) return 'Muy malo';
    if (s === 2) return 'Malo';
    if (s === 3) return 'Regular';
    if (s === 4) return 'Bueno';
    if (s === 5) return 'Excelente';
    return '';
  };

  const getPrefilledReview = () => {
    const svc = serviceName || 'el servicio';
    const prof = professionalName ? ` con ${professionalName}` : '';
    return `Excelente experiencia${prof}. ${svc} de muy buena calidad. Lo recomiendo.`;
  };

  const handleStarPress = async (s: number) => {
    setStars(s);
    await Haptics.selectionAsync();
  };

  const handleDismiss = async () => {
    await markFeedbackDismissed();
    onClose();
  };

  const handleSubmit = async () => {
    if (stars === 0 || appointmentId == null) return;

    setSubmitting(true);
    try {
      const payload: Parameters<typeof onSubmit>[0] = {
        appointmentId,
        serviceRating: stars,
        source: 'IN_APP_MODAL',
        reviewText: reviewText.trim() || undefined,
      };
      if (professionalName) {
        payload.professionalRating = stars;
      }

      await onSubmit(payload);
      await Haptics.notificationAsync(Haptics.NotificationFeedbackType.Success);

      if (stars >= 4) {
        setStep('high_cta');
      } else {
        setStep('low_thanks');
      }
    } catch {
      // Error manejado por el padre via onSubmit
    } finally {
      setSubmitting(false);
    }
  };

  const handleOpenStore = async () => {
    if (!storeUrl) return;
    try {
      await Linking.openURL(storeUrl);
    } catch {
      // Silencioso
    }
  };

  const handleShareWhatsApp = async () => {
    const businessName = 'este lugar'; // El tenant puede pasar esto como prop en el futuro
    const message = `Te recomiendo ${businessName} — reservá tu turno en VINDA`;
    try {
      await Share.share({ message });
    } catch {
      // Silencioso
    }
  };

  const resetAndClose = () => {
    setStep('rating');
    setStars(0);
    setReviewText('');
    onClose();
  };

  // ── Render ────────────────────────────────────────────────────────────────

  const renderRatingStep = () => (
    <>
      <Text style={styles.title}>¿Cómo estuvo tu turno?</Text>
      <Text style={styles.subtitle}>Tu opinión es anónima y ayuda a mejorar el servicio</Text>

      {(professionalName || serviceName) && (
        <View style={styles.infoBox}>
          {professionalName && <Text style={styles.infoText}><Text style={{ fontWeight: '700' }}>{professionalName}</Text></Text>}
          {serviceName && <Text style={styles.infoText}>{serviceName}</Text>}
        </View>
      )}

      {/* Estrellas */}
      <View style={styles.starRow}>
        {[1, 2, 3, 4, 5].map((s) => (
          <TouchableOpacity
            key={s}
            onPress={() => handleStarPress(s)}
            activeOpacity={0.7}
            accessibilityLabel={`Calificar ${s} ${s === 1 ? 'estrella' : 'estrellas'}: ${getStarLabel(s)}`}
            accessibilityRole="button"
          >
            <Text style={[styles.star, { opacity: stars >= s ? 1 : 0.3 }]}></Text>
          </TouchableOpacity>
        ))}
      </View>

      {stars > 0 && (
        <Text style={styles.starLabel}>{getStarLabel(stars)}</Text>
      )}

      {/* Comentario opcional para calificaciones bajas */}
      {stars > 0 && stars <= 3 && (
        <View style={{ marginBottom: 16 }}>
          <Text style={styles.label}>
            ¿Qué podría mejorar? <Text style={{ fontWeight: '400', color: '#9ca3af' }}>(opcional)</Text>
          </Text>
          <TextInput
            value={reviewText}
            onChangeText={setReviewText}
            multiline
            numberOfLines={3}
            maxLength={500}
            placeholder="Contanos qué pasó..."
            style={styles.textarea}
          />
        </View>
      )}

      <TouchableOpacity
        onPress={handleSubmit}
        disabled={submitting || stars === 0}
        style={[styles.primaryBtn, (submitting || stars === 0) && { opacity: 0.5 }]}
        accessibilityLabel="Enviar calificación"
        accessibilityRole="button"
      >
        <Text style={styles.primaryBtnText}>{submitting ? 'Enviando...' : 'Enviar'}</Text>
      </TouchableOpacity>
    </>
  );

  const renderHighCta = () => (
    <>
      <Text style={{ fontSize: 48, textAlign: 'center', marginBottom: 12 }}></Text>
      <Text style={styles.title}>¡Gracias por tu calificación!</Text>
      <Text style={styles.subtitle}>
        ¿Te animás a compartir tu experiencia? Ayuda a que más personas descubran este lugar.
      </Text>

      <View style={styles.infoBox}>
        <Text style={[styles.infoText, { marginBottom: 6, color: '#6b7280' }]}>Podés usar este texto:</Text>
        <Text style={[styles.infoText, { lineHeight: 20 }]}>{getPrefilledReview()}</Text>
      </View>

      {storeUrl && (
        <TouchableOpacity
          onPress={handleOpenStore}
          style={styles.primaryBtn}
          accessibilityLabel={Platform.OS === 'ios' ? 'Dejar reseña en App Store' : 'Dejar reseña en Play Store'}
          accessibilityRole="button"
        >
          <Text style={styles.primaryBtnText}>
            {Platform.OS === 'ios' ? 'Dejar reseña en App Store' : 'Dejar reseña en Play Store'}
          </Text>
        </TouchableOpacity>
      )}

      <TouchableOpacity
        onPress={handleShareWhatsApp}
        style={[styles.secondaryBtn, { marginTop: 10 }]}
        accessibilityLabel="Compartir por WhatsApp"
        accessibilityRole="button"
      >
        <Text style={[styles.secondaryBtnText, { color: '#25D366' }]}>Compartir por WhatsApp</Text>
      </TouchableOpacity>

      <TouchableOpacity
        onPress={resetAndClose}
        style={styles.ghostBtn}
        accessibilityLabel="Cerrar modal de feedback"
        accessibilityRole="button"
      >
        <Text style={styles.ghostBtnText}>Cerrar</Text>
      </TouchableOpacity>
    </>
  );

  const renderLowThanks = () => (
    <>
      <Text style={{ fontSize: 48, textAlign: 'center', marginBottom: 12 }}></Text>
      <Text style={styles.title}>Gracias por tu feedback</Text>
      <Text style={styles.subtitle}>
        Lo compartimos con el negocio para que puedan mejorar. Tu opinión hace la diferencia.
      </Text>
      <TouchableOpacity
        onPress={resetAndClose}
        style={styles.primaryBtn}
        accessibilityLabel="Cerrar modal de feedback"
        accessibilityRole="button"
      >
        <Text style={styles.primaryBtnText}>Cerrar</Text>
      </TouchableOpacity>
    </>
  );

  return (
    <Modal
      visible={visible}
      transparent
      animationType="fade"
      onRequestClose={handleDismiss}
    >
      <View style={styles.overlay}>
        <ScrollView
          contentContainerStyle={styles.modalContainer}
          keyboardShouldPersistTaps="handled"
        >
          {step === 'rating' && (
            <TouchableOpacity
              style={styles.closeBtn}
              onPress={handleDismiss}
              hitSlop={{ top: 10, right: 10, bottom: 10, left: 10 }}
              accessibilityLabel="Cerrar modal y recordar en 7 días"
              accessibilityRole="button"
            >
              <Text style={styles.closeBtnText}>×</Text>
            </TouchableOpacity>
          )}

          {step === 'rating' && renderRatingStep()}
          {step === 'high_cta' && renderHighCta()}
          {step === 'low_thanks' && renderLowThanks()}
        </ScrollView>
      </View>
    </Modal>
  );
};

// ── Styles ──────────────────────────────────────────────────────────────────

const styles = StyleSheet.create({
  overlay: {
    flex: 1,
    backgroundColor: 'rgba(0,0,0,0.55)',
    justifyContent: 'center',
    alignItems: 'center',
    padding: 16,
  },
  modalContainer: {
    backgroundColor: '#fff',
    borderRadius: 20,
    padding: 28,
    width: '100%',
    maxWidth: 400,
    position: 'relative',
  },
  closeBtn: {
    position: 'absolute',
    top: 12,
    right: 16,
    zIndex: 10,
  },
  closeBtnText: {
    fontSize: 26,
    color: '#9ca3af',
    lineHeight: 28,
  },
  title: {
    fontSize: 20,
    fontWeight: '700',
    color: '#111',
    textAlign: 'center',
    marginBottom: 6,
  },
  subtitle: {
    fontSize: 14,
    color: '#6b7280',
    textAlign: 'center',
    lineHeight: 20,
    marginBottom: 16,
  },
  infoBox: {
    backgroundColor: '#f9fafb',
    borderRadius: 10,
    padding: 12,
    marginBottom: 16,
  },
  infoText: {
    fontSize: 13,
    color: '#374151',
  },
  starRow: {
    flexDirection: 'row',
    justifyContent: 'center',
    gap: 8,
    marginBottom: 12,
  },
  star: {
    fontSize: 40,
    color: '#f59e0b',
  },
  starLabel: {
    textAlign: 'center',
    fontSize: 14,
    color: '#6b7280',
    marginBottom: 16,
  },
  label: {
    fontSize: 14,
    fontWeight: '600',
    color: '#374151',
    marginBottom: 6,
  },
  textarea: {
    borderWidth: 1,
    borderColor: '#d1d5db',
    borderRadius: 8,
    padding: 10,
    fontSize: 14,
    textAlignVertical: 'top',
    minHeight: 80,
    fontFamily: undefined,
  },
  primaryBtn: {
    backgroundColor: '#0f3a5a',
    borderRadius: 10,
    paddingVertical: 14,
    alignItems: 'center',
    marginBottom: 0,
  },
  primaryBtnText: {
    color: '#fff',
    fontSize: 15,
    fontWeight: '600',
  },
  secondaryBtn: {
    borderWidth: 1.5,
    borderColor: '#d1d5db',
    borderRadius: 10,
    paddingVertical: 12,
    alignItems: 'center',
    backgroundColor: '#f9fafb',
  },
  secondaryBtnText: {
    fontSize: 14,
    fontWeight: '600',
    color: '#374151',
  },
  ghostBtn: {
    paddingVertical: 12,
    alignItems: 'center',
    marginTop: 4,
  },
  ghostBtnText: {
    fontSize: 13,
    color: '#9ca3af',
  },
});

export default FeedbackModal;
