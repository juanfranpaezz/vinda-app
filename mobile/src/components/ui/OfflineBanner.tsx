import React from 'react';
import { View, Text, StyleSheet } from 'react-native';
import { colors } from '../../theme';

/**
 * Inline banner displayed at the top of the screen when the device has no
 * internet connection.  Wire this into the root layout so it appears globally.
 *
 * Usage:
 * ```tsx
 * const { isConnected } = useNetworkStatus();
 * {!isConnected && <OfflineBanner />}
 * ```
 */
export function OfflineBanner() {
  return (
    <View style={styles.container}>
      <Text style={styles.text}>
        Sin conexión — los datos pueden no estar actualizados
      </Text>
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    backgroundColor: colors.warning,
    paddingVertical: 8,
    paddingHorizontal: 16,
    alignItems: 'center',
    justifyContent: 'center',
  },
  text: {
    color: '#FFFFFF',
    fontSize: 13,
    fontWeight: '600',
    textAlign: 'center',
  },
});
