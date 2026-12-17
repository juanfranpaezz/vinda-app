import React, { useState, useCallback, useEffect } from 'react';
import {
  View,
  Text,
  StyleSheet,
  FlatList,
  Pressable,
  RefreshControl,
  Linking,
} from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useRouter } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';
import { notificationAPI } from '../../../src/services/api/notificationAPI';
import { useNotificationBadgeContext } from '../../../src/state/NotificationBadgeContext';
import { Button, Card, LoadingSpinner, EmptyState } from '../../../src/components/ui';
import { colors, typography, spacing } from '../../../src/theme';
import { useApiCall } from '../../../src/hooks/useApiCall';
import type { NotificationDTO } from '../../../src/types/api';
import { format } from 'date-fns';
import { es } from 'date-fns/locale/es';
import type { Router } from 'expo-router';

/** actionUrl del backend (p. ej. /client/coordination/5, /client/agenda). */
function navigateFromActionUrl(router: Router, actionUrl: string | undefined | null): boolean {
  if (!actionUrl) return false;
  const path = actionUrl.replace(/^https?:\/\/[^/]+/i, '');

  // Coordination with ID
  const mCoord = path.match(/\/client\/coordination\/(\d+)/);
  if (mCoord) {
    router.push(`/(client)/(coordination)/${mCoord[1]}` as never);
    return true;
  }
  if (path.includes('/client/coordination')) {
    router.push('/(client)/(coordination)' as never);
    return true;
  }

  // Appointments / agenda
  const mAppt = path.match(/\/client\/appointments\/(\d+)/);
  if (mAppt) {
    router.push(`/(client)/(appointments)/${mAppt[1]}` as never);
    return true;
  }
  if (path.includes('/client/agenda') || path.includes('/client/appointments')) {
    router.push('/(client)/(appointments)' as never);
    return true;
  }

  // Credits / packages
  if (path.includes('/client/credits') || path.includes('/client/packages')) {
    router.push('/(client)/(profile)/credits' as never);
    return true;
  }

  // Absences / waitlists
  if (path.includes('/client/waitlist') || path.includes('/client/absences')) {
    router.push('/(client)/(profile)/waitlists' as never);
    return true;
  }

  // Friends / social
  if (path.includes('/client/friends') || path.includes('friends')) {
    router.push('/(client)/(friends)' as never);
    return true;
  }

  // Chat
  if (path.includes('/client/chat') || path.includes('/chat')) {
    router.push('/(client)/(coordination)' as never);
    return true;
  }

  // Profile / settings
  if (path.includes('/client/profile') || path.includes('/client/settings')) {
    router.push('/(client)/(profile)' as never);
    return true;
  }

  // Fixed classes
  if (path.includes('/client/fixed-classes') || path.includes('/client/classes')) {
    router.push('/(client)/(profile)/fixed-classes' as never);
    return true;
  }

  // Search / booking
  if (path.includes('/client/search') || path.includes('/client/booking')) {
    router.push('/(client)/(search)' as never);
    return true;
  }

  return false;
}

