/**
 * VINDA AI Chat — API integration layer.
 * Currently uses a mock that simulates realistic AI responses.
 * Swap with real API calls when backend endpoint is ready.
 *
 * Supports authenticated and unauthenticated users.
 * Unauthenticated users can browse/search but are prompted to register when booking.
 */

const MOCK_DELAY_MIN = 800;
const MOCK_DELAY_MAX = 2000;

const delay = (ms) => new Promise((r) => setTimeout(r, ms));
const randomDelay = () =>
  delay(MOCK_DELAY_MIN + Math.random() * (MOCK_DELAY_MAX - MOCK_DELAY_MIN));

/**
 * Mock conversation state machine.
 * Tracks simple intent keywords and responds accordingly.
 */
const MOCK_RESPONSES = {
  greeting: {
    text: '¡Hola! Soy VINDA, tu asistente virtual de turnos. ¿En qué te puedo ayudar?',
  },
  greeting_unauth: {
    text: '¡Hola! Soy VINDA, tu asistente virtual de turnos. Podés buscar servicios, profesionales y horarios. Si querés reservar, te ayudo a crear tu cuenta en segundos.',
  },
  reservar: {
    text: '¡Genial! Encontré disponibilidad para vos. ¿Te sirve alguno de estos horarios?',
    card: {
      type: 'appointment',
      serviceName: 'Corte de pelo',
      professional: 'María López',
      location: 'Sucursal Centro',
      dateTime: getNextWeekday(),
      price: '$4.500',
    },
  },
  turnos: {
    text: 'Acá van tus próximos turnos:\n\n1. **Corte de pelo** — Mar 15/04 a las 10:00\n2. **Coloración** — Jue 17/04 a las 14:30\n\n¿Querés cancelar o reprogramar alguno?',
  },
  cancelar: {
    text: '¿Cuál turno querés cancelar?\n\n1. Corte de pelo — Mar 15/04 10:00\n2. Coloración — Jue 17/04 14:30\n\nDecime el número o el nombre del servicio.',
  },
  default: {
    text: 'Entendido. Dejame buscar eso para vos...\n\nPor ahora estoy aprendiendo, pero pronto voy a poder ayudarte con reservas, cancelaciones y más. ¿Hay algo más en lo que te pueda ayudar?',
  },
};

// Registration marketing message shown before asking for data
const REGISTRATION_PROMPT = {
  text: '¡Genial elección! Para reservar tu turno necesitás una cuenta VINDA.\nSon solo 30 segundos y te da acceso a:\n\n\u2713 Reservar turnos al instante\n\u2713 Recordatorios automáticos\n\u2713 Historial de tus turnos\n\u2713 Cancelar o reprogramar fácil\n\n¿Querés crear tu cuenta ahora?',
  actionButtons: [
    { id: 'register_yes', label: 'Sí, crear cuenta' },
    { id: 'register_no', label: 'No, gracias' },
  ],
};

const REGISTRATION_CARD_MSG = {
  text: '¡Perfecto! Completá estos datos para crear tu cuenta:',
  registrationCard: true,
};

const REGISTRATION_DECLINED_MSG = {
  text: 'Sin problema. Podés seguir explorando servicios y profesionales. Cuando quieras reservar, avisame y te ayudo a crear tu cuenta.',
};

const REGISTRATION_SUCCESS_MSG = {
  text: '¡Bienvenido/a a VINDA! Tu cuenta fue creada con éxito. Ahora sí, ¡vamos a reservar tu turno!',
};

function getNextWeekday() {
  const d = new Date();
  d.setDate(d.getDate() + ((8 - d.getDay()) % 7 || 7));
  d.setHours(10, 0, 0, 0);
  return d.toISOString();
}

function detectIntent(message) {
  const lower = message.toLowerCase();
  if (/reservar|turno nuevo|agendar|sacar turno|confirmar/.test(lower)) return 'reservar';
  if (/mis turnos|ver turnos|próximos/.test(lower)) return 'turnos';
  if (/cancelar|anular/.test(lower)) return 'cancelar';
  if (/hola|buenas|hey/.test(lower)) return 'greeting';
  return 'default';
}

/**
 * Intents that require authentication to proceed.
 */
const AUTH_REQUIRED_INTENTS = ['reservar', 'turnos', 'cancelar'];

/**
 * Send a message to VINDA AI.
 * @param {string} message - User's message text
 * @param {object} context - Optional context (userId, companyId, isAuthenticated, etc.)
 * @returns {Promise<{id, text, card?, actionButtons?, registrationCard?, sender, timestamp}>}
 */
