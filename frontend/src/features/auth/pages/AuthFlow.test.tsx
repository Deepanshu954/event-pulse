import { describe, expect, it, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { http, HttpResponse } from 'msw';
import { server } from '@/test/mswServer';
import { useAuthStore } from '@/features/auth/store/useAuthStore';
import LoginPage from '@/features/auth/pages/LoginPage';
import RegisterPage from '@/features/auth/pages/RegisterPage';
import { AdminRoute, GuestRoute } from '@/features/auth/components/AuthRouteGuards';

describe('Auth Pages & Route Guards', () => {
  beforeEach(() => {
    useAuthStore.setState({ accessToken: null, user: null, isHydrated: true });
  });

  it('validates login fields and signs in successfully via API', async () => {
    const user = userEvent.setup();
    server.use(
      http.post('/api/auth/login', () =>
        HttpResponse.json({
          accessToken: 'jwt-123',
          tokenType: 'Bearer',
          expiresInSeconds: 900,
          user: {
            id: 'u-1',
            fullName: 'Alice Craft',
            email: 'alice@example.com',
            role: 'USER',
          },
        }),
      ),
    );

    render(
      <MemoryRouter initialEntries={['/login']}>
        <Routes>
          <Route path="/login" element={<LoginPage />} />
          <Route path="/events" element={<div>Events Dashboard Ready</div>} />
        </Routes>
      </MemoryRouter>,
    );

    await user.click(screen.getByRole('button', { name: /sign in/i }));
    expect(await screen.findByText(/valid email address/i)).toBeInTheDocument();

    await user.type(screen.getByLabelText(/email address/i), 'alice@example.com');
    await user.type(screen.getByLabelText(/^password$/i), 'StrongPass123!');
    await user.click(screen.getByRole('button', { name: /sign in/i }));

    await waitFor(() => {
      expect(screen.getByText('Events Dashboard Ready')).toBeInTheDocument();
    });
    expect(useAuthStore.getState().accessToken).toBe('jwt-123');
  });

  it('renders RFC 7807 ProblemDetail error message on failed registration', async () => {
    const user = userEvent.setup();
    server.use(
      http.post('/api/auth/register', () =>
        HttpResponse.json(
          {
            status: 409,
            title: 'Business Rule Violation',
            detail: 'An account with this email is already registered.',
          },
          { status: 409 },
        ),
      ),
    );

    render(
      <MemoryRouter initialEntries={['/register']}>
        <Routes>
          <Route path="/register" element={<RegisterPage />} />
        </Routes>
      </MemoryRouter>,
    );

    await user.type(screen.getByLabelText(/full name/i), 'Alice Craft');
    await user.type(screen.getByLabelText(/email address/i), 'alice@example.com');
    await user.type(screen.getByLabelText(/^password$/i), 'Password123!');
    await user.type(screen.getByLabelText(/confirm password/i), 'Password123!');
    await user.click(screen.getByRole('button', { name: /create account/i }));

    expect(
      await screen.findByText(/an account with this email is already registered/i),
    ).toBeInTheDocument();
  });

  it('blocks non-admin users on AdminRoute', () => {
    useAuthStore.setState({
      accessToken: 'jwt-user',
      user: { id: 'u-1', fullName: 'Bob', email: 'bob@example.com', role: 'USER' },
      isHydrated: true,
    });

    render(
      <MemoryRouter initialEntries={['/admin']}>
        <Routes>
          <Route element={<AdminRoute />}>
            <Route path="/admin" element={<div>Secret Admin Console</div>} />
          </Route>
        </Routes>
      </MemoryRouter>,
    );

    expect(screen.getByText(/administrator access required/i)).toBeInTheDocument();
    expect(screen.queryByText('Secret Admin Console')).not.toBeInTheDocument();
  });

  it('redirects already authenticated users away from GuestRoute pages', () => {
    useAuthStore.setState({
      accessToken: 'jwt-user',
      user: { id: 'u-1', fullName: 'Bob', email: 'bob@example.com', role: 'USER' },
      isHydrated: true,
    });

    render(
      <MemoryRouter initialEntries={['/login']}>
        <Routes>
          <Route element={<GuestRoute />}>
            <Route path="/login" element={<div>Login Screen</div>} />
          </Route>
          <Route path="/events" element={<div>Events Landing</div>} />
        </Routes>
      </MemoryRouter>,
    );

    expect(screen.getByText('Events Landing')).toBeInTheDocument();
    expect(screen.queryByText('Login Screen')).not.toBeInTheDocument();
  });
});
