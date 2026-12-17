import React, { createContext, useContext, useState, useEffect, useMemo, useCallback, useRef } from 'react';
import { jwtDecode } from 'jwt-decode';
import { authAPI } from '../services/api/authAPI';
import logger from '../utils/logger';
import { preloadRoutesForRole } from '../utils/preloadRoutes';
import { showToast } from '../utils/showToast';
// NEW-03 W-B10b: privacy-mode crash protection — wraps every localStorage call.
// Reads return null on failure (treated as "not logged in" — natural fallback).
// Writes silently fall back to in-memory store: incognito users get session-scoped auth state
// (re-login on next session) instead of white-screen crash on lazy useState initializers (line 90).
import { safeGetItem, safeSetItem, safeRemoveItem } from '../utils/safeLocalStorage';
// R6-B 2026-05-30: Sentry tenant tagging. setSentryUserContext wires {userId, companyId, role}
// onto every subsequent error event. clearSentryUserContext wipes them on logout so the next
// session (same browser tab) doesn't inherit stale tags.
import { setSentryUserContext, clearSentryUserContext } from '../utils/sentryUser';

/**
 * ADMIN-05: Derive the global role from the signed JWT claim, NOT from the mutable
 * localStorage.vinda_user object. A local user can edit localStorage freely; the JWT
 * is server-signed and backend-validated on every API call.
 * This prevents the cosmetic UI bypass where someone edits vinda_user.role = "ADMINISTRATOR"
 * and sees admin routes (though all API calls still return 403 — this closes the UX gap).
 *
 * Returns null if the token is missing, malformed, or expired.
 */
function getRoleFromToken(token) {
  if (!token) return null;
  try {
    const claims = jwtDecode(token);
    // [invariante] JWT post-refactor 2026-04-27 usa claim 'accountRole' (ADMIN/USER),
    // no el legacy 'role'. Mapeamos ADMIN→ADMINISTRATOR para consistencia interna frontend.
    const accountRole = claims.accountRole || null;
    if (accountRole === 'ADMIN') return 'ADMINISTRATOR';
    return accountRole;
  } catch {
    return null;
  }
}

const AuthContext = createContext(null);

export const useAuth = () => {
  const context = useContext(AuthContext);
  if (!context) {
    //  FIX: Durante lazy loading, el contexto puede no estar disponible temporalmente
    // En lugar de retornar isAuthenticated: false (que causaría logout), retornamos loading: true
    // Esto permite que ProtectedRoute espere a que el contexto esté disponible
    // y evita pérdida de sesión durante navegación rápida
    const savedToken = typeof window !== 'undefined' ? safeGetItem('vinda_token') : null;
    const savedUser = typeof window !== 'undefined' ? safeGetItem('vinda_user') : null;
    
    // Si hay token y usuario guardados, asumir que está autenticado pero cargando
    // Esto previene pérdida de sesión durante lazy loading
    const hasStoredSession = savedToken && savedUser;
    
    return {
      user: hasStoredSession ? (() => {
        try {
          const parsed = JSON.parse(savedUser);
          // Normalize legacy role values in localStorage fallback
          if (parsed && parsed.role && parsed.role !== 'ADMINISTRATOR') {
            parsed.role = 'CLIENT';
          }
          return parsed;
        } catch {
          return null;
        }
      })() : null,
      isAuthenticated: hasStoredSession, //  FIX: Preservar autenticación si hay tokens almacenados
      loading: true, //  FIX: Siempre loading cuando el contexto no está disponible
      token: savedToken,
      currentCompany: null,
      currentRole: null,
      isProfessional: false,
      isClient: false,
      isOwner: false,
      isSupervisor: false,
      isAdmin: false,
      userRoles: { companies: [] },
      login: () => { console.error('[AuthContext] login() called before provider mounted'); return Promise.reject(new Error('AuthContext not ready')); },
      logout: () => { console.error('[AuthContext] logout() called before provider mounted'); },
      loginUnified: async () => { throw new Error('AuthContext not ready'); },
      loginWithGoogle: async () => { throw new Error('AuthContext not ready'); },
      loginProfessional: async () => { throw new Error('AuthContext not ready'); },
      loginClient: async () => { throw new Error('AuthContext not ready'); },
      register: async () => { throw new Error('AuthContext not ready'); },
      registerProfessional: async () => { throw new Error('AuthContext not ready'); },
      registerClient: async () => { throw new Error('AuthContext not ready'); },
      loadUserRoles: async () => { throw new Error('AuthContext not ready'); },
      setCurrentCompanyId: () => { console.error('[AuthContext] setCurrentCompanyId() called before provider mounted'); },
      switchContext: () => { console.error('[AuthContext] switchContext() called before provider mounted'); return null; },
      getRoleHomePath: () => '/',
    };
  }
  return context;
};