export default function NotificationsScreen() {
  const router = useRouter();
  const [notifications, setNotifications] = useState<NotificationDTO[]>([]);
  const [refreshing, setRefreshing] = useState(false);
  const { decrementBadge, clearBadge, refreshBadge } = useNotificationBadgeContext();

  const fetchNotifications = useCallback(
    () => notificationAPI.getNotifications({ page: 0, size: 50 }),
    []
  );
  const { loading, error, refresh } = useApiCall(fetchNotifications);

  const load = useCallback(async () => {
    try {
      const res = await notificationAPI.getNotifications({ page: 0, size: 50 });
      const content = res.content ?? (res as unknown as { content?: NotificationDTO[] }).content ?? [];
      setNotifications(Array.isArray(content) ? content : []);
    } catch {
      setNotifications([]);
    } finally {
      setRefreshing(false);
    }
  }, []);

  useEffect(() => {
    refresh();
    load();
  }, [refresh, load]);

  const onRefresh = useCallback(async () => {
    setRefreshing(true);
    await load();
    refreshBadge();
  }, [load, refreshBadge]);

  const handleMarkAllRead = useCallback(async () => {
    try {
      await notificationAPI.markAllAsRead();
      clearBadge(); // Optimistic: clear tab badge immediately
      load();
    } catch {
      // ignore
    }
  }, [load, clearBadge]);

  const isUnread = (n: NotificationDTO) => n.isRead === false || (n as { read?: boolean }).read === false;

  const handleItemPress = useCallback(
    async (item: NotificationDTO) => {
      if (isUnread(item)) {
        try {
          await notificationAPI.markAsRead(item.id);
          setNotifications((prev) =>
            prev.map((n) => (n.id === item.id ? { ...n, isRead: true, read: true } : n))
          );
          decrementBadge(); // Optimistic: reduce tab badge by 1
        } catch {
          // ignore
        }
      }
      // Friends
      if (item.type === 'FRIEND_REQUEST_RECEIVED' || item.type === 'FRIEND_REQUEST_ACCEPTED') {
        router.push('/(client)/(friends)');
        return;
      }
      // Appointments
      if (
        item.type === 'APPOINTMENT_REMINDER' ||
        item.type === 'APPOINTMENT_CONFIRMED' ||
        item.type === 'APPOINTMENT_CANCELLED' ||
        item.type === 'APPOINTMENT_RESCHEDULED' ||
        item.type === 'APPOINTMENT_CREATED'
      ) {
        router.push('/(client)/(appointments)' as never);
        return;
      }
      // Credits / packages / absences
      if (
        item.type === 'CREDIT_ADDED' ||
        item.type === 'CREDIT_EXPIRING' ||
        item.type === 'PACKAGE_ACTIVATED' ||
        item.type === 'PACKAGE_EXPIRING'
      ) {
        router.push('/(client)/(profile)/credits' as never);
        return;
      }
      // Waitlist / absences
      if (item.type === 'WAITLIST_SLOT_AVAILABLE' || item.type?.startsWith('ABSENCE_')) {
        router.push('/(client)/(profile)/waitlists' as never);
        return;
      }
      // Coordination (before actionUrl fallback)
      if (item.type?.startsWith('COORDINATION_')) {
        router.push('/(client)/(coordination)' as never);
        return;
      }
      // Payments
      if (item.type?.startsWith('PAYMENT_')) {
        router.push('/(client)/(profile)' as never);
        return;
      }
      // Generic actionUrl fallback — covers all other routes
      if (navigateFromActionUrl(router, item.actionUrl)) {
        return;
      }
    },
    [router]
  );

  const formatDate = (dateStr: string) => {
    try {
      return format(new Date(dateStr), "d MMM, HH:mm", { locale: es });
    } catch {
      return dateStr;
    }
  };

  /** N-40: Extract phone from notification data for WA quick action. */
  const extractPhone = (item: NotificationDTO): string | null => {
    const phone = item.data?.phone ?? item.data?.professionalPhone ?? item.data?.clientPhone;
    return typeof phone === 'string' && phone.length > 0 ? phone : null;
  };

  const handleOpenWhatsApp = useCallback((phone: string, name?: string) => {
    const cleanPhone = phone.replace(/\D/g, '');
    const text = name
      ? encodeURIComponent(`Hola ${name}, te escribo desde VINDA.`)
      : encodeURIComponent('Hola, te escribo desde VINDA.');
    Linking.openURL(`https://wa.me/${cleanPhone}?text=${text}`);
  }, []);

  const renderItem = ({ item }: { item: NotificationDTO }) => {
    const phone = extractPhone(item);
    const senderName = typeof item.data?.name === 'string' ? item.data.name : undefined;

    return (
      <Card
        onPress={() => handleItemPress(item)}
        style={[styles.notifCard, !isUnread(item) ? styles.notifRead : undefined]}
      >
        <View style={styles.notifRow}>
          <View style={styles.notifMain}>
            <Text style={styles.notifTitle} numberOfLines={1}>
              {item.title}
            </Text>
            <Text style={styles.notifMessage} numberOfLines={2}>
              {item.message}
            </Text>
            <Text style={styles.notifDate}>{formatDate(item.createdAt)}</Text>
            {/* N-40: WhatsApp quick action — only when phone is available */}
            {phone && (
              <Pressable
                onPress={() => handleOpenWhatsApp(phone, senderName)}
                style={styles.waButton}
                accessibilityRole="button"
                accessibilityLabel="Abrir WhatsApp"
              >
                <Ionicons name="logo-whatsapp" size={14} color={colors.whatsapp} />
                <Text style={styles.waButtonText}>WhatsApp</Text>
              </Pressable>
            )}
          </View>
          {isUnread(item) && <View style={styles.unreadDot} />}
        </View>
      </Card>
    );
  };

  if (loading) {
    return <LoadingSpinner fullScreen message="Cargando notificaciones..." />;
  }

  if (error && notifications.length === 0) {
    return (
      <SafeAreaView style={styles.safe}>
        <View style={styles.header}>
          <Pressable onPress={() => router.back()} style={styles.backBtn}>
            <Ionicons name="arrow-back" size={24} color={colors.text} />
          </Pressable>
          <Text style={styles.title}>Notificaciones</Text>
        </View>
        <EmptyState icon="alert-circle-outline" title="Error al cargar" message={error} />
      </SafeAreaView>
    );
  }

  return (
    <SafeAreaView style={styles.safe}>
      <View style={styles.header}>
        <Pressable onPress={() => router.back()} style={styles.backBtn}>
          <Ionicons name="arrow-back" size={24} color={colors.text} />
        </Pressable>
        <Text style={styles.title}>Notificaciones</Text>
        {notifications.some((n) => isUnread(n)) && (
          <Button
            title="Marcar todas leídas"
            onPress={handleMarkAllRead}
            variant="ghost"
            size="sm"
          />
        )}
      </View>

      {notifications.length === 0 ? (
        <EmptyState
          icon="notifications-outline"
          title="Sin notificaciones"
          message="Cuando tengas novedades aparecerán acá"
        />
      ) : (
        <FlatList
          data={notifications}
          renderItem={renderItem}
          keyExtractor={(item) => String(item.id)}
          contentContainerStyle={styles.list}
          refreshControl={
            <RefreshControl
              refreshing={refreshing}
              onRefresh={onRefresh}
              colors={[colors.primary]}
            />
          }
        />
      )}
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
    marginRight: spacing.md,
    padding: spacing.xs,
  },
  title: {
    ...typography.h2,
    color: colors.text,
    flex: 1,
  },
  list: {
    padding: spacing.xl,
  },
  notifCard: {
    marginBottom: spacing.sm,
  },
  notifRead: {
    opacity: 0.85,
  },
  notifRow: {
    flexDirection: 'row',
    alignItems: 'flex-start',
  },
  notifMain: {
    flex: 1,
  },
  notifTitle: {
    ...typography.subtitle,
    color: colors.text,
  },
  notifMessage: {
    ...typography.bodySmall,
    color: colors.textSecondary,
    marginTop: spacing.xxs,
  },
  notifDate: {
    ...typography.caption,
    color: colors.textTertiary,
    marginTop: spacing.xs,
  },
  unreadDot: {
    width: 8,
    height: 8,
    borderRadius: 4,
    backgroundColor: colors.primary,
    marginLeft: spacing.sm,
    marginTop: 6,
  },
  waButton: {
    flexDirection: 'row',
    alignItems: 'center',
    marginTop: spacing.xs,
    gap: 4,
  },
  waButtonText: {
    ...typography.caption,
    color: colors.whatsapp,
    fontWeight: '600',
  },
});
