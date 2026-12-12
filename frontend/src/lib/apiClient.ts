import axios, { AxiosError, type InternalAxiosRequestConfig } from 'axios';
import { hasSessionHint, useAuthStore } from '@/features/auth/store/useAuthStore';
import type { AuthResponse, ProblemDetailError } from '@/features/auth/types/auth';

interface RetryableRequestConfig extends InternalAxiosRequestConfig {
  _retry?: boolean;
}

export const apiClient = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL ?? '',
  withCredentials: true,
  headers: {
    'Content-Type': 'application/json',
  },
});

const AUTH_NO_REFRESH_PATHS = ['/api/auth/login', '/api/auth/register', '/api/auth/refresh'];

let refreshPromise: Promise<string | null> | null = null;

async function refreshAccessToken(): Promise<string | null> {
  if (!refreshPromise) {
    refreshPromise = axios
      .post<AuthResponse>(
        `${import.meta.env.VITE_API_BASE_URL ?? ''}/api/auth/refresh`,
        {},
        { withCredentials: true },
      )
      .then((response) => {
        const { accessToken, user } = response.data;
        useAuthStore.getState().setSession(accessToken, user);
        return accessToken;
      })
      .catch(() => {
        useAuthStore.getState().clearSession();
        return null;
      })
      .finally(() => {
        refreshPromise = null;
      });
  }
  return refreshPromise;
}

export async function hydrateSessionOnBoot(): Promise<void> {
  const { accessToken, isHydrated, markHydrated } = useAuthStore.getState();
  if (accessToken || isHydrated) {
    return;
  }
  if (!hasSessionHint()) {
    markHydrated();
    return;
  }
  await refreshAccessToken();
  markHydrated();
}

apiClient.interceptors.request.use((config) => {
  const token = useAuthStore.getState().accessToken;
  if (token) {
    config.headers.Authorization = `Bearer ${token}`;
  }
  return config;
});

apiClient.interceptors.response.use(
  (response) => response,
  async (error: AxiosError<ProblemDetailError>) => {
    const originalRequest = error.config as RetryableRequestConfig | undefined;
    const requestUrl = originalRequest?.url ?? '';
    const isAuthEndpoint = AUTH_NO_REFRESH_PATHS.some((path) => requestUrl.includes(path));

    if (
      error.response?.status === 401 &&
      originalRequest &&
      !originalRequest._retry &&
      !isAuthEndpoint
    ) {
      originalRequest._retry = true;
      const freshToken = await refreshAccessToken();
      if (freshToken) {
        originalRequest.headers.Authorization = `Bearer ${freshToken}`;
        return apiClient(originalRequest);
      }
    }

    return Promise.reject(error);
  },
);

export function extractApiErrorMessage(error: unknown, fallback = 'Something went wrong. Please try again.'): string {
  if (axios.isAxiosError<ProblemDetailError>(error)) {
    const data = error.response?.data;
    if (data?.errors && Object.keys(data.errors).length > 0) {
      const firstErrors = Object.entries(data.errors)
        .map(([field, msg]) => `${field}: ${msg}`)
        .join(' • ');
      return firstErrors;
    }
    if (data?.detail) {
      return data.detail;
    }
    if (data?.title) {
      return data.title;
    }
    if (error.message) {
      return error.message;
    }
  }
  if (error instanceof Error && error.message) {
    return error.message;
  }
  return fallback;
}
