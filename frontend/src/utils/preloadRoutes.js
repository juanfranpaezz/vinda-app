/**
 * Utility para precargar rutas críticas
 * Mejora la experiencia de usuario precargando componentes antes de que se necesiten
 */

// Importar las rutas lazy para poder precargarlas
const routeLoaders = {
  // Auth routes (alta prioridad)
  login: () => import('../pages/Login'),
  // register entry removed 2026-05-06 — Register.jsx deleted (zombie, superseded by UnifiedRegister)

  // Dashboard (alta prioridad después de login)
  dashboard: () => import('../pages/Dashboard'),
  
  // Professional routes (prioridad media)
  scheduleConfig: () => import('../pages/professional/ScheduleConfig'),
  agendaDayView: () => import('../pages/professional/AgendaDayView'),
  clientsList: () => import('../pages/professional/ClientsList'),
  
  // Client routes (prioridad media)
  clientProfile: () => import('../pages/client/ClientProfile'),
  agendaView: () => import('../pages/client/AgendaView'),
  
  // Owner routes (prioridad baja)
  dashboardClients: () => import('../pages/owner/DashboardClients'),
  // F1-FE-1: DashboardProfessionals → DashboardTeam (2026-05-14)
  dashboardProfessionals: () => import('../pages/owner/DashboardTeam'),
  
  // Notifications (prioridad media)
  notifications: () => import('../pages/Notifications'),
  invitations: () => import('../pages/InvitationsPage'),
};

/**
 * Precarga rutas basadas en el rol del usuario
 * @param {string} role - Rol del usuario ('PROFESSIONAL', 'CLIENT', 'OWNER')
 */
export const preloadRoutesForRole = (role) => {
  if (!role) return;
  
  // Rutas comunes para todos
  const commonRoutes = ['dashboard', 'notifications', 'invitations'];
  
  // Rutas específicas por rol
  const roleRoutes = {
    PROFESSIONAL: ['scheduleConfig', 'agendaDayView', 'clientsList'],
    CLIENT: ['clientProfile', 'myAppointments', 'agendaView'],
    OWNER: ['dashboardClients', 'dashboardProfessionals'],
  };
  
  const routesToPreload = [...commonRoutes, ...(roleRoutes[role] || [])];
  
  // Precargar con un pequeño delay para no bloquear la UI
  setTimeout(() => {
    routesToPreload.forEach(routeKey => {
      if (routeLoaders[routeKey]) {
        routeLoaders[routeKey]().catch(() => {
          // Silently fail - no es crítico si falla la precarga
        });
      }
    });
  }, 1000); // 1 segundo después del login
};

/**
 * Precarga una ruta específica
 * @param {string} routeKey - Clave de la ruta a precargar
 */
export const preloadRoute = (routeKey) => {
  if (routeLoaders[routeKey]) {
    return routeLoaders[routeKey]();
  }
  return Promise.resolve();
};

/**
 * Precarga rutas críticas en idle time
 * Usa requestIdleCallback si está disponible
 */
export const preloadCriticalRoutes = () => {
  const criticalRoutes = ['dashboard', 'notifications'];
  
  const preload = () => {
    criticalRoutes.forEach(routeKey => {
      if (routeLoaders[routeKey]) {
        routeLoaders[routeKey]().catch(() => {});
      }
    });
  };
  
  if ('requestIdleCallback' in window) {
    requestIdleCallback(preload);
  } else {
    setTimeout(preload, 2000);
  }
};

