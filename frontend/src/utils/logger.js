/**
 * Structured logging utility for the frontend.
 * Replaces console.log/error/warn with structured logging that can be
 * configured for different environments and integrated with logging services.
 */

const LOG_LEVELS = {
  DEBUG: 0,
  INFO: 1,
  WARN: 2,
  ERROR: 3,
  NONE: 4,
};

// Get log level from environment or default to INFO in production, DEBUG in development
const getLogLevel = () => {
  if (import.meta.env.VITE_LOG_LEVEL) {
    return LOG_LEVELS[import.meta.env.VITE_LOG_LEVEL.toUpperCase()] ?? LOG_LEVELS.INFO;
  }
  return import.meta.env.MODE === 'production' ? LOG_LEVELS.WARN : LOG_LEVELS.DEBUG;
};

const currentLogLevel = getLogLevel();

/**
 * Creates a structured log entry
 */
const createLogEntry = (level, message, data = null, error = null) => {
  const entry = {
    timestamp: new Date().toISOString(),
    level,
    message,
    ...(data && { data }),
    ...(error && {
      error: {
        message: error.message,
        stack: error.stack,
        name: error.name,
      },
    }),
    ...(import.meta.env.MODE === 'development' && {
      url: window.location.href,
      userAgent: navigator.userAgent,
    }),
  };

  return entry;
};

/**
 * Sends log entry to external service (e.g., Sentry, LogRocket, etc.)
 * TODO: Integrate with logging service in production
 */
const sendToLoggingService = (entry) => {
  // Only send errors and warnings in production
  if (import.meta.env.MODE === 'production' && (entry.level === 'ERROR' || entry.level === 'WARN')) {
    // TODO: Implement integration with logging service
    // Example: Sentry.captureException(entry.error);
    // Example: LogRocket.captureException(entry.error);
  }
};

/**
 * Logs a debug message
 */
export const logDebug = (message, data = null) => {
  if (currentLogLevel <= LOG_LEVELS.DEBUG) {
    const entry = createLogEntry('DEBUG', message, data);
    console.debug('[DEBUG]', entry);
  }
};

/**
 * Logs an info message
 */
export const logInfo = (message, data = null) => {
  if (currentLogLevel <= LOG_LEVELS.INFO) {
    const entry = createLogEntry('INFO', message, data);
    console.info('[INFO]', entry);
  }
};

/**
 * Logs a warning message
 */
export const logWarn = (message, data = null, error = null) => {
  if (currentLogLevel <= LOG_LEVELS.WARN) {
    const entry = createLogEntry('WARN', message, data, error);
    console.warn('[WARN]', entry);
    sendToLoggingService(entry);
  }
};

/**
 * Logs an error message
 */
export const logError = (message, error = null, data = null) => {
  if (currentLogLevel <= LOG_LEVELS.ERROR) {
    const entry = createLogEntry('ERROR', message, data, error);
    console.error('[ERROR]', entry);
    sendToLoggingService(entry);
  }
};

/**
 * Logger object with all log methods
 */
const logger = {
  debug: logDebug,
  info: logInfo,
  warn: logWarn,
  error: logError,
};

export default logger;

