import { create } from 'zustand';
import type { UserSummary } from '@/features/auth/types/auth';

const SESSION_HINT_KEY = 'ep_session_active';

export function hasSessionHint(): boolean {
  try {
    return typeof window !== 'undefined' && window.sessionStorage.getItem(SESSION_HINT_KEY) === '1';
  } catch {
    return false;
  }
}

function setSessionHint(active: boolean) {
  try {
    if (typeof window === 'undefined') return;
    if (active) {
      window.sessionStorage.setItem(SESSION_HINT_KEY, '1');
    } else {
      window.sessionStorage.removeItem(SESSION_HINT_KEY);
    }
  } catch {
    // Ignore storage access errors in restricted contexts
  }
}

interface AuthState {
  accessToken: string | null;
  user: UserSummary | null;
  isHydrated: boolean;
  signedOutExplicitly: boolean;
  setSession: (accessToken: string, user: UserSummary) => void;
  clearSession: () => void;
  markHydrated: () => void;
}

export const useAuthStore = create<AuthState>((set) => ({
  accessToken: null,
  user: null,
  isHydrated: !hasSessionHint(),
  signedOutExplicitly: false,
  setSession: (accessToken, user) => {
    setSessionHint(true);
    set({
      accessToken,
      user,
      isHydrated: true,
      signedOutExplicitly: false,
    });
  },
  clearSession: () => {
    setSessionHint(false);
    set({
      accessToken: null,
      user: null,
      isHydrated: true,
      signedOutExplicitly: true,
    });
  },
  markHydrated: () => set({ isHydrated: true }),
}));
