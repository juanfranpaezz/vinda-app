export const colors = {
  primary: '#0f3a5a',
  primaryLight: '#1a4f7a',
  primaryDark: '#0a2d47',

  secondary: '#00C9A7',
  secondaryLight: '#33D4B9',
  secondaryDark: '#00A88C',

  background: '#FFFFFF',
  backgroundSecondary: '#F5F5F7',
  surface: '#FFFFFF',
  surfaceElevated: '#FAFAFA',

  text: '#1A1A2E',
  textSecondary: '#6B7280',
  textTertiary: '#9CA3AF',
  textInverse: '#FFFFFF',

  border: '#E5E7EB',
  borderLight: '#F3F4F6',
  divider: '#E5E7EB',

  success: '#10B981',
  successLight: '#D1FAE5',
  warning: '#F59E0B',
  warningLight: '#FEF3C7',
  error: '#EF4444',
  errorLight: '#FEE2E2',
  info: '#1a4f73',
  infoLight: '#eef4f8',

  statusConfirmed: '#10B981',
  statusPending: '#F59E0B',
  statusCancelled: '#EF4444',
  statusCompleted: '#6B7280',

  overlay: 'rgba(0, 0, 0, 0.5)',
  shadow: 'rgba(0, 0, 0, 0.08)',

  tabBarActive: '#0f3a5a',
  tabBarInactive: '#9CA3AF',
  tabBarBackground: '#FFFFFF',

  // Third-party brand colors
  rating: '#FFC107',
  whatsapp: '#25D366',
  whatsappLight: '#E8F5E9',
  mercadopago: '#009EE3',
} as const;

export type ColorKey = keyof typeof colors;
