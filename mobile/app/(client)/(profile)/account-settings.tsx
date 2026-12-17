import React, { useState, useEffect, useCallback } from 'react';
import {
  View,
  Text,
  StyleSheet,
  ScrollView,
  KeyboardAvoidingView,
  Platform,
  Alert,
  Switch,
} from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useRouter } from 'expo-router';
import { File, Paths } from 'expo-file-system';
import * as Sharing from 'expo-sharing';
import { useAuth } from '../../../src/state/AuthContext';
import { clientAPI } from '../../../src/services/api/clientAPI';
import { accountAPI } from '../../../src/services/api/accountAPI';
import { secureStorage } from '../../../src/services/storage/secureStorage';
// WAVE B8 fix M14-05: biometric toggle in settings.
import {
  getBiometricCapabilities,
  isBiometricEnabled,
  setBiometricEnabled,
  enableBiometricGate,
} from '../../../src/services/auth/biometricAuth';
import { Button, Input, Card } from '../../../src/components/ui';
import { colors, typography, spacing, borderRadius } from '../../../src/theme';

export default function AccountSettingsScreen() {
  const router = useRouter();
  const { user, logout } = useAuth();

  // Change email
  const [newEmail, setNewEmail] = useState('');
  const [emailPw, setEmailPw] = useState('');
  const [emailBusy, setEmailBusy] = useState(false);

  // Change password
  const [currentPw, setCurrentPw] = useState('');
  const [newPw, setNewPw] = useState('');
  const [newPw2, setNewPw2] = useState('');
  const [pwBusy, setPwBusy] = useState(false);

  // Deactivate
  const [deactivatePw, setDeactivatePw] = useState('');
  const [deactivateBusy, setDeactivateBusy] = useState(false);

  // WAVE-B7 fix CAT08-02 (audit 2026-04-25): export-my-data state
  const [exportBusy, setExportBusy] = useState(false);
  const [exportError, setExportError] = useState('');

  // WAVE-B7 fix CAT08-03 (audit 2026-04-25): account deletion + 30d grace state
  const [deletionBusy, setDeletionBusy] = useState(false);
  const [scheduledDeleteAt, setScheduledDeleteAt] = useState<string | null>(null);
  const [deletionError, setDeletionError] = useState('');

  // WAVE B8 fix M14-05: biometric toggle state. `null` while loading (avoids
  // flicker between "off" and the persisted value on first render).
  const [biometricAvailable, setBiometricAvailable] = useState(false);
  const [biometricEnabled, setBiometricEnabledState] = useState<boolean | null>(null);
  const [biometricBusy, setBiometricBusy] = useState(false);
  const [biometricError, setBiometricError] = useState('');

  useEffect(() => {
    let mounted = true;
    secureStorage
      .getAccountDeleteScheduledAt()
      .then((iso) => {
        if (mounted) setScheduledDeleteAt(iso);
      })
      .catch(() => {
        // SecureStore read failures are non-critical — UI degrades to "no banner"
      });
    // WAVE B8 fix M14-05: load biometric availability + persisted toggle.
    Promise.all([getBiometricCapabilities(), isBiometricEnabled()])
      .then(([caps, enabled]) => {
        if (!mounted) return;
        setBiometricAvailable(caps.isAvailable);
        setBiometricEnabledState(enabled);
      })
      .catch(() => {
        // Hide section on capability-check failure rather than show a broken toggle.
        if (mounted) {
          setBiometricAvailable(false);
          setBiometricEnabledState(false);
        }
      });
    return () => {
      mounted = false;
    };
  }, []);

  /**
   * WAVE B8 fix M14-05: handle the biometric-enable flow.
   * Why we don't just toggle SecureStore on switch: enabling without a sanity
   * check could lock user out at next cold-start if the OS biometric prompt
   * fails for any reason. enableBiometricGate prompts NOW so user verifies live.
   */
  const handleToggleBiometric = useCallback(async (next: boolean) => {
    setBiometricError('');
    setBiometricBusy(true);
    try {
      if (next) {
        const result = await enableBiometricGate();
        if (!result.ok) {
          setBiometricError(result.reason ?? 'No pudimos activar el desbloqueo biométrico.');
          // Switch reverts visually because state stays `false`
        } else {
          setBiometricEnabledState(true);
        }
      } else {
        await setBiometricEnabled(false);
        setBiometricEnabledState(false);
      }
    } catch {
      setBiometricError('Error inesperado. Intentá de nuevo.');
    } finally {
      setBiometricBusy(false);
    }
  }, []);

  const handleChangeEmail = async () => {
    const trimmed = newEmail.trim();
    if (!trimmed || !emailPw) {
      Alert.alert('Error', 'Completá todos los campos.');
      return;
    }
    setEmailBusy(true);
    try {
      await clientAPI.changeAccountEmail({ currentPassword: emailPw, newEmail: trimmed });
      Alert.alert('Listo', 'Correo actualizado.');
      setNewEmail('');
      setEmailPw('');
    } catch (err: any) {
      const msg = err?.response?.data?.message || 'No se pudo actualizar el correo.';
      Alert.alert('Error', msg);
    } finally {
      setEmailBusy(false);
    }
  };

  const handleChangePassword = async () => {
    if (!currentPw || !newPw || !newPw2) {
      Alert.alert('Error', 'Completá todos los campos.');
      return;
    }
    if (newPw !== newPw2) {
      Alert.alert('Error', 'Las contraseñas no coinciden.');
      return;
    }
    if (newPw.length < 8) {
      Alert.alert('Error', 'La nueva contraseña debe tener al menos 8 caracteres.');
      return;
    }
    setPwBusy(true);
    try {
      await clientAPI.changeAccountPassword({
        currentPassword: currentPw,
        newPassword: newPw,
        newPasswordConfirmation: newPw2,
      });
      Alert.alert('Listo', 'Contraseña actualizada.');
      setCurrentPw('');
      setNewPw('');
      setNewPw2('');
    } catch (err: any) {
      const msg = err?.response?.data?.message || 'No se pudo actualizar la contraseña.';
      Alert.alert('Error', msg);
    } finally {
      setPwBusy(false);
    }
  };

  const handleDeactivate = () => {
    Alert.alert(
      'Desactivar cuenta',
      'Esta acción desactivará tu cuenta. ¿Estás seguro?',
      [
        { text: 'Cancelar', style: 'cancel' },
        {
          text: 'Desactivar',
          style: 'destructive',
          onPress: async () => {
            if (!deactivatePw) {
              Alert.alert('Error', 'Ingresá tu contraseña para confirmar.');
              return;
            }
            setDeactivateBusy(true);
            try {
              await clientAPI.deactivateAccount({ currentPassword: deactivatePw });
              Alert.alert('Cuenta desactivada', 'Tu cuenta ha sido desactivada.');
              logout();
            } catch (err: any) {
              const msg = err?.response?.data?.message || 'No se pudo desactivar la cuenta.';
              Alert.alert('Error', msg);
            } finally {
              setDeactivateBusy(false);
            }
          },
        },
      ]
    );
  };

  // WAVE-B7 fix CAT08-02 (audit 2026-04-25):
  // Ley 25.326 Art 14 — exportar todos los datos personales como JSON descargable.
  const handleExportData = useCallback(async () => {
    setExportBusy(true);
    setExportError('');
    try {
      const data = await accountAPI.exportMyData();
      const isoDate = (data.exportedAt ?? new Date().toISOString()).slice(0, 10);
      const filename = `vinda-mis-datos-${isoDate}.json`;
      const json = JSON.stringify(data, null, 2);

      // expo-file-system v55 nueva API: Paths.document + new File(...).
      // create({ overwrite: true }) reemplaza el archivo si ya existe (export anterior del mismo día).
      const file = new File(Paths.document, filename);
      file.create({ overwrite: true });
      file.write(json);
      const fileUri = file.uri;

      const canShare = await Sharing.isAvailableAsync();
      if (canShare) {
        await Sharing.shareAsync(fileUri, {
          mimeType: 'application/json',
          dialogTitle: 'Tus datos VINDA',
          UTI: 'public.json',
        });
      } else {
        Alert.alert(
          'Datos exportados',
          `Archivo guardado en:\n${fileUri}\n\nTu dispositivo no tiene una app para compartirlo.`
        );
      }
    } catch (err: any) {
      const msg =
        err?.response?.data?.message ||
        err?.message ||
        'No pudimos exportar tus datos. Intentá de nuevo.';
      setExportError(msg);
    } finally {
      setExportBusy(false);
    }
  }, []);

  // WAVE-B7 fix CAT08-03 (audit 2026-04-25):
  // Ley 25.326 Art 16 — solicitar eliminación de cuenta con 30 días de gracia.
  const handleRequestDeletion = useCallback(() => {
    Alert.alert(
      'Eliminar mi cuenta',
      'Tu cuenta se eliminará en 30 días. Durante ese tiempo podés cancelar el pedido y recuperar todo. Después de 30 días, la eliminación es definitiva.\n\n¿Querés continuar?',
      [
        { text: 'No, mantener cuenta', style: 'cancel' },
        {
          text: 'Sí, programar eliminación',
          style: 'destructive',
          onPress: async () => {
            setDeletionBusy(true);
            setDeletionError('');
            try {
              const res = await accountAPI.requestAccountDeletion();
              setScheduledDeleteAt(res.scheduledDeleteAt);
              await secureStorage.setAccountDeleteScheduledAt(res.scheduledDeleteAt);
            } catch (err: any) {
              const msg =
                err?.response?.data?.message ||
                err?.message ||
                'No pudimos programar la eliminación. Intentá de nuevo.';
              setDeletionError(msg);
            } finally {
              setDeletionBusy(false);
            }
          },
        },
      ]
    );
  }, []);

  const handleCancelDeletion = useCallback(async () => {
    setDeletionBusy(true);
    setDeletionError('');
    try {
      await accountAPI.cancelAccountDeletion();
      setScheduledDeleteAt(null);
      await secureStorage.clearAccountDeleteScheduledAt();
      Alert.alert('Listo', 'Cancelaste el pedido de eliminación. Tu cuenta queda activa.');
    } catch (err: any) {
      const msg =
        err?.response?.data?.message ||
        err?.message ||
        'No pudimos cancelar el pedido. Intentá de nuevo.';
      setDeletionError(msg);
    } finally {
      setDeletionBusy(false);
    }
  }, []);

  function formatScheduled(iso: string | null): string {
    if (!iso) return '';
    try {
      const d = new Date(iso);
      return d.toLocaleDateString('es-AR', {
        day: '2-digit',
        month: 'long',
        year: 'numeric',
      });
    } catch {
      return iso;
    }
  }

  return (
    <SafeAreaView style={styles.safe}>
      <KeyboardAvoidingView
        behavior={Platform.OS === 'ios' ? 'padding' : 'height'}
        style={styles.flex}
      >
        <ScrollView contentContainerStyle={styles.scroll} keyboardShouldPersistTaps="handled">
          <Text style={styles.title}>Configuración de cuenta</Text>

          {/* WAVE-B7 fix CAT08-03: pending-deletion banner — Art 16 transparency */}
          {scheduledDeleteAt && (
            <View
              style={styles.deletionBanner}
              accessible
              accessibilityLabel={`Tu cuenta se eliminará el ${formatScheduled(scheduledDeleteAt)}. Podés cancelar este pedido.`}
            >
              <Text style={styles.deletionBannerTitle}>Eliminación programada</Text>
              <Text style={styles.deletionBannerBody}>
                Tu cuenta se eliminará el{' '}
                <Text style={styles.deletionBannerStrong}>{formatScheduled(scheduledDeleteAt)}</Text>
                . Hasta esa fecha podés cancelar el pedido.
              </Text>
              {deletionError !== '' && (
                <Text style={styles.deletionInlineError}>{deletionError}</Text>
              )}
              <Button
                title="Cancelar pedido de eliminación"
                onPress={handleCancelDeletion}
                loading={deletionBusy}
                disabled={deletionBusy}
                variant="primary"
                fullWidth
                style={styles.actionButton}
                testID="account-cancel-deletion-btn"
                accessibilityLabel="Cancelar pedido de eliminación de cuenta"
              />
            </View>
          )}

          {/* Change email */}
          <Card style={styles.section}>
            <Text style={styles.sectionTitle}>Cambiar correo</Text>
            <Text style={styles.currentValue}>Actual: {user?.email}</Text>
            <Input
              label="Nuevo correo"
              value={newEmail}
              onChangeText={setNewEmail}
              placeholder="nuevo@email.com"
              keyboardType="email-address"
              autoCapitalize="none"
            />
            <Input
              label="Contraseña actual"
              value={emailPw}
              onChangeText={setEmailPw}
              placeholder="Tu contraseña"
              secureTextEntry
            />
            <Button
              title="Actualizar correo"
              onPress={handleChangeEmail}
              loading={emailBusy}
              disabled={emailBusy}
              fullWidth
              style={styles.actionButton}
            />
          </Card>

          {/* Change password */}
          <Card style={styles.section}>
            <Text style={styles.sectionTitle}>Cambiar contraseña</Text>
            <Input
              label="Contraseña actual"
              value={currentPw}
              onChangeText={setCurrentPw}
              placeholder="Contraseña actual"
              secureTextEntry
            />
            <Input
              label="Nueva contraseña"
              value={newPw}
              onChangeText={setNewPw}
              placeholder="Mínimo 8 caracteres"
              secureTextEntry
            />
            <Input
              label="Repetir nueva contraseña"
              value={newPw2}
              onChangeText={setNewPw2}
              placeholder="Repetir"
              secureTextEntry
            />
            <Button
              title="Actualizar contraseña"
              onPress={handleChangePassword}
              loading={pwBusy}
              disabled={pwBusy}
              fullWidth
              style={styles.actionButton}
            />
          </Card>

          {/* WAVE B8 fix M14-05: biometric unlock toggle. Hidden when device lacks
              hardware/enrollment so we don't tease an unreachable feature. */}
          {biometricAvailable && biometricEnabled !== null && (
            <Card style={styles.section}>
              <Text style={styles.sectionTitle}>Seguridad</Text>
              <View style={styles.biometricRow}>
                <View style={styles.biometricCopy}>
                  <Text style={styles.biometricLabel}>Desbloqueo biométrico</Text>
                  <Text style={styles.helpText}>
                    Pediremos Face ID, Touch ID o tu huella cada vez que abras VINDA. Si el
                    desbloqueo falla, podrás iniciar sesión con tu contraseña.
                  </Text>
                </View>
                <Switch
                  value={biometricEnabled === true}
                  onValueChange={handleToggleBiometric}
                  disabled={biometricBusy}
                  // 44pt touch target is met by Switch component natively (~50pt)
                  accessibilityLabel={
                    biometricEnabled
                      ? 'Desactivar desbloqueo biométrico'
                      : 'Activar desbloqueo biométrico'
                  }
                  accessibilityRole="switch"
                  testID="biometric-toggle"
                />
              </View>
              {biometricError !== '' && (
                <Text style={styles.inlineError} testID="biometric-error">
                  {biometricError}
                </Text>
              )}
            </Card>
          )}

          {/* WAVE-B7 fix CAT08-02 (audit 2026-04-25): export my data — Ley 25.326 Art 14 */}
          <Card style={styles.section}>
            <Text style={styles.sectionTitle}>Mis datos</Text>
            <Text style={styles.helpText}>
              Descargá un archivo con todos tus datos personales: perfil, turnos, consentimientos
              y roles. Tenés derecho a esto por la Ley 25.326 (Art. 14).
            </Text>
            {exportError !== '' && (
              <Text style={styles.inlineError} testID="account-export-error">
                {exportError}
              </Text>
            )}
            <Button
              title="Exportar mis datos"
              onPress={handleExportData}
              loading={exportBusy}
              disabled={exportBusy}
              variant="outline"
              fullWidth
              style={styles.actionButton}
              testID="account-export-btn"
              accessibilityLabel="Exportar mis datos personales en formato JSON"
            />
          </Card>

          {/* Deactivate account */}
          <Card style={[styles.section, styles.dangerSection]}>
            <Text style={styles.sectionTitle}>Desactivar cuenta</Text>
            <Text style={styles.dangerText}>
              Tu cuenta será desactivada. Podrás contactarnos para reactivarla.
            </Text>
            <Input
              label="Contraseña"
              value={deactivatePw}
              onChangeText={setDeactivatePw}
              placeholder="Confirmá tu contraseña"
              secureTextEntry
            />
            <Button
              title="Desactivar mi cuenta"
              onPress={handleDeactivate}
              loading={deactivateBusy}
              disabled={deactivateBusy}
              variant="outline"
              fullWidth
              style={styles.actionButton}
            />
          </Card>

          {/* WAVE-B7 fix CAT08-03 (audit 2026-04-25): request account deletion — Ley 25.326 Art 16 */}
          {!scheduledDeleteAt && (
            <Card style={[styles.section, styles.dangerSection]}>
              <Text style={styles.sectionTitle}>Eliminar mi cuenta</Text>
              <Text style={styles.dangerText}>
                Tu cuenta se eliminará en 30 días. Durante ese tiempo podés cancelar el pedido. Si
                no lo cancelás, todos tus datos se borran de forma definitiva. Tenés este derecho
                por la Ley 25.326 (Art. 16).
              </Text>
              {deletionError !== '' && (
                <Text style={styles.inlineError} testID="account-deletion-error">
                  {deletionError}
                </Text>
              )}
              <Button
                title="Eliminar mi cuenta"
                onPress={handleRequestDeletion}
                loading={deletionBusy}
                disabled={deletionBusy}
                variant="danger"
                fullWidth
                style={styles.actionButton}
                testID="account-request-deletion-btn"
                accessibilityLabel="Eliminar mi cuenta — programa la eliminación con 30 días de gracia"
              />
            </Card>
          )}

          <Button title="Volver" onPress={() => router.back()} variant="ghost" fullWidth />
        </ScrollView>
      </KeyboardAvoidingView>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: {
    flex: 1,
    backgroundColor: colors.background,
  },
  flex: {
    flex: 1,
  },
  scroll: {
    padding: spacing.xl,
    paddingBottom: spacing.xxl,
  },
  title: {
    ...typography.h2,
    color: colors.text,
    marginBottom: spacing.xl,
  },
  section: {
    marginBottom: spacing.lg,
    padding: spacing.lg,
  },
  sectionTitle: {
    ...typography.subtitle,
    color: colors.text,
    marginBottom: spacing.sm,
  },
  currentValue: {
    ...typography.bodySmall,
    color: colors.textSecondary,
    marginBottom: spacing.md,
  },
  actionButton: {
    marginTop: spacing.sm,
  },
  dangerSection: {
    borderColor: colors.error,
    borderWidth: 1,
  },
  dangerText: {
    ...typography.bodySmall,
    color: colors.error,
    marginBottom: spacing.md,
  },
  helpText: {
    ...typography.bodySmall,
    color: colors.textSecondary,
    marginBottom: spacing.md,
  },
  // WAVE B8 fix M14-05: biometric row layout — copy on the left, switch on the right.
  biometricRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: spacing.md,
  },
  biometricCopy: {
    flex: 1,
  },
  biometricLabel: {
    ...typography.body,
    color: colors.text,
    marginBottom: spacing.xs,
  },
  inlineError: {
    ...typography.bodySmall,
    color: colors.error,
    marginBottom: spacing.sm,
  },
  deletionBanner: {
    backgroundColor: colors.warningLight,
    borderRadius: borderRadius.lg,
    borderWidth: 1,
    borderColor: colors.warning,
    padding: spacing.lg,
    marginBottom: spacing.xl,
  },
  deletionBannerTitle: {
    ...typography.subtitle,
    color: colors.text,
    marginBottom: spacing.xs,
  },
  deletionBannerBody: {
    ...typography.bodySmall,
    color: colors.text,
    marginBottom: spacing.md,
  },
  deletionBannerStrong: {
    fontWeight: '700',
    color: colors.text,
  },
  deletionInlineError: {
    ...typography.bodySmall,
    color: colors.error,
    marginBottom: spacing.sm,
  },
});