export const AuthProvider = ({ children }) => {
  const [user, setUser] = useState(null);
  const [isAuthenticated, setIsAuthenticated] = useState(false);
  const [loading, setLoading] = useState(true);
  // Token en React state para que los consumidores (WebSocket, etc.) vean siempre el token actual
  const [token, setToken] = useState(() => safeGetItem('vinda_token'));
  const [userRoles, setUserRoles] = useState({
    isOwner: false,
    isProfessional: false,
    isSupervisor: false,
    companies: []
  });
  
  // Contexto actual: empresa y rol seleccionados
  const [currentCompany, setCurrentCompany] = useState(null);
  const [currentRole, setCurrentRole] = useState(null); // 'OWNER', 'SUPERVISOR', 'PROFESSIONAL'

  // Guard para evitar doble inicialización en React Strict Mode (survives unmount/remount)
  const initRan = useRef(false);

  //  FIX: Cargar estado inicial desde localStorage de forma síncrona
  // Esto previene pérdida de sesión durante la inicialización
  useEffect(() => {
    // Restaurar estado básico de forma síncrona desde localStorage
    const savedToken = safeGetItem('vinda_token');
    const savedUser = safeGetItem('vinda_user');
    
    if (savedToken && savedUser) {
      try {
        const parsedUser = JSON.parse(savedUser);
        // Normalize legacy role values stored in localStorage.
        // Old sessions may have role: 'OWNER' or 'PROFESSIONAL' which breaks isClient.
        if (parsedUser.role && parsedUser.role !== 'ADMINISTRATOR') {
          parsedUser.role = 'CLIENT';
        }
        setUser(parsedUser);
        setIsAuthenticated(true);
        //  FIX: No poner loading en false todavía, esperar validación del backend
      } catch (parseError) {
        logger.error('Error al parsear usuario guardado', parseError);
      }
    }
  }, []); // Ejecutar solo una vez al montar

  // Cargar estado desde localStorage al iniciar
  // IMPORTANTE: Validar token con backend antes de considerar usuario autenticado
  useEffect(() => {
    const initializeAuth = async () => {
      // Guard con useRef: persiste entre el doble-montaje de React Strict Mode en dev
      if (initRan.current) {
        logger.debug('[AuthContext] initializeAuth ya ejecutado, skipping...');
        return;
      }
      initRan.current = true;
      
      try {
        // Limpiar datos legacy innecesarios
        safeRemoveItem('vinda_owner_id');
        safeRemoveItem('vinda_owner_email');
        safeRemoveItem('vinda_owner_is_professional');
        safeRemoveItem('vinda_company_id');

        const savedToken = safeGetItem('vinda_token');
        const savedRefreshToken = safeGetItem('vinda_refresh_token');
        const savedUser = safeGetItem('vinda_user');

        // CASO 1: No hay tokens - usuario no autenticado
        if (!savedToken && !savedRefreshToken) {
          logger.info('No hay tokens guardados - usuario no autenticado');
          setUser(null);
          setIsAuthenticated(false);
          setLoading(false);
          return;
        }

        // CASO 2: Hay refresh token pero no access token - intentar refrescar
        if (!savedToken && savedRefreshToken) {
          logger.info('Intentando refrescar token...');
          try {
            await handleTokenRefresh(savedRefreshToken);
            setLoading(false);
            return;
          } catch (refreshError) {
            logger.error('Error al refrescar token', refreshError);
            // Limpiar todo si falla el refresh
            clearSession();
            setLoading(false);
            return;
          }
        }

        // CASO 3: Hay access token - restaurar sesión y validar
        if (savedToken) {
          // Restaurar usuario desde localStorage
          if (savedUser) {
            try {
              const parsedUser = JSON.parse(savedUser);
              // Normalize legacy role values (OWNER/PROFESSIONAL → CLIENT)
              if (parsedUser.role && parsedUser.role !== 'ADMINISTRATOR') {
                parsedUser.role = 'CLIENT';
              }
              setUser(parsedUser);
              setIsAuthenticated(true);
            } catch (parseError) {
              logger.error('Error al parsear usuario guardado', parseError);
              clearSession();
              setLoading(false);
              return;
            }
          }

          // Validar token cargando roles (esto hace una llamada al backend)
          try {
            await loadUserRolesInternal();
            setLoading(false);
          } catch (rolesError) {
            // Verificar si es un error de autenticación que requiere logout
            if (rolesError.isAuthError && rolesError.shouldLogout) {
              logger.warn('Error de autenticación, limpiando sesión', rolesError);
              clearSession();
              setLoading(false);
              return;
            }
            
            // Si es un error 401, intentar refrescar el token
            if (rolesError.message && rolesError.message.includes('401')) {
              logger.warn('Token expirado, intentando refrescar...');
              
              if (savedRefreshToken) {
                try {
                  await handleTokenRefresh(savedRefreshToken);
                  setLoading(false);
                  return;
                } catch (refreshError) {
                  logger.error('Error al refrescar token después de 401', refreshError);
                  // Solo limpiar si es un error de autenticación explícito
                  if (refreshError.isAuthError && refreshError.shouldLogout) {
                    clearSession();
                  }
                  setLoading(false);
                  return;
                }
              } else {
                // No hay refresh token, limpiar sesión
                clearSession();
                setLoading(false);
                return;
              }
            } else {
              // Error temporal de red - mantener sesión pero sin roles
              logger.warn('Error temporal cargando roles, manteniendo sesión', rolesError);
              setUserRoles({
                isOwner: false,
                isProfessional: false,
                isSupervisor: false,
                companies: []
              });
              setLoading(false);
            }
          }
        }
      } catch (error) {
        logger.error('Error inesperado en initializeAuth', error);
        clearSession();
        setLoading(false);
      }
    };

    // Función interna para cargar roles
    const loadUserRolesInternal = async () => {
      logger.debug('[AuthContext.loadUserRolesInternal] Iniciando carga desde backend...');

      const roles = await authAPI.getUserRoles();
      const companies = roles.companies || [];

      logger.debug('[AuthContext.loadUserRolesInternal] Roles recibidos del backend', {
        isOwner: roles.isOwner,
        isProfessional: roles.isProfessional,
        isSupervisor: roles.isSupervisor,
        companiesCount: companies.length,
      });
      
      setUserRoles({
        isOwner: roles.isOwner || false,
        isProfessional: roles.isProfessional || false,
        isSupervisor: roles.isSupervisor || false,
        companies: companies
      });

      // Establecer empresa y rol actual si hay empresas
      if (companies.length > 0) {
        const savedCompanyId = safeGetItem('vinda_current_company_id');
        const savedRole = safeGetItem('vinda_current_role');
        
        logger.info('[AuthContext] Contexto guardado en localStorage:', { savedCompanyId, savedRole });
        
        // Intentar restaurar contexto guardado
        if (savedCompanyId && savedRole) {
          const matchingCompany = companies.find(c => 
            c.companyId.toString() === savedCompanyId && c.role === savedRole
          );
          
          if (matchingCompany) {
            logger.info('[AuthContext] Restaurando contexto guardado:', { 
              companyId: matchingCompany.companyId, 
              companyName: matchingCompany.companyName, 
              role: savedRole 
            });
            setCurrentCompany(matchingCompany);
            setCurrentRole(savedRole);
            return;
          } else {
            logger.warn('[AuthContext] Contexto guardado no válido, estableciendo nuevo contexto');
          }
        }
        
        // Si no hay contexto guardado válido, usar el primer rol disponible
        // Prioridad: OWNER > SUPERVISOR > PROFESSIONAL
        const ROLE_PRIORITY = ['OWNER', 'SUPERVISOR', 'PROFESSIONAL'];
        const defaultCompany = ROLE_PRIORITY
          .map(role => companies.find(c => c.role === role))
          .find(Boolean) || companies[0];
        
        logger.info('[AuthContext] Estableciendo contexto por defecto:', {
          companyId: defaultCompany.companyId,
          companyName: defaultCompany.companyName,
          role: defaultCompany.role
        });
        
        setCurrentCompany(defaultCompany);
        setCurrentRole(defaultCompany.role);
        safeSetItem('vinda_current_company_id', defaultCompany.companyId.toString());
        safeSetItem('vinda_current_role', defaultCompany.role);
      } else {
        logger.warn('[AuthContext] Usuario no tiene empresas asociadas');
        setCurrentCompany(null);
        setCurrentRole(null);
        safeRemoveItem('vinda_current_company_id');
        safeRemoveItem('vinda_current_role');
      }
    };

    // Función para limpiar sesión
    const clearSession = () => {
      setUser(null);
      setIsAuthenticated(false);
      setToken(null);
      setUserRoles({
        isOwner: false,
        isProfessional: false,
        isSupervisor: false,
        companies: []
      });
      setCurrentCompany(null);
      setCurrentRole(null);
      safeRemoveItem('vinda_user');
      safeRemoveItem('vinda_token');
      safeRemoveItem('vinda_refresh_token');
      safeRemoveItem('vinda_current_company_id');
      safeRemoveItem('vinda_current_role');
    };

    //  Función centralizada para refrescar token (DRY)
    // Evita duplicación de lógica en múltiples lugares
    const handleTokenRefresh = async (refreshToken) => {
      const refreshResponse = await authAPI.refresh(refreshToken);

      // Guardar nuevos tokens
      safeSetItem('vinda_token', refreshResponse.token);
      setToken(refreshResponse.token); // Actualizar React state para que consumidores (WebSocket) vean el nuevo token
      if (refreshResponse.refreshToken) {
        safeSetItem('vinda_refresh_token', refreshResponse.refreshToken);
      }

      // [invariante] backend LoginResponseDTO usa 'accountRole' (ADMIN/USER), no 'role'.
      // fullName: backend LoginResponseDTO expone el campo desde 2026-05-09 (C-phase Ola 2).
      // WelcomeStep usa user?.fullName?.split(' ')?.[0] para saludo personalizado.
      const userData = {
        id: refreshResponse.userId,
        email: refreshResponse.email,
        role: refreshResponse.accountRole === 'ADMIN' ? 'ADMINISTRATOR' : 'CLIENT',
        ClientId: refreshResponse.profileId,
        fullName: refreshResponse.fullName ?? null,
      };

      setUser(userData);
      setIsAuthenticated(true);
      safeSetItem('vinda_user', JSON.stringify(userData));
      
      // Cargar roles del usuario
      await loadUserRolesInternal();
      
      return userData;
    };

    initializeAuth();
  }, []);

  // Listener global: cuando api.js detecta que el refresh token expiró,
  // limpia la sesión y redirige al login para evitar sesiones fantasma.
  useEffect(() => {
    const handleSessionExpired = () => {
      logger.warn('[AuthContext] Sesión expirada detectada — forzando logout');
      setUser(null);
      setIsAuthenticated(false);
      setToken(null);
      setUserRoles({ isOwner: false, isProfessional: false, isSupervisor: false, companies: [] });
      setCurrentCompany(null);
      setCurrentRole(null);
      safeRemoveItem('vinda_user');
      safeRemoveItem('vinda_token');
      safeRemoveItem('vinda_refresh_token');
      safeRemoveItem('vinda_current_company_id');
      safeRemoveItem('vinda_current_role');
      showToast('Tu sesión expiró. Por favor, iniciá sesión nuevamente.', 'warning');
      // Redirigir a login solo si estamos en una ruta protegida (no pública)
      const publicPrefixes = ['/login', '/register', '/companies', '/search', '/professionals', '/owner/register'];
      const isPublicRoute = publicPrefixes.some(p => window.location.pathname.startsWith(p));
      if (!isPublicRoute) {
        window.location.href = '/login';
      }
    };

    window.addEventListener('vinda:session-expired', handleSessionExpired);
    return () => window.removeEventListener('vinda:session-expired', handleSessionExpired);
  }, []);

  const login = useCallback((userData, newToken, refreshToken) => {
    setUser(userData);
    setIsAuthenticated(true);
    safeSetItem('vinda_user', JSON.stringify(userData));
    if (newToken) {
      safeSetItem('vinda_token', newToken);
      setToken(newToken);
    }
    if (refreshToken) {
      safeSetItem('vinda_refresh_token', refreshToken);
    }
    
    // Precargar rutas después del login exitoso
    // Esto mejora la navegación posterior
    if (userData?.role) {
      preloadRoutesForRole(userData.role);
    }
  }, []);

  const logout = useCallback(async () => {
    const refreshToken = safeGetItem('vinda_refresh_token');
    if (refreshToken) {
      try {
        await authAPI.logout(refreshToken);
      } catch (error) {
        logger.error('Error al hacer logout', error);
        // Continuar con limpieza local aunque falle el logout en backend
      }
    }
    
    // Limpiar TODO el estado y localStorage
    setUser(null);
    setIsAuthenticated(false);
    setToken(null);
    setUserRoles({
      isOwner: false,
      isProfessional: false,
      isSupervisor: false,
      companies: []
    });
    setCurrentCompany(null);

    // Limpiar TODOS los datos de localStorage relacionados con la sesión
    safeRemoveItem('vinda_user');
    safeRemoveItem('vinda_token');
    safeRemoveItem('vinda_refresh_token');
    safeRemoveItem('vinda_owner_id');
    safeRemoveItem('vinda_owner_email');
    safeRemoveItem('vinda_owner_is_professional');
    safeRemoveItem('vinda_company_id');
    safeRemoveItem('vinda_current_company_id');
    safeRemoveItem('vinda_current_role');
  }, []);

  // Cargar roles del usuario desde el backend
  const loadUserRoles = useCallback(async () => {
    logger.debug('[AuthContext.loadUserRoles] Iniciando carga de roles...');
    try {
      const roles = await authAPI.getUserRoles();
      const companies = roles.companies || [];

      logger.debug('[AuthContext.loadUserRoles] Roles recibidos del backend', {
        isOwner: roles.isOwner,
        isProfessional: roles.isProfessional,
        isSupervisor: roles.isSupervisor,
        companiesCount: companies.length,
      });

      setUserRoles({
        isOwner: roles.isOwner || false,
        isProfessional: roles.isProfessional || false,
        isSupervisor: roles.isSupervisor || false,
        companies: companies
      });

      // Actualizar empresa actual si hay empresas
      if (companies.length > 0) {
        const savedCompanyId = safeGetItem('vinda_current_company_id');
        const savedRole = safeGetItem('vinda_current_role');

        logger.debug('[AuthContext.loadUserRoles] Contexto guardado', { savedCompanyId, savedRole });

        // Intentar restaurar contexto guardado
        if (savedCompanyId && savedRole) {
          const savedCompany = companies.find(c =>
            c.companyId.toString() === savedCompanyId && c.role === savedRole
          );
          if (savedCompany) {
            logger.info('[AuthContext.loadUserRoles] Restaurando contexto guardado', { companyId: savedCompany.companyId, role: savedRole });
            setCurrentCompany(savedCompany);
            setCurrentRole(savedRole);
          } else {
            logger.warn('[AuthContext.loadUserRoles] Contexto guardado no válido, usando primero disponible');
            // Si el contexto guardado no es válido, usar el primero disponible
            setCurrentCompany(companies[0]);
            setCurrentRole(companies[0].role);
            safeSetItem('vinda_current_company_id', companies[0].companyId.toString());
            safeSetItem('vinda_current_role', companies[0].role);
          }
        } else {
          logger.debug('[AuthContext.loadUserRoles] No hay contexto guardado, estableciendo por prioridad');
          // No hay contexto guardado, usar el primer rol disponible por prioridad
          // Uses map().find() to preserve array order without mutating — same logic as loadUserRolesInternal
          const ROLE_PRIORITY = ['OWNER', 'SUPERVISOR', 'PROFESSIONAL'];
          const defaultCompany = ROLE_PRIORITY
            .map(role => companies.find(c => c.role === role))
            .find(Boolean) || companies[0];

          logger.info('[AuthContext.loadUserRoles] Empresa seleccionada por prioridad', { companyId: defaultCompany.companyId, role: defaultCompany.role });
          setCurrentCompany(defaultCompany);
          setCurrentRole(defaultCompany.role);
          safeSetItem('vinda_current_company_id', defaultCompany.companyId.toString());
          safeSetItem('vinda_current_role', defaultCompany.role);
        }
      } else {
        logger.warn('[AuthContext.loadUserRoles] Usuario no tiene empresas asociadas');
        setCurrentCompany(null);
        setCurrentRole(null);
        safeRemoveItem('vinda_current_company_id');
        safeRemoveItem('vinda_current_role');
      }

      logger.debug('[AuthContext.loadUserRoles] Carga de roles completada exitosamente');
      // Return companies so callers can determine redirect path without a second API call
      return companies;
    } catch (error) {
      logger.error('[AuthContext.loadUserRoles] Error loading user roles', error);
      // Si falla, establecer valores por defecto
      setUserRoles({
        isOwner: false,
        isProfessional: false,
        isSupervisor: false,
        companies: []
      });
      setCurrentCompany(null);
      return [];
    }
  }, []);
  
  // Cambiar empresa actual
  const setCurrentCompanyId = useCallback((companyId) => {
    setUserRoles((prevRoles) => {
      const company = prevRoles.companies.find(c => c.companyId === companyId);
      if (company) {
        setCurrentCompany(company);
        safeSetItem('vinda_current_company_id', companyId.toString());
      }
      return prevRoles; // No cambiar el estado de roles, solo usar para buscar la empresa
    });
  }, []);

  // Obtener ruta principal según el rol
  const getRoleHomePath = useCallback((role) => {
    switch(role) {
      case 'ADMINISTRATOR':
        return '/admin';
      case 'OWNER':
        return '/owner/home';
      case 'SUPERVISOR':
        return '/owner/home';
      case 'PROFESSIONAL':
        return '/professional/schedule'; //  FIX: Usar ruta existente en lugar de /professional/companies
      default:
        return '/';
    }
  }, []);

  // Cambiar contexto (empresa + rol)
  const switchContext = useCallback((companyId, role) => {
    try {
      //  FIX: Normalizar companyId a número para comparación consistente
      const normalizedCompanyId = typeof companyId === 'string' ? parseInt(companyId, 10) : companyId;
      
      // Validar que el usuario tenga ese rol en esa empresa
      const company = userRoles.companies.find(c => 
        (typeof c.companyId === 'string' ? parseInt(c.companyId, 10) : c.companyId) === normalizedCompanyId && 
        c.role === role
      );

      if (!company) {
        logger.error('Intento de cambio a contexto sin permisos', { 
          requestedCompanyId: normalizedCompanyId, 
          requestedRole: role,
          availableCompanies: userRoles.companies.map(c => ({
            companyId: c.companyId,
            role: c.role
          }))
        });
        throw new Error('No tenés acceso a este contexto');
      }

      // Actualizar contexto
      setCurrentCompany(company);
      setCurrentRole(role);
      
      // Persistir en localStorage
      safeSetItem('vinda_current_company_id', normalizedCompanyId.toString());
      safeSetItem('vinda_current_role', role);

      logger.info('Contexto cambiado exitosamente', { 
        companyId: normalizedCompanyId, 
        companyName: company.companyName, 
        role 
      });

      // Retornar la ruta a la que debe navegar
      return getRoleHomePath(role);
    } catch (error) {
      logger.error('Error en switchContext', error);
      //  FIX: No lanzar error que pueda causar cierre de sesión
      // En su lugar, retornar null y dejar que el componente maneje el error
      throw error;
    }
  }, [userRoles.companies, getRoleHomePath]);

  // Login unificado que detecta automáticamente el rol
  const loginUnified = useCallback(async (email, password) => {
    try {
      const response = await authAPI.login({ email, password });
      // Normalize global role: all users are CLIENT except ADMINISTRATOR.
      // Legacy UserAccount rows may have OWNER/PROFESSIONAL/SUPERVISOR as the global role
      // (seeder inconsistency), but the real company roles are managed via UserRoleAssignment.
      // Treating those as CLIENT ensures ProtectedRoute + isClient work correctly for
      // /client/agenda (the default post-login landing).
      // [invariante] backend LoginResponseDTO usa 'accountRole' (ADMIN/USER), no 'role'.
      // Mapeamos ADMIN→ADMINISTRATOR para consistencia interna frontend.
      const normalizedRole = response.accountRole === 'ADMIN' ? 'ADMINISTRATOR' : 'CLIENT';
      // fullName: backend LoginResponseDTO expone el campo desde 2026-05-09 (C-phase Ola 2).
      // WelcomeStep usa user?.fullName?.split(' ')?.[0] para saludo personalizado.
      const userData = {
        id: response.userId,
        email: response.email,
        role: normalizedRole, // Rol global normalizado (CLIENT o ADMINISTRATOR)
        ClientId: response.profileId, // Todos los usuarios tienen ClientProfile (profileId)
        fullName: response.fullName ?? null,
      };
      login(userData, response.token, response.refreshToken);

      //  FIX: Esperar que localStorage se sincronice antes de cargar roles
      await new Promise(resolve => setTimeout(resolve, 100));

      // Load user roles and use returned companies to determine redirect — avoids a second API call
      let companies = [];
      try {
        companies = await loadUserRoles() || [];
      } catch {
        // If roles fail to load, proceed with default redirect
      }

      // ADMINISTRATOR has no companies — redirect to admin panel immediately
      if (response.accountRole === 'ADMIN') {
        return { ...response, redirectPath: '/admin' };
      }

      // Calculate redirect path: OWNER > SUPERVISOR > PROFESSIONAL > CLIENT
      let redirectPath = '/client/agenda';
      const priorityOrder = ['OWNER', 'SUPERVISOR', 'PROFESSIONAL'];
      for (const priority of priorityOrder) {
        if (companies.some(c => c.role === priority)) {
          redirectPath = getRoleHomePath(priority);
          break;
        }
      }

      return { ...response, redirectPath };
    } catch (error) {
      throw error;
    }
  }, [login, loadUserRoles, getRoleHomePath]);

  // Login con Google OAuth (CLIENT role)
  // Recibe el credential (idToken) del callback de Google Identity Services
  const loginWithGoogle = useCallback(async (idToken) => {
    try {
      const response = await authAPI.googleLogin(idToken);
      // [invariante] backend LoginResponseDTO usa 'accountRole' (ADMIN/USER), no 'role'.
      // Same normalization as loginUnified: treat all non-admin users as CLIENT globally.
      const normalizedRole = response.accountRole === 'ADMIN' ? 'ADMINISTRATOR' : 'CLIENT';
      // fullName: backend LoginResponseDTO expone el campo desde 2026-05-09 (C-phase Ola 2).
      // WelcomeStep usa user?.fullName?.split(' ')?.[0] para saludo personalizado.
      const userData = {
        id: response.userId,
        email: response.email,
        role: normalizedRole,
        ClientId: response.profileId,
        fullName: response.fullName ?? null,
      };
      login(userData, response.token, response.refreshToken);

      await new Promise(resolve => setTimeout(resolve, 100));

      let companies = [];
      try {
        companies = await loadUserRoles() || [];
      } catch {
        // Si falla carga de roles, continuar con redirect por defecto
      }

      // ADMINISTRATOR has no companies — redirect to admin panel immediately
      if (response.accountRole === 'ADMIN') {
        return { ...response, redirectPath: '/admin', isGoogleLogin: true, hasPhone: !!response.phone };
      }

      let redirectPath = '/client/agenda';
      const priorityOrder = ['OWNER', 'SUPERVISOR', 'PROFESSIONAL'];
      for (const priority of priorityOrder) {
        if (companies.some(c => c.role === priority)) {
          redirectPath = getRoleHomePath(priority);
          break;
        }
      }

      return { ...response, redirectPath, isGoogleLogin: true, hasPhone: !!response.phone };
    } catch (error) {
      throw error;
    }
  }, [login, loadUserRoles, getRoleHomePath]);

  const loginProfessional = useCallback(async (email, password) => {
    try {
      const response = await authAPI.loginProfessional({ email, password });
      const userData = {
        id: response.userId,
        email: response.email,
        role: response.role,
        professionalId: response.profileId,
      };
      login(userData, response.token, response.refreshToken);
      return response;
    } catch (error) {
      throw error;
    }
  }, [login]);

  const loginClient = useCallback(async (email, password) => {
    try {
      const response = await authAPI.loginClient({ email, password });
      const userData = {
        id: response.userId,
        email: response.email,
        role: response.role,
        ClientId: response.profileId,
      };
      login(userData, response.token, response.refreshToken);
      return response;
    } catch (error) {
      throw error;
    }
  }, [login]);

  /**
   * Registro unificado que acepta cualquier tipo de usuario.
   * Usa Strategy Pattern en el backend para manejar diferentes tipos de registro.
   * 
   * IMPORTANTE: NO hace login automático. El usuario debe iniciar sesión manualmente.
   * 
   * @param {Object} data - Datos de registro con campo 'role' ('CLIENT')
   * @returns {Promise<Object>} Respuesta del registro
   */
  const register = useCallback(async (data) => {
    try {
      const response = await authAPI.register(data);
      // NO hacer login automático - el usuario debe iniciar sesión manualmente
      return response;
    } catch (error) {
      throw error;
    }
  }, []);

  /**
   * @deprecated Usar register() en su lugar.
   * Mantenido para compatibilidad hacia atrás.
   */
  const registerProfessional = useCallback(async (data) => {
    try {
      const response = await authAPI.registerProfessional(data);
      // Después del registro, hacer login automático
      await loginProfessional(data.email, data.password);
      return response;
    } catch (error) {
      throw error;
    }
  }, [loginProfessional]);

  /**
   * @deprecated Usar register() en su lugar.
   * Mantenido para compatibilidad hacia atrás.
   */
  const registerClient = useCallback(async (data) => {
    try {
      const response = await authAPI.registerClient(data);
      // Después del registro, hacer login automático
      await loginClient(data.email, data.password);
      return response;
    } catch (error) {
      throw error;
    }
  }, [loginClient]);

  // Memoizar flags derivados para evitar recálculos innecesarios
  const isProfessional = useMemo(() => userRoles.isProfessional, [userRoles.isProfessional]);
  // All regular users have global role CLIENT. Check explicitly to avoid including future roles
  // that might be added (e.g. MODERATOR) without being clients.
  const isClient = useMemo(() => isAuthenticated && user?.role === 'CLIENT', [isAuthenticated, user?.role]);
  const isOwner = useMemo(() => userRoles.isOwner, [userRoles.isOwner]);
  const isSupervisor = useMemo(() => userRoles.isSupervisor, [userRoles.isSupervisor]);
  // ADMIN-05: Derive admin status from the JWT claim (server-signed), not from the mutable
  // localStorage.vinda_user.role. An attacker can edit localStorage but cannot forge the JWT.
  // getRoleFromToken decodes without verifying the signature (client can't do that), but the
  // backend rejects any tampered JWT on every API call — this only closes the cosmetic UI gap.
  const isAdmin = useMemo(() => getRoleFromToken(token) === 'ADMINISTRATOR', [token]);

  // R6-B 2026-05-30: propagate identity to Sentry whenever it changes.
  // Runs on login (user populated), logout (user nulled → clear), company switch,
  // and role refresh. The helper itself swallows the call if @sentry/react never
  // loaded (VITE_SENTRY_DSN unset, etc.) — safe to call unconditionally.
  // We send only userId + companyId + role; never email/name (PII posture).
  useEffect(() => {
    if (isAuthenticated && user) {
      setSentryUserContext({ user, currentCompany, userRoles });
    } else if (!isAuthenticated && !loading) {
      // Only clear after the loading phase resolves — during boot the user is
      // momentarily null even when a valid session exists in localStorage, and
      // clearing here would wipe context we are about to re-establish.
      clearSentryUserContext();
    }
  }, [isAuthenticated, user, currentCompany, userRoles, loading]);

  // Memoizar el objeto value para evitar re-renders innecesarios
  const value = useMemo(() => ({
    user,
    isAuthenticated,
    loading,
    token, // ← Token JWT para WebSocket y otras integraciones
    login,
    logout,
    loginUnified,
    loginWithGoogle,
    loginProfessional,
    loginClient,
    register,
    registerProfessional,
    registerClient,
    loadUserRoles, // Función para recargar roles del usuario
    userRoles, // Objeto con información de roles del usuario
    currentCompany, // Empresa actual seleccionada
    currentRole, // Rol actual seleccionado
    setCurrentCompanyId, // Función para cambiar empresa actual
    switchContext, // Función para cambiar contexto (empresa + rol)
    getRoleHomePath, // Función para obtener ruta principal según rol
    // Flags basados en los roles reales del usuario en empresas
    isProfessional,
    isClient,
    isOwner,
    isSupervisor,
    isAdmin,
  }), [
    user,
    isAuthenticated,
    loading,
    token,
    login,
    logout,
    loginUnified,
    loginWithGoogle,
    loginProfessional,
    loginClient,
    register,
    registerProfessional,
    registerClient,
    loadUserRoles,
    userRoles,
    currentCompany,
    currentRole,
    setCurrentCompanyId,
    switchContext,
    getRoleHomePath,
    isProfessional,
    isClient,
    isOwner,
    isSupervisor,
    isAdmin,
  ]);

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
};

