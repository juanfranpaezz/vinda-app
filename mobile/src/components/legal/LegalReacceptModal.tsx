import React, { useState } from 'react';
import {
  Modal,
  View,
  Text,
  TouchableOpacity,
  StyleSheet,
  ScrollView,
  Linking,
  BackHandler,
} from 'react-native';
import * as Haptics from 'expo-haptics';
import { authAPI } from '../../services/api/authAPI';
import { CURRENT_TOS_VERSION, CURRENT_PRIVACY_VERSION } from '../../utils/constants';

/**
 * OR-07 Ley 25.326 Art 5.2 — blocking modal for legal re-acceptance.
 *
 * Shown when the backend returns 412 LEGAL_REACCEPT_REQUIRED:
 *   1. Legacy users (null acceptedTosVersion) logging in after OR-07 deploy.
 *   2. Existing users when ToS / PP version is bumped.
 *
 * This modal is intentionally non-dismissible: the user cannot proceed to use
 * VINDA until they accept the current documents. Android hardware back button
 * is also blocked while the modal is visible.
 *
 * After successful POST /api/auth/accept-legal, onAccepted() is called so
 * the httpClient interceptor can retry the original blocked request.
 *
 * [UX-LOCK] Non-dismissible by design — legal compliance requirement (OR-07).
 * Removing the blocking behavior requires explicit CEO approval.
 */

interface LegalReacceptModalProps {
  visible: boolean;
  onAccepted: () => void;
}

const LegalReacceptModal: React.FC<LegalReacceptModalProps> = ({ visible, onAccepted }) => {
  const [accepted, setAccepted] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  // Block Android hardware back button while modal is visible
  React.useEffect(() => {
    if (!visible) return;
    const sub = BackHandler.addEventListener('hardwareBackPress', () => true); // true = consumed
    return () => sub.remove();
  }, [visible]);

  const handleCheckboxToggle = async () => {
    const next = !accepted;
    setAccepted(next);
    await Haptics.selectionAsync();
  };

  const handleAccept = async () => {
    if (!accepted || loading) return;

    setLoading(true);
    setError('');
    try {
      // tosVersion / privacyVersion must match TosAcceptanceFilter.CURRENT_* (backend).
      // Backend IGNORES client-supplied versions and always pins to its own constants
      // (R-phase MEDIUM-1 2026-04-24 fix). We still send them for API contract compliance.
      await authAPI.acceptLegal(CURRENT_TOS_VERSION, CURRENT_PRIVACY_VERSION);
      await Haptics.notificationAsync(Haptics.NotificationFeedbackType.Success);
      // Reset state before calling onAccepted so if modal re-appears it's clean
      setAccepted(false);
      setError('');
      onAccepted();
    } catch (err: unknown) {
      const apiErr = err as { response?: { data?: { message?: string } }; message?: string };
      setError(
        apiErr?.response?.data?.message ||
        apiErr?.message ||
        'No se pudo guardar tu aceptación. Intentá nuevamente.',
      );
    } finally {
      setLoading(false);
    }
  };

  const openTerms = async () => {
    await Linking.openURL('https://vinda.app/terms');
  };

  const openPrivacy = async () => {
    await Linking.openURL('https://vinda.app/privacy');
  };

  return (
    <Modal
      visible={visible}
      transparent
      animationType="fade"
      // onRequestClose intentionally does nothing — modal is non-dismissible (OR-07)
      onRequestClose={() => {}}
    >
      <View style={styles.overlay}>
        <ScrollView
          contentContainerStyle={styles.card}
          keyboardShouldPersistTaps="handled"
          showsVerticalScrollIndicator={false}
        >
          {/* Shield icon */}
          <Text style={styles.icon} accessibilityRole="image" accessibilityLabel="Ícono de escudo">
            🛡️
          </Text>

          <Text style={styles.title} accessibilityRole="header">
            Actualización de documentos legales
          </Text>

          <Text style={styles.body}>
            Actualizamos nuestros{' '}
            <Text
              style={styles.link}
              onPress={openTerms}
              accessibilityRole="link"
              accessibilityLabel={`Términos y Condiciones versión ${CURRENT_TOS_VERSION}`}
            >
              Términos y Condiciones (v{CURRENT_TOS_VERSION})
            </Text>
            {' '}y nuestra{' '}
            <Text
              style={styles.link}
              onPress={openPrivacy}
              accessibilityRole="link"
              accessibilityLabel={`Política de Privacidad versión ${CURRENT_PRIVACY_VERSION}`}
            >
              Política de Privacidad (v{CURRENT_PRIVACY_VERSION})
            </Text>
            {'. '}
            Para continuar usando VINDA, necesitamos tu confirmación.
          </Text>

          {/* Checkbox row — min 44pt touch target */}
          <TouchableOpacity
            onPress={handleCheckboxToggle}
            style={styles.checkboxRow}
            activeOpacity={0.7}
            accessibilityRole="checkbox"
            accessibilityState={{ checked: accepted }}
            accessibilityLabel="Acepto los Términos y la Política de Privacidad"
          >
            <View style={[styles.checkbox, accepted && styles.checkboxChecked]}>
              {accepted && <Text style={styles.checkmark}>✓</Text>}
            </View>
            <Text style={styles.checkboxLabel}>
              Leí y acepto los{' '}
              <Text style={styles.link} onPress={openTerms}>
                Términos y Condiciones
              </Text>
              {' '}y la{' '}
              <Text style={styles.link} onPress={openPrivacy}>
                Política de Privacidad
              </Text>
            </Text>
          </TouchableOpacity>

          {error.length > 0 && (
            <Text style={styles.errorText} accessibilityRole="alert">
              {error}
            </Text>
          )}

          {/* Primary action — disabled until checkbox is checked */}
          <TouchableOpacity
            onPress={handleAccept}
            disabled={!accepted || loading}
            style={[styles.primaryBtn, (!accepted || loading) && styles.primaryBtnDisabled]}
            activeOpacity={0.8}
            accessibilityRole="button"
            accessibilityState={{ disabled: !accepted || loading }}
            accessibilityLabel="Confirmar y continuar"
          >
            <Text style={styles.primaryBtnText}>
              {loading ? 'Guardando...' : 'Confirmar y continuar'}
            </Text>
          </TouchableOpacity>

          <Text style={styles.note}>
            Si no aceptás, tu sesión quedará activa pero no podrás usar la plataforma hasta confirmar.
          </Text>
        </ScrollView>
      </View>
    </Modal>
  );
};

