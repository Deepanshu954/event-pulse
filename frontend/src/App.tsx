import { Suspense, lazy, useEffect, type ReactNode } from 'react';
import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { Toaster } from 'sonner';
import { ErrorBoundary } from '@/components/feedback/ErrorBoundary';
import { PageSkeleton } from '@/components/feedback/FeedbackStates';
import { AppShell } from '@/components/layout/AppShell';
import { AdminRoute, GuestRoute, ProtectedRoute } from '@/features/auth/components/AuthRouteGuards';
import { hydrateSessionOnBoot } from '@/lib/apiClient';
import { hasSessionHint, useAuthStore } from '@/features/auth/store/useAuthStore';

const LoginPage = lazy(() => import('@/features/auth/pages/LoginPage'));
const RegisterPage = lazy(() => import('@/features/auth/pages/RegisterPage'));
const EventsDashboardPage = lazy(() => import('@/features/events/pages/EventsDashboardPage'));
const MyBookingsPage = lazy(() => import('@/features/bookings/pages/MyBookingsPage'));
const AdminDashboardPage = lazy(() => import('@/features/admin/pages/AdminDashboardPage'));
const NotFoundPage = lazy(() => import('@/app/NotFoundPage'));

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      retry: 1,
      staleTime: 30_000,
      refetchOnWindowFocus: false,
    },
  },
});

function SessionBootstrapper({ children }: { children: ReactNode }) {
  const isHydrated = useAuthStore((state) => state.isHydrated);

  useEffect(() => {
    if (hasSessionHint()) {
      // Preload primary authenticated route bundle concurrently with token refresh.
      void import('@/features/events/pages/EventsDashboardPage');
    }
    void hydrateSessionOnBoot();
  }, []);

  if (!isHydrated) {
    return (
      <div className="mx-auto max-w-6xl p-6">
        <PageSkeleton />
      </div>
    );
  }

  return <>{children}</>;
}

export function AppRoutes() {
  return (
    <Suspense
      fallback={
        <div className="mx-auto max-w-6xl p-6">
          <PageSkeleton />
        </div>
      }
    >
      <Routes>
        <Route element={<GuestRoute />}>
          <Route path="/login" element={<LoginPage />} />
          <Route path="/register" element={<RegisterPage />} />
        </Route>

        <Route element={<ProtectedRoute />}>
          <Route element={<AppShell />}>
            <Route path="/" element={<Navigate to="/events" replace />} />
            <Route path="/events" element={<EventsDashboardPage />} />
            <Route path="/bookings" element={<MyBookingsPage />} />
            <Route element={<AdminRoute />}>
              <Route path="/admin" element={<AdminDashboardPage />} />
            </Route>
          </Route>
        </Route>

        <Route path="*" element={<NotFoundPage />} />
      </Routes>
    </Suspense>
  );
}

export default function App() {
  return (
    <ErrorBoundary>
      <QueryClientProvider client={queryClient}>
        <BrowserRouter>
          <SessionBootstrapper>
            <AppRoutes />
          </SessionBootstrapper>
        </BrowserRouter>
        <Toaster position="bottom-right" richColors closeButton />
      </QueryClientProvider>
    </ErrorBoundary>
  );
}
