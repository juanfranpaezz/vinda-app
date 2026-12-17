import React, { useState, Suspense, lazy, useCallback, useEffect, useRef } from 'react';
import SplashScreen from './components/SplashScreen';
import { initTheme } from './utils/theme';
import { BrowserRouter as Router, Routes, Route, Navigate, useLocation } from 'react-router-dom';
import { AuthProvider, useAuth } from './state/AuthContext';
import { ProfessionalProvider } from './state/ProfessionalContext';
import { ClientProvider } from './state/ClientContext';
import { CalendarColorProvider } from './state/CalendarColorContext';
import { NotificationProvider, useNotifications } from './state/NotificationContext';
import { FamilyProvider } from './state/FamilyContext';
import { FriendsProvider } from './state/FriendsContext';
import ProtectedRoute from './components/ProtectedRoute';
import ToastContainer from './components/ui/ToastContainer';
import ConfirmDialog from './components/ui/ConfirmDialog';
import Navbar from './components/Navbar';
import Footer from './components/Footer';
import ErrorBoundary from './components/ErrorBoundary';
import LoadingSpinner from './components/ui/LoadingSpinner';
import { initShowToast } from './utils/showToast';
import { initShowConfirm } from './utils/showConfirm';
import useWalkInLinkCheck from './hooks/useWalkInLinkCheck';
import { ownerBillingAPI } from './api/ownerBillingAPI';
// OR-06 AAIP compliance: lazy-load banner — it renders only when hasDecided() === false
import CookieBanner from './components/CookieBanner/CookieBanner';
import { hasDecided } from './utils/cookieConsent';
// OR-07 Ley 25.326 Art 5.2: legal re-acceptance modal (shown on 412 LEGAL_REACCEPT_REQUIRED)
import LegalReacceptModal from './components/legal/LegalReacceptModal';
import './App.css';
const WalkInLinkModal = lazy(() => import('./components/client/WalkInLinkModal'));
const VindaAIFab = lazy(() => import('./components/vindaai/VindaAIFab'));
import { VindaAIContextProvider } from './components/vindaai/VindaAIContext';

// Lazy load pages for code splitting
// Public/Auth pages (loaded immediately for better UX)
const Login = lazy(() => import('./pages/Login'));
// Unified register page — CONSUMER-only public registration entry point.
// CEO 2026-05-06: single public path for register. Owners go through /register first (as client),
// then create their business post-login from /owner/create-business (protected route).
// /registro-negocio public route ELIMINATED 2026-05-06 — no redirect, route dies (Q4=eliminar).
const UnifiedRegister = lazy(() => import('./pages/register/UnifiedRegister'));
// Business onboarding wizard — protected post-login route at /owner/create-business (CEO 2026-05-06).
// Wizard component unchanged — only its mount point moved from public to protected path.
// Reached from UserMenu CTA "Crear empresa" (CLIENT users without company), Dashboard redirect
// (OWNER without company), or direct deep-link with valid JWT.
const BusinessOnboardingWizard = lazy(() => import('./pages/register/BusinessOnboardingWizard'));
const ForgotPassword = lazy(() => import('./pages/ForgotPassword'));
const ResetPassword = lazy(() => import('./pages/ResetPassword'));
const VerifyEmail = lazy(() => import('./pages/VerifyEmail'));
const PublicHomeRoute = lazy(() =>
  import('./pages/LandingPage').then((m) => ({ default: m.PublicHomeRoute })),
);

// Professional Pages (lazy loaded)
const ScheduleConfig = lazy(() => import('./pages/professional/ScheduleConfig'));
const AgendaDayView = lazy(() => import('./pages/professional/AgendaDayView'));
const ClientsList = lazy(() => import('./pages/professional/ClientsList'));
const ClientDetail = lazy(() => import('./pages/professional/ClientDetail'));
const ProfessionalCompanySetup = lazy(() => import('./pages/professional/ProfessionalCompanySetup'));
const MyWeekSchedule = lazy(() => import('./pages/professional/MyWeekSchedule'));
const ProfessionalAbsencesPage = lazy(() => import('./pages/professional/ProfessionalAbsencesPage'));
const ProfessionalChatPage = lazy(() => import('./pages/ProfessionalChatPage'));
const ProfessionalStatsPage = lazy(() => import('./pages/professional/ProfessionalStatsPage'));
// LF-7 Q4=A (2026-05-16, modelo Laura): dashboard "Mis cobros" del profesional empleado
const MyPayoutsPage = lazy(() => import('./pages/professional/MyPayoutsPage'));

