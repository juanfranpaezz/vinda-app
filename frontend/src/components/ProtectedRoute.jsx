import React from 'react';
import { Navigate } from 'react-router-dom';
import { useAuth } from '../state/AuthContext';
import { LoadingSpinnerBlock } from './ui/LoadingSpinner';
// NEW-03 W-B10b: privacy-mode crash protection
import { safeGetItem } from '../utils/safeLocalStorage';

/**
 * Componente para proteger rutas que requieren autenticación y/o roles específicos.
 * Aplica Single Responsibility Principle - solo maneja la protección de rutas.
 * 
 *  MEJORADO: Ahora valida el contexto actual (currentRole/currentCompany) en lugar de solo flags globales.
 * Esto previene que usuarios con múltiples roles accedan a rutas incorrectas según su contexto actual.
 * 
 * @param {React.ReactNode} children - Componente a renderizar si tiene acceso
 * @param {string|string[]} requiredRole - Rol o roles requeridos ('PROFESSIONAL', 'CLIENT', 'OWNER', 'SUPERVISOR', o array)
 */
const ProtectedRoute = ({ children, requiredRole = null }) => {
  const {
    isAuthenticated,
    user,
    currentRole,
    currentCompany,
    isProfessional,
    isClient,
    isOwner,
    isSupervisor,
    isAdmin,
    getRoleHomePath,
    loading
  } = useAuth();

  // CRÍTICO: Esperar a que termine de cargar antes de evaluar permisos
  // También verificar que el contexto esté disponible
  //  FIX: Si está cargando pero hay tokens almacenados, esperar a que termine la carga
  // Esto previene pérdida de sesión durante navegación rápida
  if (loading) {
    // Verificar si hay tokens almacenados mientras carga
    const hasStoredSession = typeof window !== 'undefined' &&
      safeGetItem('vinda_token') &&
      safeGetItem('vinda_user');
    
    // Si hay sesión almacenada, esperar a que termine la carga
    // Si no hay sesión almacenada y está cargando, también esperar (puede ser primera carga)
    return <LoadingSpinnerBlock minHeight="50vh" />;
  }
  
  //  FIX: Solo redirigir a login si realmente no está autenticado
  // No redirigir si está cargando (ya manejado arriba)
  if (!isAuthenticated) {
    return <Navigate to="/login" replace />;
  }

  // Si no se requiere rol específico, permitir acceso
  if (!requiredRole) {
    return children;
  }

  // Convertir a array si es string
  const requiredRoles = Array.isArray(requiredRole) ? requiredRole : [requiredRole];

  //  FIX CRÍTICO: Para rutas CLIENT, permitir acceso si está autenticado
  // Todos los usuarios autenticados son clientes por defecto (excepto administradores)
  if (requiredRoles.includes('CLIENT')) {
    // isClient ya valida isAuthenticated && user?.role !== 'ADMINISTRATOR'
    if (isClient) {
      return children;
    }
  }

  // Administrador plataforma (FAQ VINDA — rol global ADMINISTRATOR)
  // ADMIN-05: Use isAdmin (derived from JWT claim via getRoleFromToken) instead of
  // user?.role from localStorage, which is mutable by the user.
  if (requiredRoles.length === 1 && requiredRoles[0] === 'ADMINISTRATOR') {
    if (isAdmin) {
      return children;
    }
    // Non-admin trying to access /admin → redirect to their own home path (avoid redirect loop)
    const fallbackPath = currentRole
      ? (getRoleHomePath ? getRoleHomePath(currentRole) : '/client/agenda')
      : '/client/agenda';
    return <Navigate to={fallbackPath} replace />;
  }

  //  MEJORADO: Validar contexto actual (currentRole) para roles específicos de empresa
  // Esto asegura que el usuario tenga el rol requerido en el contexto de la empresa actual
  let hasRequiredRole = false;

  // Si hay un contexto actual (currentRole), validar contra ese
  // Si no hay contexto pero hay flags globales, usar esos como fallback
  if (currentRole) {
    hasRequiredRole = requiredRoles.includes(currentRole);
  } else if (currentCompany && currentCompany.role) {
    // Si hay currentCompany pero no currentRole, usar el rol de la empresa
    hasRequiredRole = requiredRoles.includes(currentCompany.role);
  } else {
    // Fallback: Si no hay contexto actual, usar flags globales (compatibilidad hacia atrás)
    // Esto puede pasar si el usuario no tiene empresas asignadas o está en proceso de carga
    hasRequiredRole = requiredRoles.some(role => {
      if (role === 'PROFESSIONAL') {
        return isProfessional;
      }
      if (role === 'CLIENT') {
        // Ya manejado arriba - este caso no debería llegar aquí
        return isClient;
      }
      if (role === 'OWNER') {
        return isOwner;
      }
      if (role === 'SUPERVISOR') {
        return isSupervisor;
      }
      return false;
    });
  }

  if (!hasRequiredRole) {
    // Redirigir según el rol actual del usuario
    // Prioridad: currentRole > flags globales
    const redirectPath = currentRole 
      ? (getRoleHomePath ? getRoleHomePath(currentRole) : '/client/agenda')
      : (isOwner 
          ? '/dashboard/professionals' 
          : isSupervisor 
            ? '/dashboard/clients'
            : isProfessional 
              ? '/professional/schedule' 
              : '/client/agenda');
    
    return <Navigate to={redirectPath} replace />;
  }

  //  VALIDACIÓN ADICIONAL: Verificar que haya un contexto de empresa si se requiere
  // Algunas rutas requieren que el usuario tenga una empresa seleccionada
  if (requiredRoles.some(r => ['OWNER', 'SUPERVISOR', 'PROFESSIONAL'].includes(r))) {
    if (!currentCompany) {
      // Usuario tiene el rol pero no tiene empresa seleccionada
      // Esperar a que se cargue el contexto antes de redirigir
      if (loading) {
        return <LoadingSpinnerBlock minHeight="50vh" />;
      }
      // Si no está cargando y no hay empresa, redirigir
      // ONBOARD-01: Owner sin empresa → wizard de creación de empresa (CEO 2026-05-06 refactor).
      // Wizard movido de /registro-negocio (public, eliminada) a /owner/create-business (protected).
      if (isOwner) {
        return <Navigate to="/owner/create-business" replace />;
      }
      return <Navigate to="/client/agenda" replace />;
    }
  }

  //  Renderizar children solo cuando el contexto esté completamente inicializado
  // Esto previene errores durante lazy loading donde los children intentan usar useAuth()
  // React puede evaluar los children antes de renderizarlos, pero al menos no los renderizará
  // hasta que el contexto esté listo
  return children;
};

export default ProtectedRoute;

