import { Stack } from 'expo-router';

/**
 * Consumer stack layout — separate from the main (client) tab group.
 * These screens handle the D consumer onboarding flow:
 * register → verify-otp → home / my-businesses / business permissions.
 *
 * Intentionally outside (client) tabs because consumers may be
 * unauthenticated (phone-first registration) or arriving via deep-link.
 */
export default function ConsumerLayout() {
  return (
    <Stack screenOptions={{ headerShown: false }}>
      <Stack.Screen name="register" />
      <Stack.Screen name="verify-otp" />
      <Stack.Screen name="index" />
      <Stack.Screen name="my-businesses" />
      <Stack.Screen name="business/[username]" />
    </Stack>
  );
}
