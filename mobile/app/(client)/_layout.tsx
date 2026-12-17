import { Tabs } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';
import { View, Text, StyleSheet } from 'react-native';
import { colors, typography } from '../../src/theme';
import { CalendarColorProvider } from '../../src/state/CalendarColorContext';
import { OnboardingOverlay } from '../../src/components/client/OnboardingOverlay';
import { useOnboarding } from '../../src/hooks/useOnboarding';
import { useNotificationBadgeContext } from '../../src/state/NotificationBadgeContext';
import { VindaAIFab } from '../../src/components/vindaAI/VindaAIFab';
import { VindaAIContextProvider } from '../../src/state/VindaAIContext';

/** Small dot badge overlaid on a tab icon. Only visible when count > 0. */
function NotificationDot({ count }: { count: number }) {
  if (count <= 0) return null;
  return (
    <View style={dotStyles.badge}>
      <Text style={dotStyles.badgeText}>{count > 99 ? '99+' : count}</Text>
    </View>
  );
}

const dotStyles = StyleSheet.create({
  badge: {
    position: 'absolute',
    top: -4,
    right: -8,
    minWidth: 16,
    height: 16,
    borderRadius: 8,
    backgroundColor: colors.error,
    alignItems: 'center',
    justifyContent: 'center',
    paddingHorizontal: 3,
    // Ensure the badge is on top of the icon
    zIndex: 10,
  },
  badgeText: {
    color: '#fff',
    fontSize: 9,
    fontWeight: '700',
    lineHeight: 12,
  },
});

export default function ClientTabLayout() {
  const { hasSeenOnboarding, markOnboardingDone } = useOnboarding();
  const { unreadCount } = useNotificationBadgeContext();

  return (
    <VindaAIContextProvider>
    <CalendarColorProvider>
    <Tabs
      screenOptions={{
        headerShown: false,
        tabBarActiveTintColor: colors.tabBarActive,
        tabBarInactiveTintColor: colors.tabBarInactive,
        tabBarStyle: {
          backgroundColor: colors.tabBarBackground,
          borderTopColor: colors.borderLight,
          paddingBottom: 4,
          height: 56,
        },
        tabBarLabelStyle: {
          ...typography.tabBar,
        },
      }}
    >
      <Tabs.Screen
        name="(home)"
        options={{
          title: 'Inicio',
          tabBarAccessibilityLabel: 'tab-home',
          tabBarIcon: ({ color, size }) => (
            <View>
              <Ionicons name="home-outline" size={size} color={color} />
              <NotificationDot count={unreadCount} />
            </View>
          ),
        }}
      />
      <Tabs.Screen
        name="(appointments)"
        options={{
          title: 'Turnos',
          tabBarAccessibilityLabel: 'tab-appointments',
          tabBarIcon: ({ color, size }) => (
            <Ionicons name="calendar-outline" size={size} color={color} />
          ),
        }}
      />
      <Tabs.Screen
        name="(search)"
        options={{
          title: 'Buscar',
          tabBarAccessibilityLabel: 'tab-search',
          tabBarIcon: ({ color, size }) => (
            <Ionicons name="search-outline" size={size} color={color} />
          ),
        }}
      />
      <Tabs.Screen
        name="(profile)"
        options={{
          title: 'Perfil',
          tabBarAccessibilityLabel: 'tab-profile',
          tabBarIcon: ({ color, size }) => (
            <Ionicons name="person-outline" size={size} color={color} />
          ),
        }}
      />
      <Tabs.Screen
        name="(friends)"
        options={{
          href: null,
          title: 'Amigos',
        }}
      />
      <Tabs.Screen
        name="(coordination)"
        options={{
          href: null,
          title: 'Coordinacion',
        }}
      />
      {/* F3-11 (2026-05-08): removed vinda-ai Tabs.Screen — file route never existed (orphan).
          VindaAIFab is a stub (returns null). Re-add when AI feature is implemented. */}
    </Tabs>

    {/* VINDA AI floating action button — visible on all client tabs */}
    <VindaAIFab />

    {/* First-time onboarding overlay — shown once after registration */}
    <OnboardingOverlay
      visible={hasSeenOnboarding === false}
      onDone={markOnboardingDone}
    />
    </CalendarColorProvider>
    </VindaAIContextProvider>
  );
}
