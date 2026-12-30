import { lazy, Suspense } from 'react';
import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom';
import { useAuth } from './contexts/AuthContext';
import { AuthProvider } from './contexts/AuthProvider';
import { Toaster } from 'react-hot-toast';
import Layout from './components/Layout';
import HomePage from './pages/HomePage';
import EventsPage from './pages/EventsPage';
import LoginPage from './pages/LoginPage';
import './index.css';
import './responsive.css';

const EventDetailPage = lazy(() => import('./pages/EventDetailPage'));
const RegisterPage = lazy(() => import('./pages/RegisterPage'));
const RegisterOrganizerPage = lazy(() => import('./pages/RegisterOrganizerPage'));
const ProfilePage = lazy(() => import('./pages/ProfilePage'));
const MyBookingsPage = lazy(() => import('./pages/MyBookingsPage'));
const BookingDetailPage = lazy(() => import('./pages/BookingDetailPage'));
const VerifyEmailPage = lazy(() => import('./pages/VerifyEmailPage'));
const ForgotPasswordPage = lazy(() => import('./pages/ForgotPasswordPage'));
const ResetPasswordPage = lazy(() => import('./pages/ResetPasswordPage'));
const PaymentResultPage = lazy(() => import('./pages/PaymentResultPage'));
const FavoritesPage = lazy(() => import('./pages/FavoritesPage'));
const SupportPage = lazy(() => import('./pages/SupportPage'));
const AdminPage = lazy(() => import('./pages/admin/AdminPage'));
const AdminEventsPage = lazy(() => import('./pages/admin/AdminEventsPage'));
const AdminCheckInPage = lazy(() => import('./pages/admin/AdminCheckInPage'));
const AdminBookingsPage = lazy(() => import('./pages/admin/AdminBookingsPage'));
const AdminVenuesPage = lazy(() => import('./pages/admin/AdminVenuesPage'));
const AdminUsersPage = lazy(() => import('./pages/admin/AdminUsersPage'));
const AdminOrganizerRequestsPage = lazy(() => import('./pages/admin/AdminOrganizerRequestsPage'));
const AdminSettingsPage = lazy(() => import('./pages/admin/AdminSettingsPage'));
const AdminPaymentsPage = lazy(() => import('./pages/admin/AdminPaymentsPage'));
const EventFinancePage = lazy(() => import('./pages/admin/EventFinancePage'));
const AdminCancellationRequestsPage = lazy(() => import('./pages/admin/AdminCancellationRequestsPage'));
const ManagerEventStatsPage = lazy(() => import('./pages/admin/ManagerEventStatsPage'));
const DashboardHome = lazy(() => import('./pages/admin/DashboardHome'));

function PrivateRoute({ children }) {
  const { user, loading } = useAuth();
  if (loading) return <div className="spinner" />;
  return user ? children : <Navigate to="/login" />;
}

function AdminOnly({ children }) {
  const { isAdmin } = useAuth();
  return isAdmin ? children : <Navigate to="/admin" replace />;
}

function App() {
  return (
    <AuthProvider>
      <BrowserRouter>
        <Toaster position="top-right" toastOptions={{
          style: { background: '#1a1a3e', color: '#fff', border: '1px solid #2a2a4a' },
          success: { iconTheme: { primary: '#00b894', secondary: '#fff' } },
          error: { iconTheme: { primary: '#e17055', secondary: '#fff' } },
        }} />
        <Suspense fallback={<div className="spinner" role="status" aria-label="Đang tải trang" />}>
          <Routes>
            {/* Auth pages (no navbar/footer) */}
            <Route path="/login" element={<LoginPage />} />
            <Route path="/register" element={<RegisterPage />} />
            <Route path="/register-organizer" element={<PrivateRoute><RegisterOrganizerPage /></PrivateRoute>} />
            <Route path="/profile" element={<PrivateRoute><ProfilePage /></PrivateRoute>} />
            <Route path="/verify-email" element={<VerifyEmailPage />} />
            <Route path="/forgot-password" element={<ForgotPasswordPage />} />
            <Route path="/reset-password" element={<ResetPasswordPage />} />
            <Route path="/payment-result" element={<PaymentResultPage />} />

            {/* Main layout */}
            <Route element={<Layout />}>
              <Route path="/" element={<HomePage />} />
              <Route path="/events" element={<EventsPage />} />
              <Route path="/events/:id" element={<EventDetailPage />} />
              <Route path="/bookings" element={<PrivateRoute><MyBookingsPage /></PrivateRoute>} />
              <Route path="/bookings/:id" element={<PrivateRoute><BookingDetailPage /></PrivateRoute>} />
              <Route path="/favorites" element={<PrivateRoute><FavoritesPage /></PrivateRoute>} />
              <Route path="/help" element={<SupportPage topic="help" />} />
              <Route path="/privacy" element={<SupportPage topic="privacy" />} />
              <Route path="/terms" element={<SupportPage topic="terms" />} />
            </Route>

            {/* Admin layout */}
            <Route path="/admin" element={<AdminPage />}>
              <Route index element={<DashboardHome />} />
              <Route path="events" element={<AdminEventsPage />} />
              <Route path="check-in" element={<AdminCheckInPage />} />
              <Route path="events/:eventId/stats" element={<ManagerEventStatsPage />} />
              <Route path="bookings" element={<AdminBookingsPage />} />
              <Route path="venues" element={<AdminOnly><AdminVenuesPage /></AdminOnly>} />
              <Route path="users" element={<AdminOnly><AdminUsersPage /></AdminOnly>} />
              <Route path="organizer-requests" element={<AdminOnly><AdminOrganizerRequestsPage /></AdminOnly>} />
              <Route path="settings" element={<AdminOnly><AdminSettingsPage /></AdminOnly>} />
              <Route path="payments" element={<AdminOnly><AdminPaymentsPage /></AdminOnly>} />
              <Route path="finance" element={<EventFinancePage />} />
              <Route path="cancellation-requests" element={<AdminCancellationRequestsPage />} />
            </Route>

            <Route path="*" element={<Navigate to="/" />} />
          </Routes>
        </Suspense>
      </BrowserRouter>
    </AuthProvider>
  );
}

export default App;
