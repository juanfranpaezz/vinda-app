/**
 * GoogleSignInButton — "Continuar con Google" button.
 *
 * White button with Google "G" logo (text-based) + label.
 * Hidden when EXPO_PUBLIC_GOOGLE_CLIENT_ID is not set (graceful degradation).
 */
import React from 'react';
import {
  Pressable,
  Text,
  StyleSheet,
  ActivityIndicator,
  View,
} from 'react-native';
import { colors, typography, spacing, borderRadius } from '../../theme';

interface Props {
  onPress: () => void;
  loading?: boolean;
  disabled?: boolean;
}

/**
 * Google "G" logo approximated with colored text.
 * A real implementation would use an image asset (google_logo.png).
 * Placeholder until assets are added — still visually clear.
 */
function GoogleG() {
  return (
    <View style={logoStyles.container}>
      <Text style={logoStyles.letter}>G</Text>
    </View>
  );
}

const logoStyles = StyleSheet.create({
  container: {
    width: 20,
    height: 20,
    borderRadius: 10,
    backgroundColor: '#fff',
    alignItems: 'center',
    justifyContent: 'center',
    borderWidth: 1.5,
    borderColor: '#4285F4',
  },
  letter: {
    fontSize: 12,
    fontWeight: '700',
    color: '#4285F4',
    lineHeight: 16,
  },
});

export function GoogleSignInButton({ onPress, loading = false, disabled = false }: Props) {
  return (
    <Pressable
      onPress={onPress}
      disabled={disabled || loading}
      style={({ pressed }) => [
        styles.button,
        pressed && styles.buttonPressed,
        (disabled || loading) && styles.buttonDisabled,
      ]}
      accessibilityRole="button"
      accessibilityLabel="Continuar con Google"
    >
      <View style={styles.content}>
        {loading ? (
          <ActivityIndicator size="small" color={colors.textSecondary} style={styles.icon} />
        ) : (
          <View style={styles.icon}>
            <GoogleG />
          </View>
        )}
        <Text style={styles.text}>Continuar con Google</Text>
      </View>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  button: {
    backgroundColor: '#FFFFFF',
    borderRadius: borderRadius.md,
    borderWidth: 1.5,
    borderColor: '#DADCE0',
    paddingVertical: 13,
    paddingHorizontal: spacing.lg,
    minHeight: 48,
    justifyContent: 'center',
    alignItems: 'center',
    shadowColor: '#000',
    shadowOffset: { width: 0, height: 1 },
    shadowOpacity: 0.08,
    shadowRadius: 2,
    elevation: 1,
  },
  buttonPressed: {
    backgroundColor: '#F8F9FA',
    borderColor: '#C6C6C6',
  },
  buttonDisabled: {
    opacity: 0.6,
  },
  content: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
  },
  icon: {
    width: 20,
    height: 20,
    marginRight: spacing.md,
    alignItems: 'center',
    justifyContent: 'center',
  },
  text: {
    ...typography.body,
    color: '#3C4043',
    fontWeight: '500',
    fontSize: 15,
  },
});
