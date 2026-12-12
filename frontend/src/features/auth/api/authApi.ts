import { apiClient } from '@/lib/apiClient';
import type { AuthResponse, LoginPayload, RegisterPayload } from '@/features/auth/types/auth';

export const authApi = {
  async login(payload: LoginPayload): Promise<AuthResponse> {
    const { data } = await apiClient.post<AuthResponse>('/api/auth/login', payload);
    return data;
  },

  async register(payload: RegisterPayload): Promise<AuthResponse> {
    const { data } = await apiClient.post<AuthResponse>('/api/auth/register', payload);
    return data;
  },

  async logout(): Promise<void> {
    await apiClient.post('/api/auth/logout');
  },
};
