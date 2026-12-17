/**
 * Browser Notifications API hook.
 *
 * Provides two utilities:
 * - showBrowserNotification(notification) — shows a native browser notification
 *   if permission has already been granted. Silent fallback otherwise.
 * - requestNotificationPermission() — prompts the user for permission.
 *   Should be called from an explicit user interaction (button click), never on load.
 */

const ICON_PATH = '/vinda-icon.png';
const TAG_PREFIX = 'vinda-';

/**
 * Shows a browser notification if permission is 'granted'.
 * Does NOT request permission automatically.
 *
 * @param {{ id: string|number, title: string, message: string, actionUrl?: string }} notification
 */
export const showBrowserNotification = (notification) => {
  if (!('Notification' in window)) return;
  if (Notification.permission !== 'granted') return;

  const { id, title, message, actionUrl } = notification;

  const n = new Notification(title, {
    body: message,
    icon: ICON_PATH,
    tag: `${TAG_PREFIX}${id}`,
  });

  n.onclick = () => {
    window.focus();
    if (actionUrl) {
      window.location.href = actionUrl;
    }
    n.close();
  };
};

/**
 * Requests browser notification permission from the user.
 * Must be called from a user gesture (e.g. button click).
 *
 * @returns {Promise<NotificationPermission>} 'granted' | 'denied' | 'default'
 */
export const requestNotificationPermission = async () => {
  if (!('Notification' in window)) return 'denied';
  const result = await Notification.requestPermission();
  return result;
};
