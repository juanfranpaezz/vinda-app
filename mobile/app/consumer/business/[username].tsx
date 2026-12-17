import React, { useState, useCallback, useEffect } from 'react';
import {
  View,
  Text,
  StyleSheet,
  ScrollView,
  Pressable,
  Alert,
} from 'react-native';
import { useRouter, useLocalSearchParams } from 'expo-router';
import { SafeAreaView } from 'react-native-safe-area-context';
import { Ionicons } from '@expo/vector-icons';
import { Button, LoadingSpinner } from '../../../src/components/ui';
import { PermissionToggle } from '../../../src/components/consumer/PermissionToggle';
import {
  getConsumerLinks,
  updateConsumerPermissions,
  revokeConsumerLink,
  getBusinessByUsername,
  grantConsent,
  getConsentHistory,
  type ConsentRecordDTO,
} from '../../../src/services/api/consumerAPI';
import { colors, typography, spacing, borderRadius } from '../../../src/theme';
import type { CompanyConsumerLinkDTO, PermissionProfileDTO } from '../../../src/types/api';

/**
 * Business permission management screen.
 * Accessible via:
 *   - deep-link: vinda://permissions/:username  (new consent flow)
 *   - navigation from my-businesses list        (edit existing link)
 *
 * Two states:
 *   LINKED   — show current toggles + Revocar button
 *   NEW_LINK — show consent request + Activar todo / Personalizar
 *
 * Real data: GET /api/consumer/links (Worker-D) + GET /api/public/businesses/@{username} (Worker-F)
 */
