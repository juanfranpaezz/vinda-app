/**
 * Onboarding AI API — client for the AI Business Autopilot.
 * Uses the authenticated httpClient (JWT injected automatically).
 * Separate from vindaAI.js (which uses HMAC for the public booking widget).
 */
import { api } from '../httpClient';

/**
 * Sends a message to the onboarding AI assistant.
 *
 * @param {number} companyId - The owner's company ID (validated server-side against JWT)
 * @param {string} message - The owner's message
 * @param {string|null} sessionId - Session ID from previous response, or null for first message
 * @param {AbortSignal|null} signal - AbortController signal to cancel the request mid-flight.
 *   Passed when the user triggers the 30s timeout escape hatch so the in-flight response
 *   doesn't arrive after the skip message and confuse the conversation state.
 * @returns {Promise<{
 *   response: string,
 *   sessionId: string,
 *   toolsExecuted: Array<{name: string, resultSummary: string}>,
 *   onboardingStatus: {
 *     companyCreated: boolean,
 *     branchCreated: boolean,
 *     serviceCreated: boolean,
 *     professionalAdded: boolean,
 *     scheduleConfigured: boolean,
 *     firstSlotCreated: boolean
 *   },
 *   isComplete: boolean,
 *   publicBookingUrl: string|null
 * }>}
 */
export const sendOnboardingMessage = (companyId, message, sessionId = null, signal = null) => {
  return api.post('/ai/onboarding-chat', {
    companyId,
    message,
    ...(sessionId && { sessionId }),
  }, {
    // signal null-safe: axios ignores undefined signal; only attach when provided
    ...(signal && { signal }),
  });
};

export default { sendOnboardingMessage };