export async function sendMessage(message, context = {}) {
  // TODO: Replace with real API call:
  // return api.post('/api/ai/chat', { message, ...context });

  await randomDelay();

  const intent = detectIntent(message);
  const isAuthenticated = context.isAuthenticated === true;
  const screenContext = context.screenContext || null;

  // Context-aware cancel: reference the specific appointment
  if (intent === 'cancelar' && screenContext?.appointmentId) {
    return {
      id: `ai-${Date.now()}`,
      text: `Entendido. Voy a cancelar el turno #${screenContext.appointmentId}. Confirmas?`,
      card: null,
      actionButtons: [
        { id: 'confirm_cancel', label: 'Si, cancelar' },
        { id: 'decline_cancel', label: 'No, mejor no' },
      ],
      registrationCard: false,
      timestamp: new Date().toISOString(),
      sender: 'ai',
    };
  }

  // If user is not authenticated and tries an auth-required action, prompt registration
  if (!isAuthenticated && AUTH_REQUIRED_INTENTS.includes(intent)) {
    return {
      id: `ai-${Date.now()}`,
      text: REGISTRATION_PROMPT.text,
      actionButtons: REGISTRATION_PROMPT.actionButtons,
      card: null,
      registrationCard: false,
      timestamp: new Date().toISOString(),
      sender: 'ai',
    };
  }

  const response = MOCK_RESPONSES[intent] || MOCK_RESPONSES.default;

  return {
    id: `ai-${Date.now()}`,
    text: response.text,
    card: response.card || null,
    actionButtons: null,
    registrationCard: false,
    timestamp: new Date().toISOString(),
    sender: 'ai',
  };
}

/**
 * Handle action button clicks from AI messages.
 * @param {string} actionId - The action button ID
 * @returns {Promise<object>} AI response
 */
export async function handleAction(actionId) {
  await delay(400);

  if (actionId === 'register_yes') {
    return {
      id: `ai-${Date.now()}`,
      text: REGISTRATION_CARD_MSG.text,
      registrationCard: true,
      card: null,
      actionButtons: null,
      timestamp: new Date().toISOString(),
      sender: 'ai',
    };
  }

  if (actionId === 'register_no') {
    return {
      id: `ai-${Date.now()}`,
      text: REGISTRATION_DECLINED_MSG.text,
      card: null,
      actionButtons: null,
      registrationCard: false,
      timestamp: new Date().toISOString(),
      sender: 'ai',
    };
  }

  return {
    id: `ai-${Date.now()}`,
    text: MOCK_RESPONSES.default.text,
    card: null,
    actionButtons: null,
    registrationCard: false,
    timestamp: new Date().toISOString(),
    sender: 'ai',
  };
}

/**
 * Get a success message after registration completes.
 */
export function getRegistrationSuccessMessage() {
  return {
    id: `ai-${Date.now()}`,
    text: REGISTRATION_SUCCESS_MSG.text,
    card: null,
    actionButtons: null,
    registrationCard: false,
    timestamp: new Date().toISOString(),
    sender: 'ai',
  };
}

/**
 * Get the initial greeting message.
 * @param {boolean} isAuthenticated - Whether the user is logged in
 * @param {object} screenContext - Optional screen context { screen, appointmentId, query, companyId, companyName }
 */
export function getGreeting(isAuthenticated = true, screenContext = null) {
  let text;

  if (!isAuthenticated) {
    text = MOCK_RESPONSES.greeting_unauth.text;
  } else if (screenContext?.screen) {
    switch (screenContext.screen) {
      case 'appointment_detail':
        text = 'Veo que estas mirando un turno. Queres reprogramarlo, cancelarlo, o consultar algo?';
        break;
      case 'appointments':
        text = 'Veo tus turnos. Queres reservar uno nuevo, cancelar o reprogramar alguno?';
        break;
      case 'search':
        text = screenContext.query
          ? `Buscaste "${screenContext.query}". Queres que te ayude a encontrar las mejores opciones?`
          : 'Que estas buscando? Contame y te encuentro las mejores opciones.';
        break;
      case 'company':
        text = screenContext.companyName
          ? `Te interesa ${screenContext.companyName}? Puedo mostrarte horarios disponibles.`
          : 'Te interesa este lugar? Puedo mostrarte horarios disponibles.';
        break;
      case 'credits':
        text = 'Tenes creditos disponibles. Queres usarlos para una reserva?';
        break;
      case 'profile':
        text = 'Hola! Necesitas ayuda con tu perfil o tenes alguna consulta?';
        break;
      default:
        text = MOCK_RESPONSES.greeting.text;
        break;
    }
  } else {
    text = MOCK_RESPONSES.greeting.text;
  }

  return {
    id: 'greeting-initial',
    text,
    card: null,
    actionButtons: null,
    registrationCard: false,
    timestamp: new Date().toISOString(),
    sender: 'ai',
  };
}
