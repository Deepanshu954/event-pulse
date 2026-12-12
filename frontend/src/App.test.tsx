import { describe, expect, it, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { http, HttpResponse } from 'msw';
import { server } from '@/test/mswServer';
import { useAuthStore } from '@/features/auth/store/useAuthStore';
import { AppRoutes } from '@/App';

function renderAt(path: string) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[path]}>
        <AppRoutes />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('App Navigation & Role-Based Navbar', () => {
  beforeEach(() => {
    server.use(
      http.get('/api/events', () =>
        HttpResponse.json({
          content: [],
          page: 0,
          size: 12,
          totalElements: 0,
          totalPages: 0,
          first: true,
          last: true,
        }),
      ),
      http.post('/api/auth/logout', () => new HttpResponse(null, { status: 204 })),
    );
  });

  it('hides Admin Console link for regular USER and signs out cleanly', async () => {
    const user = userEvent.setup();
    useAuthStore.setState({
      accessToken: 'jwt-user',
      user: { id: 'u-1', fullName: 'Jane Doe', email: 'jane@example.com', role: 'USER' },
      isHydrated: true,
    });

    renderAt('/events');

    expect(await screen.findByText('Upcoming Events', { selector: 'h1' })).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /admin console/i })).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: /sign out/i }));
    await waitFor(() => {
      expect(useAuthStore.getState().user).toBeNull();
    });
  });

  it('shows Admin Console link for ADMIN users', async () => {
    useAuthStore.setState({
      accessToken: 'jwt-admin',
      user: { id: 'a-1', fullName: 'Admin User', email: 'admin@eventpulse.dev', role: 'ADMIN' },
      isHydrated: true,
    });

    renderAt('/events');

    expect(await screen.findByRole('link', { name: /admin console/i })).toBeInTheDocument();
  });
});