// client Pages (lazy loaded)
const ClientProfile = lazy(() => import('./pages/client/ClientProfile'));
const ChatPage = lazy(() => import('./pages/ChatPage'));
const OwnerChatPage = lazy(() => import('./pages/OwnerChatPage'));
const AgendaView = lazy(() => import('./pages/client/AgendaView'));
const CalendarColorSettingsPage = lazy(() => import('./pages/client/CalendarColorSettingsPage'));
const AccountSettingsPage = lazy(() => import('./pages/client/AccountSettingsPage'));
const SelectAppointmentSlot = lazy(() => import('./pages/client/SelectAppointmentSlot'));
const FamilyMembersPage = lazy(() => import('./pages/client/FamilyMembersPage'));
const FriendsPage = lazy(() => import('./pages/client/FriendsPage'));
const CoordinationListPage = lazy(() => import('./pages/client/CoordinationListPage'));
const CoordinationSessionPage = lazy(() => import('./pages/client/CoordinationSessionPage'));
const InviteLandingPage = lazy(() => import('./pages/InviteLandingPage'));
const ClientFeedPage = lazy(() => import('./pages/client/ClientFeedPage'));
const MyWaitlists = lazy(() => import('./components/waitlist/MyWaitlists'));
const ClientMisCreditosPage = lazy(() => import('./pages/client/ClientMisCreditosPage'));
const ClientPlanesPage = lazy(() => import('./pages/client/ClientPlanesPage'));
const ClientClasesFijasPage = lazy(() => import('./pages/client/ClientClasesFijasPage'));
const ClientLoyaltyPage = lazy(() => import('./pages/client/ClientLoyaltyPage'));
const ClientMembershipPage = lazy(() => import('./pages/client/ClientMembershipPage'));
const ClientMembershipDetailPage = lazy(() => import('./pages/client/ClientMembershipDetailPage'));

// Consumer Pages (lazy loaded) — Batch 2 D Consumer Permissions
const MyBusinesses = lazy(() => import('./pages/consumer/MyBusinesses'));
const BusinessPermissions = lazy(() => import('./pages/consumer/BusinessPermissions'));
// ConsumerRegister.jsx deleted 2026-05-06 (zombie — superseded by UnifiedRegister 2026-04-25).
// git history preserves legacy implementation for reference.
const PhoneOtpVerify = lazy(() => import('./pages/consumer/PhoneOtpVerify'));
const ConsumerHome = lazy(() => import('./pages/consumer/ConsumerHome'));

// Unified Pages (lazy loaded)
const Dashboard = lazy(() => import('./pages/Dashboard'));
const ProfessionalsList = lazy(() => import('./pages/ProfessionalsList'));
const ProfessionalPublicProfile = lazy(() => import('./pages/ProfessionalPublicProfile'));
const CompaniesList = lazy(() => import('./pages/CompaniesList'));
const CompanyPublicProfile = lazy(() => import('./pages/CompanyPublicProfile'));
const UnifiedSearchPage = lazy(() => import('./pages/UnifiedSearchPage'));
const Notifications = lazy(() => import('./pages/Notifications'));
const InvitationsPage = lazy(() => import('./pages/InvitationsPage'));
const ScheduleRequestsPage = lazy(() => import('./pages/professional/ScheduleRequestsPage'));
const ProfessionalSettingsPage = lazy(() => import('./pages/professional/ProfessionalSettingsPage'));

// Owner Billing Page — Fase H (2026-04-19)
const BillingPage = lazy(() => import('./pages/owner/BillingPage'));
const SuspendedAccountModal = lazy(() => import('./components/SuspendedAccountModal'));

// Owner Pages (lazy loaded)
// RegisterOwner.jsx deleted 2026-05-06 (zombie — superseded by BusinessOnboardingWizard 2026-04-28).
// /owner/register route redirects to /register?role=owner (legacy campaigns).
const CompanySetup = lazy(() => import('./pages/owner/CompanySetup'));
const SetupComplete = lazy(() => import('./pages/owner/SetupComplete'));
const QuickScheduleWizard = lazy(() => import('./pages/owner/QuickScheduleWizard'));
const DashboardClients = lazy(() => import('./pages/owner/DashboardClients'));
const OwnerClientsPage = lazy(() => import('./pages/owner/OwnerClientsPage'));
const OwnerClientDetailPage = lazy(() => import('./pages/owner/OwnerClientDetailPage'));
// DashboardProfessionals.jsx eliminado — reemplazado por DashboardTeam.jsx (F1-FE-1 Mi equipo, 2026-05-14)
const DashboardTeam = lazy(() => import('./pages/owner/DashboardTeam'));
const DashboardBranches = lazy(() => import('./pages/owner/DashboardBranches'));
const ServicesPage = lazy(() => import('./pages/owner/ServicesPage'));
const RoomScheduleManagement = lazy(() => import('./pages/owner/RoomScheduleManagement'));
const EmergencyAppointmentsPage = lazy(() => import('./pages/owner/EmergencyAppointmentsPage'));
const OwnerWaitlistPage = lazy(() => import('./pages/owner/OwnerWaitlistPage'));
const StrikesPage = lazy(() => import('./pages/owner/StrikesPage'));
const ClientBlocksPage = lazy(() => import('./pages/owner/ClientBlocksPage'));
const CompanySettings = lazy(() => import('./pages/owner/CompanySettings'));
const PlanesPage = lazy(() => import('./pages/owner/PlanesPage'));
const FixedClassesPage = lazy(() => import('./pages/owner/FixedClassesPage'));
const WalkInClientsPage = lazy(() => import('./pages/owner/WalkInClientsPage'));
const SubstitutionsPage = lazy(() => import('./pages/owner/SubstitutionsPage'));
const ManageCompanyWall = lazy(() => import('./pages/owner/ManageCompanyWall'));
const OwnerStatsPage = lazy(() => import('./pages/owner/OwnerStatsPage'));
// R-41: OwnerFinancePage removed — backend not implemented, route hidden pre-launch
const OwnerSummaryPage = lazy(() => import('./pages/owner/OwnerSummaryPage'));
const LoyaltyPage = lazy(() => import('./pages/owner/LoyaltyPage'));
const BookingFormEditorPage = lazy(() => import('./pages/owner/BookingFormEditorPage')); // LF-8: conditional forms editor
const OwnerMembershipPage = lazy(() => import('./pages/owner/OwnerMembershipPage'));
const RemindersSentPage = lazy(() => import('./pages/owner/RemindersSentPage'));
const OwnerDayAgendaPage = lazy(() => import('./pages/owner/OwnerDayAgendaPage'));
const OwnerReviewsPage = lazy(() => import('./pages/owner/OwnerReviewsPage'));
const AdminReviews = lazy(() => import('./pages/admin/AdminReviews'));