export default function BusinessPermissionsScreen() {
  const router = useRouter();
  const { username } = useLocalSearchParams<{ username: string }>();

  const [link, setLink] = useState<CompanyConsumerLinkDTO | null>(null);
  const [isNewLink, setIsNewLink] = useState(false);
  const [businessName, setBusinessName] = useState('');
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [revoking, setRevoking] = useState(false);
  const [error, setError] = useState('');

  // Local permissions state for optimistic editing
  const [permissions, setPermissions] = useState<PermissionProfileDTO>({
    allowDirectBooking: true,
    allowAIPropose: true,
    allowCancel: true,
    allowReschedule: true,
    allowShareHistory: false, // Default false per Ley 25.326 Art. 6 opt-out
    allowReminderSend: true,
    allowPaymentCollection: false,
  });

  // WAVE-B7 fix CAT08-09 (audit 2026-04-25): consent history (Ley 25.326 Art 14).
  // Lazy-loaded the first time el usuario abre el toggle — evita request inútil
  // si nunca lo abre.
  const [historyOpen, setHistoryOpen] = useState(false);
  const [historyLoading, setHistoryLoading] = useState(false);
  const [historyError, setHistoryError] = useState('');
  const [history, setHistory] = useState<ConsentRecordDTO[]>([]);

  const loadHistory = useCallback(async () => {
    if (!link) return;
    setHistoryLoading(true);
    setHistoryError('');
    try {
      const records = await getConsentHistory(link.id);
      setHistory(records);
    } catch (err: unknown) {
      const msg = err instanceof Error ? err.message : 'No pudimos cargar el historial';
      setHistoryError(msg);
    } finally {
      setHistoryLoading(false);
    }
  }, [link]);

  function handleToggleHistory() {
    const next = !historyOpen;
    setHistoryOpen(next);
    // Lazy-load la primera vez que se abre, sin recargar en cada toggle
    if (next && history.length === 0 && !historyError) {
      loadHistory();
    }
  }

  function formatAction(action: string): string {
    switch (action) {
      case 'GRANT':
        return 'Permiso otorgado';
      case 'REVOKE':
        return 'Permiso revocado';
      case 'MODIFY':
        return 'Permisos actualizados';
      default:
        return action;
    }
  }

  function formatPermissionLabel(key?: string | null): string {
    if (!key) return '';
    const map: Record<string, string> = {
      allowDirectBooking: 'Reservar directamente',
      allowAIPropose: 'Ver horarios disponibles',
      allowCancel: 'Cancelar turnos',
      allowReschedule: 'Reprogramar turnos',
      allowShareHistory: 'Compartir historial',
      allowReminderSend: 'Enviar recordatorios',
      allowPaymentCollection: 'Cobros',
    };
    return map[key] ?? key;
  }

  function formatRecordedAt(iso: string): string {
    try {
      const d = new Date(iso);
      return d.toLocaleString('es-AR', {
        day: '2-digit',
        month: 'short',
        year: 'numeric',
        hour: '2-digit',
        minute: '2-digit',
      });
    } catch {
      return iso;
    }
  }

  const loadData = useCallback(async () => {
    if (!username) return;
    setLoading(true);
    setError('');
    try {
      // First check if this business is already linked
      const allLinks = await getConsumerLinks();
      const existing = allLinks.find(
        (l) => l.companyUsername === username || String(l.companyId) === username
      );

      if (existing) {
        setLink(existing);
        setPermissions({ ...existing.permissions });
        setBusinessName(existing.companyName);
        setIsNewLink(false);
      } else {
        // Business found by username but not yet linked — new consent flow
        const biz = await getBusinessByUsername(username);
        setBusinessName(biz.name);
        setIsNewLink(true);
        if (biz.defaultPermissions) {
          setPermissions((prev) => ({ ...prev, ...biz.defaultPermissions }));
        }
      }
    } catch (err: unknown) {
      const msg = err instanceof Error ? err.message : 'No se pudo cargar el negocio';
      setError(msg);
    } finally {
      setLoading(false);
    }
  }, [username]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  function togglePermission(key: keyof PermissionProfileDTO) {
    setPermissions((prev) => ({ ...prev, [key]: !prev[key] }));
  }

  async function handleSave() {
    if (!link) return;
    setSaving(true);
    setError('');
    try {
      const updated = await updateConsumerPermissions(link.id, permissions);
      setLink(updated);
      setPermissions({ ...updated.permissions });
      router.back();
    } catch (err: unknown) {
      const msg = err instanceof Error ? err.message : 'No se pudo guardar';
      setError(msg);
    } finally {
      setSaving(false);
    }
  }

  async function handleGrantConsent() {
    if (!username) return;
    setSaving(true);
    setError('');
    try {
      // Resolve companyId from username before granting
      const biz = await getBusinessByUsername(username);
      const newLink = await grantConsent(biz.companyId, permissions);
      setLink(newLink);
      setIsNewLink(false);
      router.back();
    } catch (err: unknown) {
      const msg = err instanceof Error ? err.message : 'No se pudo activar el acceso';
      setError(msg);
    } finally {
      setSaving(false);
    }
  }

  function handleRevokeConfirm() {
    // Using Alert here intentionally — revoke is a destructive action that
    // requires explicit confirmation; the Alert provides a system-level modal
    // which is appropriate for high-severity destructive operations.
    Alert.alert(
      'Revocar acceso',
      `¿Querés revocar el acceso de ${businessName}? El asistente VINDA dejará de poder gestionar turnos con este negocio.`,
      [
        { text: 'Cancelar', style: 'cancel' },
        { text: 'Revocar', style: 'destructive', onPress: handleRevoke },
      ]
    );
  }

  async function handleRevoke() {
    if (!link) return;
    setRevoking(true);
    setError('');
    try {
      await revokeConsumerLink(link.id);
      router.replace('/consumer/my-businesses');
    } catch (err: unknown) {
      const msg = err instanceof Error ? err.message : 'No se pudo revocar';
      setError(msg);
    } finally {
      setRevoking(false);
    }
  }

  if (loading) {
    return <LoadingSpinner fullScreen message="Cargando..." />;
  }

  return (
    <SafeAreaView style={styles.safe}>
      {/* Header */}
      <View style={styles.header}>
        <Pressable
          onPress={() => router.back()}
          style={styles.backBtn}
          accessibilityRole="button"
          accessibilityLabel="Volver"
        >
          <Ionicons name="chevron-back" size={24} color={colors.text} />
        </Pressable>
        <Text style={styles.headerTitle} numberOfLines={1}>
          {businessName || '...'}
        </Text>
        <View style={styles.headerSpacer} />
      </View>

      <ScrollView contentContainerStyle={styles.scroll}>
        {/* Context banner — only for new consent (deep-link entry) */}
        {isNewLink && (
          <View style={styles.contextBanner}>
            <Ionicons name="shield-checkmark-outline" size={24} color={colors.primary} />
            <View style={styles.contextBannerText}>
              <Text style={styles.contextBannerTitle}>
                {businessName} quiere que VINDA gestione tus turnos
              </Text>
              <Text style={styles.contextBannerDesc}>
                Elegí qué puede hacer el asistente en tu nombre
              </Text>
            </View>
          </View>
        )}

        {/* Privacy notice — always visible, prominent */}
        <View style={styles.privacyNotice}>
          <Ionicons name="eye-off-outline" size={16} color={colors.info} />
          <Text style={styles.privacyNoticeText}>
            {businessName} NO puede ver tus turnos con otros negocios
          </Text>
        </View>

        {/* Permissions */}
        <View style={styles.section}>
          <Text style={styles.sectionTitle}>El asistente VINDA puede:</Text>

          <PermissionToggle
            label="Ver horarios disponibles"
            description="El asistente puede consultar la agenda de este negocio"
            value={permissions.allowAIPropose}
            onValueChange={() => togglePermission('allowAIPropose')}
          />
          <PermissionToggle
            label="Reservar directamente"
            description="El asistente puede hacer una reserva sin que la confirmes"
            value={permissions.allowDirectBooking}
            onValueChange={() => togglePermission('allowDirectBooking')}
          />
          <PermissionToggle
            label="Cancelar turnos"
            description="El asistente puede cancelar un turno tuyo"
            value={permissions.allowCancel}
            onValueChange={() => togglePermission('allowCancel')}
          />
          <PermissionToggle
            label="Reprogramar turnos"
            description="El asistente puede mover un turno a otro horario"
            value={permissions.allowReschedule}
            onValueChange={() => togglePermission('allowReschedule')}
          />
          <PermissionToggle
            label="Enviar recordatorios"
            description="Recibís avisos antes de cada turno por WhatsApp"
            value={permissions.allowReminderSend}
            onValueChange={() => togglePermission('allowReminderSend')}
          />
          {/* allowShareHistory: default false per Ley 25.326 Art. 6 (sensibles health-adjacent) */}
          <PermissionToggle
            label="Compartir historial de visitas"
            description="El negocio puede ver un resumen de tus visitas anteriores"
            value={permissions.allowShareHistory}
            onValueChange={() => togglePermission('allowShareHistory')}
            isPrivacySensitive
          />
        </View>

        {/* WAVE-B7 fix CAT08-09 (audit 2026-04-25): consent history — Ley 25.326 Art 14 */}
        {!isNewLink && link && (
          <View style={styles.historySection}>
            <Pressable
              onPress={handleToggleHistory}
              style={styles.historyToggle}
              accessibilityRole="button"
              accessibilityLabel={
                historyOpen ? 'Ocultar historial de permisos' : 'Ver historial de permisos'
              }
              testID="consent-history-toggle"
            >
              <Ionicons
                name={historyOpen ? 'chevron-up' : 'chevron-down'}
                size={18}
                color={colors.primary}
              />
              <Text style={styles.historyToggleText}>
                {historyOpen ? 'Ocultar historial' : 'Ver historial de permisos'}
              </Text>
            </Pressable>

            {historyOpen && (
              <View style={styles.historyContent}>
                {historyLoading && (
                  <Text style={styles.historyMeta}>Cargando historial...</Text>
                )}
                {historyError !== '' && (
                  <Text style={styles.historyError}>{historyError}</Text>
                )}
                {!historyLoading && !historyError && history.length === 0 && (
                  <Text style={styles.historyMeta}>Aún no hay registros.</Text>
                )}
                {history.map((rec) => (
                  <View
                    key={rec.id}
                    style={styles.historyRow}
                    testID={`consent-history-row-${rec.id}`}
                  >
                    <Text style={styles.historyAction}>{formatAction(rec.action)}</Text>
                    {rec.permissionType && (
                      <Text style={styles.historyDetail}>
                        {formatPermissionLabel(rec.permissionType)}
                        {rec.newValue !== null && rec.newValue !== undefined
                          ? rec.newValue
                            ? ' · activado'
                            : ' · desactivado'
                          : ''}
                      </Text>
                    )}
                    <Text style={styles.historyDate}>{formatRecordedAt(rec.recordedAt)}</Text>
                  </View>
                ))}
              </View>
            )}
          </View>
        )}

        {/* Inline error */}
        {error !== '' && (
          <View style={styles.errorBanner}>
            <Text style={styles.errorText}>{error}</Text>
          </View>
        )}

        {/* Actions */}
        <View style={styles.actions}>
          {isNewLink ? (
            <>
              <Button
                title="Activar acceso"
                onPress={handleGrantConsent}
                loading={saving}
                fullWidth
              />
              <Pressable
                onPress={() => router.back()}
                style={styles.cancelBtn}
                accessibilityRole="button"
              >
                <Text style={styles.cancelText}>Cancelar</Text>
              </Pressable>
            </>
          ) : (
            <>
              <Button
                title="Guardar cambios"
                onPress={handleSave}
                loading={saving}
                fullWidth
                style={styles.saveBtn}
              />
              <Button
                title="Revocar acceso"
                onPress={handleRevokeConfirm}
                variant="danger"
                loading={revoking}
                fullWidth
              />
            </>
          )}
        </View>
      </ScrollView>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: {
    flex: 1,
    backgroundColor: colors.background,
  },
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    paddingHorizontal: spacing.lg,
    paddingVertical: spacing.md,
    borderBottomWidth: 1,
    borderBottomColor: colors.borderLight,
  },
  backBtn: {
    minWidth: 44,
    minHeight: 44,
    alignItems: 'center',
    justifyContent: 'center',
  },
  headerTitle: {
    ...typography.h3,
    color: colors.text,
    flex: 1,
    textAlign: 'center',
  },
  headerSpacer: {
    width: 44,
  },
  scroll: {
    padding: spacing.xl,
    paddingBottom: spacing.xxxl,
  },
  contextBanner: {
    flexDirection: 'row',
    alignItems: 'flex-start',
    backgroundColor: colors.infoLight,
    borderRadius: borderRadius.lg,
    padding: spacing.lg,
    gap: spacing.md,
    marginBottom: spacing.lg,
  },
  contextBannerText: {
    flex: 1,
  },
  contextBannerTitle: {
    ...typography.subtitle,
    color: colors.text,
    marginBottom: spacing.xs,
  },
  contextBannerDesc: {
    ...typography.bodySmall,
    color: colors.textSecondary,
  },
  privacyNotice: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    backgroundColor: colors.infoLight,
    borderRadius: borderRadius.md,
    paddingVertical: spacing.sm,
    paddingHorizontal: spacing.md,
    marginBottom: spacing.xl,
  },
  privacyNoticeText: {
    ...typography.caption,
    color: colors.info,
    flex: 1,
    fontWeight: '500',
  },
  section: {
    marginBottom: spacing.xl,
  },
  sectionTitle: {
    ...typography.subtitle,
    color: colors.text,
    marginBottom: spacing.md,
  },
  errorBanner: {
    backgroundColor: colors.errorLight,
    paddingVertical: spacing.sm,
    paddingHorizontal: spacing.lg,
    borderRadius: borderRadius.md,
    marginBottom: spacing.lg,
  },
  errorText: {
    ...typography.bodySmall,
    color: colors.error,
    textAlign: 'center',
    fontWeight: '500',
  },
  actions: {
    gap: spacing.md,
  },
  saveBtn: {
    marginBottom: spacing.xs,
  },
  cancelBtn: {
    minHeight: 44,
    alignItems: 'center',
    justifyContent: 'center',
  },
  cancelText: {
    ...typography.bodySmall,
    color: colors.textSecondary,
    fontWeight: '500',
  },
  // WAVE-B7 fix CAT08-09: consent history collapsed-by-default UI
  historySection: {
    marginBottom: spacing.lg,
  },
  historyToggle: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
    minHeight: 44,
    paddingVertical: spacing.sm,
  },
  historyToggleText: {
    ...typography.bodySmall,
    color: colors.primary,
    fontWeight: '600',
  },
  historyContent: {
    marginTop: spacing.sm,
    backgroundColor: colors.backgroundSecondary,
    borderRadius: borderRadius.md,
    padding: spacing.md,
  },
  historyRow: {
    paddingVertical: spacing.sm,
    borderBottomWidth: 1,
    borderBottomColor: colors.borderLight,
  },
  historyAction: {
    ...typography.bodySmall,
    color: colors.text,
    fontWeight: '600',
  },
  historyDetail: {
    ...typography.caption,
    color: colors.textSecondary,
    marginTop: spacing.xxs,
  },
  historyDate: {
    ...typography.caption,
    color: colors.textTertiary,
    marginTop: spacing.xxs,
  },
  historyMeta: {
    ...typography.caption,
    color: colors.textSecondary,
    paddingVertical: spacing.sm,
  },
  historyError: {
    ...typography.caption,
    color: colors.error,
    paddingVertical: spacing.sm,
  },
});
