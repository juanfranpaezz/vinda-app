import { Stack } from 'expo-router';
import { colors } from '../../../src/theme';

export default function CoordinationStackLayout() {
  return (
    <Stack
      screenOptions={{
        headerShown: true,
        headerTintColor: colors.primary,
        headerStyle: { backgroundColor: colors.background },
      }}
    />
  );
}