// VindaLoader Demo Page (presets from DB)
const VindaLoaderDemo = lazy(() => import('./pages/VindaLoaderDemo'));

// AI Chat Page — public receptionist chat (no auth required)
const AIChatPage = lazy(() => import('./pages/AIChatPage'));

// AI Onboarding Autopilot — owner-only, protected (JWT)
const OnboardingAIPage = lazy(() => import('./pages/owner/OnboardingAIPage'));

// Booking Landing Page (link compartible + QR)
const BookingLandingPage = lazy(() => import('./pages/BookingLandingPage'));

// MercadoPago payment result pages
const PaymentResult = lazy(() => import('./pages/PaymentResult'));
const HelpPage = lazy(() => import('./pages/HelpPage'));
const PricingPage = lazy(() => import('./pages/PricingPage'));
const PrivacyPolicy = lazy(() => import('./pages/legal/PrivacyPolicy'));
const TermsOfService = lazy(() => import('./pages/legal/TermsOfService'));
const AdminFAQsPage = lazy(() => import('./pages/admin/AdminFAQsPage'));
const AdminLayout = lazy(() => import('./components/admin/AdminLayout'));
const AdminDashboard = lazy(() => import('./pages/admin/AdminDashboard'));
const AdminMetricsPage = lazy(() => import('./pages/admin/AdminMetricsPage'));
const AdminFinancePage = lazy(() => import('./pages/admin/AdminFinancePage'));
const AdminCompanies = lazy(() => import('./pages/admin/AdminCompanies'));
const AdminCompanyDetail = lazy(() => import('./pages/admin/AdminCompanyDetail'));
const AdminUsers = lazy(() => import('./pages/admin/AdminUsers'));
const AdminUserDetail = lazy(() => import('./pages/admin/AdminUserDetail'));
const AdminAppointments = lazy(() => import('./pages/admin/AdminAppointments'));
const AdminHealth = lazy(() => import('./pages/admin/AdminHealth'));
const AdminAuditLog = lazy(() => import('./pages/admin/AdminAuditLog'));
const AdminLoadersPage = lazy(() => import('./pages/admin/AdminLoadersPage'));
// W42: discount codes admin page — route was missing (orphan page before 2026-04-25)
const AdminDiscountCodesPage = lazy(() => import('./pages/admin/AdminDiscountCodesPage'));

// Loading fallback component
const PageLoader = () => (
  <div className="app-page-loader">
    <LoadingSpinner />
  </div>
);

/**
 * Hook that fetches billing status once per session for OWNER users.
 * Returns isSuspended=true only when the backend confirms SUSPENDED status.
 *
 * SUSPENDED status triggers modal regardless of route — defense in depth (R-41 pattern).
 * Lazy: only runs when isOwner=true and user is authenticated, avoiding unnecessary
 * calls for CLIENT/PROFESSIONAL sessions.
 */
function useBillingStatus(isOwner, isAuthenticated) {
  const [isSuspended, setIsSuspended] = useState(false);
  // Use ref to prevent double-fetch in React Strict Mode
  const fetchedRef = useRef(false);

  useEffect(() => {
    if (!isOwner || !isAuthenticated || fetchedRef.current) return;
    fetchedRef.current = true;

    ownerBillingAPI.getStatus()
      .then((res) => {
        if (res?.data?.status === 'SUSPENDED') {
          setIsSuspended(true);
        }
      })
      .catch(() => {
        // Silently ignore — billing status is non-critical for non-SUSPENDED users.
        // If the call fails, we default to NOT showing the modal (safe degradation).
      });
  }, [isOwner, isAuthenticated]);

  // Expose setter so BillingPage can clear suspended state after reactivation
  return { isSuspended, setIsSuspended };
}

/**
 * Banner que aparece cuando el WebSocket está desconectado por más de 5 segundos.
 * Informa al usuario que las notificaciones en tiempo real están intentando reconectarse.
 */
const ReconnectBanner = () => {
  const { isReconnecting } = useNotifications();
  if (!isReconnecting) return null;
  return (
    <div className="app-reconnect-banner">
      <span className="app-reconnect-dot" />
      Reconectando…
    </div>
  );
};