const styles = StyleSheet.create({
  overlay: {
    flex: 1,
    backgroundColor: 'rgba(0,0,0,0.60)',
    justifyContent: 'center',
    alignItems: 'center',
    padding: 16,
  },
  card: {
    backgroundColor: '#ffffff',
    borderRadius: 20,
    padding: 28,
    width: '100%',
    maxWidth: 400,
    alignItems: 'center',
  },
  icon: {
    fontSize: 44,
    marginBottom: 12,
  },
  title: {
    fontSize: 20,
    fontWeight: '700',
    color: '#111827',
    textAlign: 'center',
    marginBottom: 12,
  },
  body: {
    fontSize: 14,
    color: '#374151',
    textAlign: 'center',
    lineHeight: 22,
    marginBottom: 20,
  },
  link: {
    color: '#0f3a5a',
    fontWeight: '600',
    textDecorationLine: 'underline',
  },
  checkboxRow: {
    flexDirection: 'row',
    alignItems: 'flex-start',
    marginBottom: 16,
    minHeight: 44, // 44pt minimum touch target (Apple HIG / Material Design)
    width: '100%',
  },
  checkbox: {
    width: 22,
    height: 22,
    borderRadius: 5,
    borderWidth: 2,
    borderColor: '#d1d5db',
    backgroundColor: '#f9fafb',
    marginRight: 10,
    marginTop: 2,
    alignItems: 'center',
    justifyContent: 'center',
  },
  checkboxChecked: {
    backgroundColor: '#0f3a5a',
    borderColor: '#0f3a5a',
  },
  checkmark: {
    color: '#ffffff',
    fontSize: 13,
    fontWeight: '700',
    lineHeight: 16,
  },
  checkboxLabel: {
    flex: 1,
    fontSize: 14,
    color: '#374151',
    lineHeight: 22,
  },
  errorText: {
    fontSize: 13,
    color: '#dc2626',
    textAlign: 'center',
    marginBottom: 12,
    width: '100%',
  },
  primaryBtn: {
    backgroundColor: '#0f3a5a',
    borderRadius: 10,
    paddingVertical: 14,
    paddingHorizontal: 24,
    alignItems: 'center',
    width: '100%',
    minHeight: 48, // 48dp minimum touch target
    marginBottom: 12,
  },
  primaryBtnDisabled: {
    opacity: 0.45,
  },
  primaryBtnText: {
    color: '#ffffff',
    fontSize: 15,
    fontWeight: '600',
  },
  note: {
    fontSize: 12,
    color: '#9ca3af',
    textAlign: 'center',
    lineHeight: 18,
  },
});

export default LegalReacceptModal;
