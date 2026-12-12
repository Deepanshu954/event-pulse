import { create } from 'zustand';
import type { UserSummary } from '@/features/auth/types/auth';

interface AuthState {
  accessToken: string | null;
  user: UserSummary | null;
  isHydrated: boolean;
  setSession: (accessToken: string, user: UserSummary) => void;
  clearSession: () => void;
  markHydrated: () => void;
}

export const useAuthStore = create<AuthState>((set) => ({
  accessToken: null,
  user: null,
  isHydrated: false,
  setSession: (accessToken, user) =>
    set({
      accessToken,
      user,
      isHydrated: true,
    }),
  clearSession: () =>
    set({
      accessToken: null,
      user: null,
      isHydrated: true,
    }),
  markHydrated: () => set({ isHydrated: true }),
}));
