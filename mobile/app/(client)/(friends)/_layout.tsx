import { Stack } from 'expo-router';
import { colors } from '../../../src/theme';

export default function FriendsStackLayout() {
  return (
    <Stack
      screenOptions={{
        headerShown: true,
        headerTitle: 'Mis amigos',
        headerTintColor: colors.primary,
        headerStyle: { backgroundColor: colors.background },
      }}
    />
  );
}
