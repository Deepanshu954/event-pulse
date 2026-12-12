import { describe, expect, it, beforeEach } from 'vitest';
import { http, HttpResponse } from 'msw';
import { server } from '@/test/mswServer';
import { apiClient, extractApiErrorMessage, hydrateSessionOnBoot } from '@/lib/apiClient';
import { useAuthStore } from '@/features/auth/store/useAuthStore';

describe('apiClient & RFC 7807 error parser', () => {
  beforeEach(() => {
    useAuthStore.setState({ accessToken: null, user: null, isHydrated: false });
  });

  it('refreshes expired token once for concurrent 401 responses via mutex', async () => {
    let refreshCalls = 0;
    useAuthStore.setState({
      accessToken: 'expired-jwt',
      user: { id: 'u-1', fullName: 'Alice', email: 'alice@example.com', role: 'USER' },
      isHydrated: true,
    });

    server.use(
      http.post('/api/auth/refresh', () => {
        refreshCalls++;
        return HttpResponse.json({
          accessToken: 'fresh-jwt',
          tokenType: 'Bearer',
          expiresInSeconds: 900,
          user: { id: 'u-1', fullName: 'Alice', email: 'alice@example.com', role: 'USER' },
        });
      }),
      http.get('/api/events', ({ request }) => {
        const auth = request.headers.get('authorization');
        if (auth === 'Bearer fresh-jwt') {
          return HttpResponse.json({ content: [] });
        }
        return HttpResponse.json({ status: 401, detail: 'Unauthorized' }, { status: 401 });
      }),
    );

    const [res1, res2] = await Promise.all([apiClient.get('/api/events'), apiClient.get('/api/events')]);

    expect(res1.status).toBe(200);
    expect(res2.status).toBe(200);
    expect(refreshCalls).toBe(1);
    expect(useAuthStore.getState().accessToken).toBe('fresh-jwt');
  });

  it('hydrates session cleanly when hint is present and parses ProblemDetail field errors', async () => {
    window.sessionStorage.setItem('ep_session_active', '1');
    server.use(
      http.post('/api/auth/refresh', () => HttpResponse.json({ status: 401 }, { status: 401 })),
      http.post('/api/events', () =>
        HttpResponse.json(
          {
            status: 400,
            title: 'Validation Error',
            detail: 'Request validation failed.',
            errors: { eventCode: 'Event code is required' },
          },
          { status: 400 },
        ),
      ),
    );

    await hydrateSessionOnBoot();
    expect(useAuthStore.getState().isHydrated).toBe(true);
    expect(useAuthStore.getState().user).toBeNull();

    try {
      await apiClient.post('/api/events', {});
    } catch (err) {
      expect(extractApiErrorMessage(err)).toContain('eventCode: Event code is required');
    }
  });
});
