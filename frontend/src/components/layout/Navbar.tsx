import { useState } from 'react';
import { NavLink, useNavigate } from 'react-router-dom';
import { useQueryClient } from '@tanstack/react-query';
import { Calendar, LogOut, Menu, Shield, Ticket, TicketCheck, X } from 'lucide-react';
import { toast } from 'sonner';
import { useAuthStore } from '@/features/auth/store/useAuthStore';
import { authApi } from '@/features/auth/api/authApi';
import { Badge } from '@/components/ui/Badge';
import { Button } from '@/components/ui/Button';

export function Navbar() {
  const user = useAuthStore((state) => state.user);
  const clearSession = useAuthStore((state) => state.clearSession);
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);

  const handleLogout = async () => {
    try {
      await authApi.logout();
    } catch {
      // Clear local session even if cookie was already absent
    } finally {
      navigate('/login', { replace: true, state: null });
      clearSession();
      queryClient.clear();
      toast.success('Signed out');
    }
  };

  const navLinkClass = ({ isActive }: { isActive: boolean }) =>
    `inline-flex items-center gap-2 rounded-lg px-3 py-2 text-sm font-semibold transition-colors ${
      isActive
        ? 'bg-indigo-50 text-indigo-700'
        : 'text-slate-600 hover:bg-slate-100 hover:text-slate-900'
    }`;

  const preloadRoute = (target: 'events' | 'bookings' | 'admin') => {
    if (target === 'events') void import('@/features/events/pages/EventsDashboardPage');
    else if (target === 'bookings') void import('@/features/bookings/pages/MyBookingsPage');
    else void import('@/features/admin/pages/AdminDashboardPage');
  };

  return (
    <header className="sticky top-0 z-40 border-b border-slate-200 bg-white/95 backdrop-blur-sm">
      <div className="mx-auto flex h-16 max-w-7xl items-center justify-between px-4 sm:px-6 lg:px-8">
        <div className="flex items-center gap-8">
          <NavLink to="/events" className="flex items-center gap-2.5">
            <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-indigo-600 text-white shadow-xs">
              <Ticket className="h-4 w-4" />
            </div>
            <span className="text-lg font-extrabold tracking-tight text-slate-900">EventPulse</span>
          </NavLink>

          <nav aria-label="Main navigation" className="hidden items-center gap-1 md:flex">
            <NavLink
              to="/events"
              className={navLinkClass}
              onMouseEnter={() => preloadRoute('events')}
              onFocus={() => preloadRoute('events')}
            >
              <Calendar className="h-4 w-4" />
              Upcoming Events
            </NavLink>
            <NavLink
              to="/bookings"
              className={navLinkClass}
              onMouseEnter={() => preloadRoute('bookings')}
              onFocus={() => preloadRoute('bookings')}
            >
              <TicketCheck className="h-4 w-4" />
              My Bookings
            </NavLink>
            {user?.role === 'ADMIN' && (
              <NavLink
                to="/admin"
                className={navLinkClass}
                onMouseEnter={() => preloadRoute('admin')}
                onFocus={() => preloadRoute('admin')}
              >
                <Shield className="h-4 w-4" />
                Admin Console
              </NavLink>
            )}
          </nav>
        </div>

        <div className="hidden items-center gap-3 md:flex">
          {user && (
            <div className="flex items-center gap-2.5 rounded-full border border-slate-200 bg-slate-50 py-1 pr-3 pl-3">
              <span className="text-xs font-semibold text-slate-800">{user.fullName}</span>
              <Badge tone={user.role === 'ADMIN' ? 'indigo' : 'slate'}>{user.role}</Badge>
            </div>
          )}

          <Button variant="ghost" size="sm" onClick={handleLogout}>
            <LogOut className="h-4 w-4" />
            Sign Out
          </Button>
        </div>

        <button
          type="button"
          className="rounded-lg p-2 text-slate-600 hover:bg-slate-100 md:hidden"
          aria-label="Toggle navigation menu"
          onClick={() => setMobileMenuOpen((prev) => !prev)}
        >
          {mobileMenuOpen ? <X className="h-5 w-5" /> : <Menu className="h-5 w-5" />}
        </button>
      </div>

      {mobileMenuOpen && (
        <div className="border-t border-slate-200 bg-white px-4 py-3 md:hidden">
          <nav className="flex flex-col gap-1">
            <NavLink
              to="/events"
              className={navLinkClass}
              onClick={() => setMobileMenuOpen(false)}
            >
              <Calendar className="h-4 w-4" />
              Upcoming Events
            </NavLink>
            <NavLink
              to="/bookings"
              className={navLinkClass}
              onClick={() => setMobileMenuOpen(false)}
            >
              <TicketCheck className="h-4 w-4" />
              My Bookings
            </NavLink>
            {user?.role === 'ADMIN' && (
              <NavLink
                to="/admin"
                className={navLinkClass}
                onClick={() => setMobileMenuOpen(false)}
              >
                <Shield className="h-4 w-4" />
                Admin Console
              </NavLink>
            )}
          </nav>

          <div className="mt-3 flex items-center justify-between border-t border-slate-100 pt-3">
            {user && (
              <div className="flex items-center gap-2">
                <span className="text-xs font-semibold text-slate-800">{user.fullName}</span>
                <Badge tone={user.role === 'ADMIN' ? 'indigo' : 'slate'}>{user.role}</Badge>
              </div>
            )}
            <Button variant="ghost" size="sm" onClick={handleLogout}>
              <LogOut className="h-4 w-4" />
              Sign Out
            </Button>
          </div>
        </div>
      )}
    </header>
  );
}