const AppRoutes = () => {
  const { isAuthenticated, isProfessional, isClient, isOwner } = useAuth();
  const location = useLocation();

  // SUSPENDED status triggers modal regardless of route — defense in depth (R-41 pattern).
  // useBillingStatus only fires for OWNER sessions.
  const { isSuspended } = useBillingStatus(isOwner, isAuthenticated);
  const [toasts, setToasts] = useState([]);
  const [confirmState, setConfirmState] = useState(null);

  // OR-06 AAIP compliance: show cookie banner if user has never given consent.
  // hasDecided() reads localStorage — false on first visit or after version bump (CONSENT_VERSION).
  const [showCookieBanner, setShowCookieBanner] = useState(() => !hasDecided());

  // OR-07 Ley 25.326 Art 5.2: listen for 412 LEGAL_REACCEPT_REQUIRED from httpClient.
  // When the interceptor emits vinda:legal-reaccept-required, show the blocking modal.
  // The event carries a resolver() that, when called, retries the original failed request.
  const [legalReacceptResolver, setLegalReacceptResolver] = useState(null);

  useEffect(() => {
    const handleLegalReaccept = (event) => {
      setLegalReacceptResolver(() => event.detail.resolver);
    };
    window.addEventListener('vinda:legal-reaccept-required', handleLegalReaccept);
    return () => window.removeEventListener('vinda:legal-reaccept-required', handleLegalReaccept);
  }, []);

  // FIX-F1: AAIP compliance — "Gestionar cookies" in Footer dispatches this event.
  // clearConsent() already removes localStorage key; this resets state so banner re-mounts.
  // Uses document (not window) for consistency with Footer dispatch target.
  useEffect(() => {
    const handleReopenBanner = () => setShowCookieBanner(true);
    document.addEventListener('vinda:reopen-cookie-banner', handleReopenBanner);
    return () => document.removeEventListener('vinda:reopen-cookie-banner', handleReopenBanner);
  }, []);

  // Rutas donde NO se debe mostrar el Navbar (páginas públicas de autenticación)
  // /vinda-loader removed from hideNavbarRoutes — now protected (ADMINISTRATOR), should show navbar
  // /owner/create-business hides navbar so the wizard owns the screen (post-refactor 2026-05-06).
  const hideNavbarRoutes = ['/login', '/register', '/owner/create-business', '/owner/register', '/ayuda', '/forgot-password', '/reset-password', '/verify-email', '/pricing', '/privacy', '/terms'];
  const isAIChatPath = location.pathname.startsWith('/ai-chat/');
  const isSetupAIPath = location.pathname === '/owner/setup-ai';
  // Solo mostrar navbar si está autenticado Y no está en una ruta de autenticación
  const isInvitePath = location.pathname.startsWith('/invite/');
  const shouldShowNavbar =
    isAuthenticated && !hideNavbarRoutes.includes(location.pathname) && !isInvitePath && !isAIChatPath && !isSetupAIPath;
  const shouldShowFooter = shouldShowNavbar || location.pathname === '/ayuda';

  React.useEffect(() => {
    initShowToast((message, type, duration) => {
      const id = Date.now();
      setToasts((prev) => [...prev, { id, message, type, duration }]);
      setTimeout(() => {
        setToasts((prev) => prev.filter((toast) => toast.id !== id));
      }, duration);
    });

    initShowConfirm((message, options) =>
      new Promise((resolve) => {
        setConfirmState({ message, options, resolve });
      })
    );
  }, []);

  const removeToast = (id) => {
    setToasts((prev) => prev.filter((toast) => toast.id !== id));
  };

  const handleConfirm = (result) => {
    if (confirmState?.resolve) confirmState.resolve(result);
    setConfirmState(null);
  };

  const { showLinkModal, closeLinkModal } = useWalkInLinkCheck(isAuthenticated, isClient);

  return (
    <>
      {shouldShowNavbar && <Navbar />}
      <ReconnectBanner />
      <div className="app-shell">
        <main className="app-shell__main">
          <Suspense fallback={<PageLoader />}>
            <Routes>
          {/* Public Routes */}
          <Route path="/" element={<PublicHomeRoute />} />
          {/* Admin-only tool: ProtectedRoute prevents public enumeration of loader presets (R-41) */}
          <Route
            path="/vinda-loader"
            element={
              <ProtectedRoute requiredRole="ADMINISTRATOR">
                <VindaLoaderDemo />
              </ProtectedRoute>
            }
          />
          {/* AI Receptionist — public chat interface, no login required */}
          <Route path="/ai-chat/:companySlug" element={<AIChatPage />} />

          {/* Unified Auth Routes */}
          {/* /register is the SINGLE public registration entry — consumer flow.
              Owner creation is post-login at /owner/create-business; /registro-negocio route ELIMINATED 2026-05-06. */}
          <Route path="/register" element={<UnifiedRegister />} />
          <Route path="/login" element={<Login />} />
          <Route path="/forgot-password" element={<ForgotPassword />} />
          <Route path="/reset-password" element={<ResetPassword />} />
          <Route path="/verify-email" element={<VerifyEmail />} />

          {/* Legacy redirects: deep-links / external campaigns may still target old URLs.
              Preserve any existing query params on /owner/register by appending role=owner. */}
          <Route path="/owner/register" element={<Navigate to="/register?role=owner" replace />} />
          <Route path="/consumer/register" element={<Navigate to="/register" replace />} />

          {/* Owner Routes */}
          {/* /owner/create-business — protected wizard for CLIENT users that want to register a business
              (CEO 2026-05-06 refactor: replaced public /registro-negocio).
              ProtectedRoute (no requiredRole) redirects unauthenticated users to /login.
              Backend enforces email-verified + no-existing-OWNER-company on POST. Frontend is pre-flight UX only. */}
          <Route
            path="/owner/create-business"
            element={
              <ProtectedRoute>
                <BusinessOnboardingWizard />
              </ProtectedRoute>
            }
          />
          {/* Legacy redirect: /owner/company-setup → /owner/create-business (CEO 2026-05-06 refactor).
              Preserved so any bookmarked/hardcoded links from Dashboard / ProtectedRoute fallbacks still work. */}
          <Route path="/owner/company-setup" element={<Navigate to="/owner/create-business" replace />} />
          <Route path="/owner/setup-complete" element={<SetupComplete />} />
          <Route
            path="/owner/setup-ai"
            element={
              <ProtectedRoute requiredRole={['OWNER']}>
                <OnboardingAIPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/owner/quick-schedule"
            element={
              <ProtectedRoute requiredRole={['OWNER', 'SUPERVISOR']}>
                <QuickScheduleWizard />
              </ProtectedRoute>
            }
          />

          <Route
            path="/owner/home"
            element={
              <ProtectedRoute requiredRole={['OWNER', 'SUPERVISOR']}>
                <OwnerSummaryPage />
              </ProtectedRoute>
            }
          />
          
          {/* MIS-003: Owner Day Agenda */}
          <Route
            path="/owner/agenda"
            element={
              <ProtectedRoute requiredRole={['OWNER', 'SUPERVISOR']}>
                <OwnerDayAgendaPage />
              </ProtectedRoute>
            }
          />

          {/* Owner/Supervisor Dashboard Routes - Protected */}
          <Route
            path="/dashboard/clients"
            element={
              <ProtectedRoute requiredRole={['OWNER', 'SUPERVISOR']}>
                <OwnerClientsPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/dashboard/clients/:clientId"
            element={
              <ProtectedRoute requiredRole={['OWNER', 'SUPERVISOR']}>
                <OwnerClientDetailPage />
              </ProtectedRoute>
            }
          />
          {/* /dashboard/strikes removed — legacy artifact pointing to wrong component; canonical route is /owner/strikes */}
          <Route
            path="/dashboard/professionals"
            element={
              <ProtectedRoute requiredRole={['OWNER', 'SUPERVISOR']}>
                {/* F1-FE-1: DashboardProfessionals renombrado a DashboardTeam ("Mi equipo") 2026-05-14 */}
                <DashboardTeam />
              </ProtectedRoute>
            }
          />
          <Route
            path="/dashboard/branches"
            element={
              <ProtectedRoute requiredRole={['OWNER', 'SUPERVISOR']}>
                <DashboardBranches />
              </ProtectedRoute>
            }
          />
          <Route
            path="/dashboard/services"
            element={
              <ProtectedRoute requiredRole={['OWNER']}>
                <ServicesPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/owner/branches/:branchId/rooms/:roomId/schedule"
            element={
              <ProtectedRoute requiredRole={['OWNER', 'SUPERVISOR']}>
                <RoomScheduleManagement />
              </ProtectedRoute>
            }
          />
          <Route
            path="/dashboard/emergency-appointments"
            element={
              <ProtectedRoute requiredRole={['OWNER', 'SUPERVISOR']}>
                <EmergencyAppointmentsPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/dashboard/waitlist"
            element={
              <ProtectedRoute requiredRole={['OWNER', 'SUPERVISOR']}>
                <OwnerWaitlistPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/owner/strikes"
            element={
              <ProtectedRoute requiredRole={['OWNER', 'SUPERVISOR']}>
                <StrikesPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/owner/client-blocks"
            element={
              <ProtectedRoute requiredRole={['OWNER', 'SUPERVISOR']}>
                <ClientBlocksPage />
              </ProtectedRoute>
            }
          />
          {/* Company settings: OWNER y SUPERVISOR (supervisores gestionan ausencias) */}
          <Route
            path="/owner/company-settings"
            element={
              <ProtectedRoute requiredRole={['OWNER', 'SUPERVISOR']}>
                <CompanySettings />
              </ProtectedRoute>
            }
          />
          <Route
            path="/owner/planes"
            element={
              <ProtectedRoute requiredRole={['OWNER', 'SUPERVISOR']}>
                <PlanesPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/owner/loyalty"
            element={
              <ProtectedRoute requiredRole={['OWNER', 'SUPERVISOR']}>
                <LoyaltyPage />
              </ProtectedRoute>
            }
          />
          {/* LF-8: conditional forms editor — owner configures pre-booking questions */}
          <Route
            path="/owner/booking-form"
            element={
              <ProtectedRoute requiredRole={['OWNER', 'SUPERVISOR']}>
                <BookingFormEditorPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/owner/memberships"
            element={
              <ProtectedRoute requiredRole={['OWNER', 'SUPERVISOR']}>
                <OwnerMembershipPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/owner/fixed-classes"
            element={
              <ProtectedRoute requiredRole={['OWNER', 'SUPERVISOR']}>
                <FixedClassesPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/owner/walk-in-clients"
            element={
              <ProtectedRoute requiredRole={['OWNER', 'SUPERVISOR']}>
                <WalkInClientsPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/owner/substitutions"
            element={
              <ProtectedRoute requiredRole={['OWNER', 'SUPERVISOR']}>
                <SubstitutionsPage />
              </ProtectedRoute>
            }
          />
          {/* /dashboard/company-wall removed — duplicate of /owner/company-wall; nav links use /owner/ path */}
          <Route
            path="/owner/company-wall"
            element={
              <ProtectedRoute requiredRole={['OWNER']}>
                <ManageCompanyWall />
              </ProtectedRoute>
            }
          />
          <Route
            path="/owner/stats"
            element={
              <ProtectedRoute requiredRole={['OWNER', 'SUPERVISOR']}>
                <OwnerStatsPage />
              </ProtectedRoute>
            }
          />
          {/* R-41: /owner/finance route removed — backend not implemented, hidden pre-launch */}
          <Route
            path="/owner/reminders-sent"
            element={
              <ProtectedRoute requiredRole={['OWNER', 'SUPERVISOR']}>
                <RemindersSentPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/owner/reviews"
            element={
              <ProtectedRoute requiredRole={['OWNER', 'SUPERVISOR']}>
                <OwnerReviewsPage />
              </ProtectedRoute>
            }
          />
          {/* Fase H: billing self-service — OWNER only (billing is owner-exclusive) */}
          <Route
            path="/owner/billing"
            element={
              <ProtectedRoute requiredRole={['OWNER']}>
                <BillingPage />
              </ProtectedRoute>
            }
          />

          {/* Notifications - Available to all authenticated users */}
          <Route
            path="/notifications"
            element={
              <ProtectedRoute>
                <Notifications />
              </ProtectedRoute>
            }
          />

          {/* Invitations - Available to all authenticated users */}
          <Route
            path="/invitations"
            element={
              <ProtectedRoute>
                <InvitationsPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/invitations/:id"
            element={
              <ProtectedRoute>
                <InvitationsPage />
              </ProtectedRoute>
            }
          />
          
          {/* Schedule Requests - Professional */}
          <Route
            path="/professional/schedule-requests"
            element={
              <ProtectedRoute requiredRole="PROFESSIONAL">
                <ScheduleRequestsPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/professional/schedule-requests/:id"
            element={
              <ProtectedRoute requiredRole="PROFESSIONAL">
                <ScheduleRequestsPage />
              </ProtectedRoute>
            }
          />

          {/* Public Routes */}
          <Route path="/professionals" element={<ProfessionalsList />} />
          <Route path="/professionals/:id" element={<ProfessionalPublicProfile />} />
          
          {/* Public Companies Routes */}
          <Route path="/companies" element={<CompaniesList />} />
          <Route path="/companies/:id" element={<CompanyPublicProfile />} />
          <Route path="/company/:id" element={<CompanyPublicProfile />} />
          <Route path="/companies/:companyId/planes" element={
            <ProtectedRoute requiredRole="CLIENT">
              <ClientPlanesPage />
            </ProtectedRoute>
          } />

          {/* Booking Landing — link compartible y QR */}
          <Route path="/reservar/:companyId" element={<BookingLandingPage />} />
          <Route path="/reservar/:companyId/sucursal/:branchId" element={<BookingLandingPage />} />

          {/* MercadoPago Checkout Pro redirect-back pages (public — MP redirects here) */}
          <Route path="/booking/payment/success" element={<PaymentResult result="success" />} />
          <Route path="/booking/payment/failure" element={<PaymentResult result="failure" />} />
          <Route path="/booking/payment/pending" element={<PaymentResult result="pending" />} />
          {/* P0 LF-2: remaining-balance callback routes — detected missing by smoke-test-plan 2026-05-08.
              Without these, client paying 65% saldo → MP redirects → 404 broken screen.
              Backend RemainingPaymentLinkServiceImpl lines 120-122 hardcodes these exact URLs. */}
          <Route path="/booking/payment/remaining/success" element={<PaymentResult result="success" paymentType="remaining" />} />
          <Route path="/booking/payment/remaining/failure" element={<PaymentResult result="failure" paymentType="remaining" />} />
          <Route path="/booking/payment/remaining/pending" element={<PaymentResult result="pending" paymentType="remaining" />} />
          
          {/* Unified Search Route (NEW) */}
          <Route path="/search" element={<UnifiedSearchPage />} />
          <Route path="/ayuda" element={<HelpPage />} />
          <Route path="/pricing" element={<PricingPage />} />
          <Route path="/privacy" element={<PrivacyPolicy />} />
          <Route path="/terms" element={<TermsOfService />} />

          {/* Invitación amigos (pública) — Fase B */}
          <Route path="/invite/:token" element={<InviteLandingPage />} />
          {/* Admin routes — nested under AdminLayout with sidebar */}
          <Route
            path="/admin"
            element={
              <ProtectedRoute requiredRole="ADMINISTRATOR">
                <AdminLayout />
              </ProtectedRoute>
            }
          >
            <Route index element={<AdminDashboard />} />
            <Route path="metrics" element={<AdminMetricsPage />} />
            <Route path="finance" element={<AdminFinancePage />} />
            <Route path="companies" element={<AdminCompanies />} />
            <Route path="companies/:id" element={<AdminCompanyDetail />} />
            <Route path="users" element={<AdminUsers />} />
            <Route path="users/:id" element={<AdminUserDetail />} />
            <Route path="appointments" element={<AdminAppointments />} />
            <Route path="health" element={<AdminHealth />} />
            <Route path="audit-log" element={<AdminAuditLog />} />
            <Route path="faqs" element={<AdminFAQsPage />} />
            <Route path="reviews" element={<AdminReviews />} />
            <Route path="loaders" element={<AdminLoadersPage />} />
            {/* W42: discount codes management — route was missing, page was orphaned */}
            <Route path="discount-codes" element={<AdminDiscountCodesPage />} />
          </Route>
          <Route path="/request-appointment" element={<Navigate to="/search" replace />} />
          
          {/* client Routes - Appointment Selection */}
          <Route
            path="/client/select-slot/:id"
            element={
              <ProtectedRoute requiredRole="CLIENT">
                <SelectAppointmentSlot />
              </ProtectedRoute>
            }
          />
          <Route
            path="/client/companies/:companyId/branches/:branchId/rooms/:roomId/select-slot"
            element={
              <ProtectedRoute requiredRole="CLIENT">
                <SelectAppointmentSlot />
              </ProtectedRoute>
            }
          />

          {/* Professional Routes */}
          <Route
            path="/professional/company-setup"
            element={
              <ProtectedRoute requiredRole="PROFESSIONAL">
                <ProfessionalCompanySetup />
              </ProtectedRoute>
            }
          />
          <Route
            path="/professional/my-week"
            element={
              <ProtectedRoute requiredRole="PROFESSIONAL">
                <MyWeekSchedule />
              </ProtectedRoute>
            }
          />
          <Route
            path="/professional/schedule"
            element={
              <ProtectedRoute requiredRole="PROFESSIONAL">
                <AgendaDayView />
              </ProtectedRoute>
            }
          />
          {/* /professional/agenda — alias for /professional/schedule; guards unauthenticated access */}
          <Route
            path="/professional/agenda"
            element={
              <ProtectedRoute requiredRole="PROFESSIONAL">
                <AgendaDayView />
              </ProtectedRoute>
            }
          />
          <Route
            path="/professional/absences"
            element={
              <ProtectedRoute requiredRole="PROFESSIONAL">
                <ProfessionalAbsencesPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/professional/chat"
            element={
              <ProtectedRoute requiredRole="PROFESSIONAL">
                <ProfessionalChatPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/professional/stats"
            element={
              <ProtectedRoute requiredRole="PROFESSIONAL">
                <ProfessionalStatsPage />
              </ProtectedRoute>
            }
          />
          {/* LF-7 Q4=A: Mis cobros del profesional empleado (modelo Laura 2026-05-16) */}
          <Route
            path="/professional/payouts"
            element={
              <ProtectedRoute requiredRole="PROFESSIONAL">
                <MyPayoutsPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/professional/schedule/config"
            element={
              <ProtectedRoute requiredRole="PROFESSIONAL">
                <ScheduleConfig />
              </ProtectedRoute>
            }
          />
          <Route
            path="/professional/clients"
            element={
              <ProtectedRoute requiredRole="PROFESSIONAL">
                <ClientsList />
              </ProtectedRoute>
            }
          />
          <Route
            path="/professional/clients/:id"
            element={
              <ProtectedRoute requiredRole="PROFESSIONAL">
                <ClientDetail />
              </ProtectedRoute>
            }
          />
          {/* Professional settings (integrations, etc.) */}
          <Route
            path="/professional/settings"
            element={
              <ProtectedRoute requiredRole="PROFESSIONAL">
                <ProfessionalSettingsPage />
              </ProtectedRoute>
            }
          />
          {/* /settings/integrations — backend GCal OAuth callback redirects here with ?gcal=success|error */}
          <Route
            path="/settings/integrations"
            element={
              <ProtectedRoute requiredRole="PROFESSIONAL">
                <ProfessionalSettingsPage />
              </ProtectedRoute>
            }
          />

          {/* Chat personal (todos los usuarios) */}
          <Route
            path="/chat"
            element={
              <ProtectedRoute>
                <ChatPage />
              </ProtectedRoute>
            }
          />

          {/* Chat del negocio (owner/supervisor) — chats de sus sucursales */}
          <Route
            path="/owner/chat"
            element={
              <ProtectedRoute requiredRole={['OWNER', 'SUPERVISOR']}>
                <OwnerChatPage />
              </ProtectedRoute>
            }
          />

          {/* client Routes */}
          <Route
            path="/client/profile"
            element={
              <ProtectedRoute requiredRole="CLIENT">
                <ClientProfile />
              </ProtectedRoute>
            }
          />
          {/* MIS TURNOS removed from nav — redirect old links to /client/agenda */}
          <Route
            path="/client/appointments"
            element={<Navigate to="/client/agenda" replace />}
          />
          <Route
            path="/client/agenda"
            element={
              <ProtectedRoute requiredRole={['CLIENT', 'PROFESSIONAL', 'OWNER']}>
                <AgendaView />
              </ProtectedRoute>
            }
          />
          <Route
            path="/client/calendar-colors"
            element={
              <ProtectedRoute requiredRole={['CLIENT', 'PROFESSIONAL', 'OWNER']}>
                <CalendarColorSettingsPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/client/account"
            element={
              <ProtectedRoute>
                <AccountSettingsPage />
              </ProtectedRoute>
            }
          />
          <Route path="/client/request-appointment" element={<Navigate to="/search" replace />} />
          <Route
            path="/client/family-members"
            element={
              <ProtectedRoute requiredRole={['CLIENT', 'PROFESSIONAL', 'OWNER']}>
                <FamilyMembersPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/client/friends"
            element={
              <ProtectedRoute requiredRole={['CLIENT', 'PROFESSIONAL', 'OWNER']}>
                <FriendsPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/client/coordination"
            element={
              <ProtectedRoute requiredRole={['CLIENT', 'PROFESSIONAL', 'OWNER']}>
                <CoordinationListPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/client/coordination/:sessionId"
            element={
              <ProtectedRoute requiredRole={['CLIENT', 'PROFESSIONAL', 'OWNER']}>
                <CoordinationSessionPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/client/waitlists"
            element={
              <ProtectedRoute requiredRole={['CLIENT', 'PROFESSIONAL', 'OWNER']}>
                <MyWaitlists />
              </ProtectedRoute>
            }
          />
          <Route
            path="/client/feed"
            element={
              <ProtectedRoute requiredRole={['CLIENT', 'PROFESSIONAL', 'OWNER']}>
                <ClientFeedPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/client/credits"
            element={
              <ProtectedRoute requiredRole="CLIENT">
                <ClientMisCreditosPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/client/fixed-classes"
            element={
              <ProtectedRoute requiredRole="CLIENT">
                <ClientClasesFijasPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/client/loyalty"
            element={
              <ProtectedRoute requiredRole="CLIENT">
                <ClientLoyaltyPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/client/memberships"
            element={
              <ProtectedRoute requiredRole="CLIENT">
                <ClientMembershipPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/client/memberships/:membershipId"
            element={
              <ProtectedRoute requiredRole="CLIENT">
                <ClientMembershipDetailPage />
              </ProtectedRoute>
            }
          />

          {/* Consumer Routes — Batch 2 D Consumer Permissions + Signup Flow (Worker I 2026-04-20) */}
          {/* /consumer/register superseded by unified /register on 2026-04-25; redirect lives above (line ~330).
              OTP verify route preserved — used by legacy phone-first flow until full sunset. */}
          <Route path="/consumer/verify-otp" element={<PhoneOtpVerify />} />
          {/* Protected consumer home — CLIENT role required */}
          <Route
            path="/consumer/home"
            element={
              <ProtectedRoute requiredRole="CLIENT">
                <ConsumerHome />
              </ProtectedRoute>
            }
          />
          <Route
            path="/consumer/businesses"
            element={
              <ProtectedRoute requiredRole="CLIENT">
                <MyBusinesses />
              </ProtectedRoute>
            }
          />
          <Route
            path="/consumer/permissions/:username"
            element={
              <ProtectedRoute requiredRole="CLIENT">
                <BusinessPermissions />
              </ProtectedRoute>
            }
          />

          {/* 404 */}
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
          </Suspense>
        </main>
        {shouldShowFooter && <Footer />}
      </div>
      {showLinkModal && (
        <Suspense fallback={null}>
          <WalkInLinkModal isOpen={showLinkModal} onClose={closeLinkModal} />
        </Suspense>
      )}
      {confirmState && (
        <ConfirmDialog
          message={confirmState.message}
          options={confirmState.options}
          onConfirm={() => handleConfirm(true)}
          onCancel={() => handleConfirm(false)}
        />
      )}
      <ToastContainer toasts={toasts} removeToast={removeToast} />
      {/* VINDA AI FAB — visible for all users (authenticated or not).
          Hidden on /owner/setup-ai (that page has its own AI chat UI).
          Unauthenticated users can browse; booking triggers inline registration. */}
      {!isSetupAIPath && (
        <Suspense fallback={null}>
          <VindaAIFab />
        </Suspense>
      )}
      {/* Hard block per D3 2026-04-19 — no grace period, login allowed but all owner UI
          gated behind this modal until payment resolves. Only shown for SUSPENDED owners.
          /owner/billing itself still reachable — the reactivate CTA navigates there. */}
      {isSuspended && location.pathname !== '/owner/billing' && (
        <Suspense fallback={null}>
          <SuspendedAccountModal />
        </Suspense>
      )}
      {/* OR-06 AAIP compliance: cookie consent banner shown when no prior decision exists.
          z-index 9999 (in CookieBanner.css) sits above all modals and overlays.
          onDecision hides the banner after user saves any preference. */}
      {showCookieBanner && (
        <CookieBanner onDecision={() => setShowCookieBanner(false)} />
      )}
      {/* OR-07 Ley 25.326 Art 5.2: legal re-acceptance blocking modal.
          Shown when backend returns 412 LEGAL_REACCEPT_REQUIRED.
          resolver retries the original failed request after re-acceptance. */}
      {legalReacceptResolver && (
        <LegalReacceptModal
          onAccepted={() => {
            legalReacceptResolver();
            setLegalReacceptResolver(null);
          }}
        />
      )}
    </>
  );
};

function App() {
  // [UX-LOCK] Dark mode default — CEO-approved, Phase 1 UI migration 2026-04-08
  useEffect(() => {
    initTheme();
  }, []);

  // [UX-LOCK] Splash Variante B "Ultra dark + Glow sky" — CEO eligió 2026-05-17.
  // Solo se muestra una vez por sesión de navegación (mount de App).
  // SplashScreen se unmonta automáticamente después de 2.5s + 400ms fade-out.
  const [splashDone, setSplashDone] = useState(false);

  return (
    <ErrorBoundary>
      {/* Splash se renderiza FUERA del Router para cubrir toda la pantalla
          antes de que cualquier route/provider cargue. */}
      {!splashDone && <SplashScreen onDone={() => setSplashDone(true)} />}
      <Router
        future={{
          v7_startTransition: true,
          v7_relativeSplatPath: true,
        }}
      >
        <AuthProvider>
          <ProfessionalProvider>
            <ClientProvider>
              <CalendarColorProvider>
                <FamilyProvider>
                  <FriendsProvider>
                    <NotificationProvider>
                      <VindaAIContextProvider>
                        <ErrorBoundary>
                          <AppRoutes />
                        </ErrorBoundary>
                      </VindaAIContextProvider>
                    </NotificationProvider>
                  </FriendsProvider>
                </FamilyProvider>
              </CalendarColorProvider>
            </ClientProvider>
          </ProfessionalProvider>
        </AuthProvider>
      </Router>
    </ErrorBoundary>
  );
}

export default App;
