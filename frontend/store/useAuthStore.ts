import { create } from 'zustand';
import { persist } from 'zustand/middleware';
import type { UserRole } from '@/services/roles';

export interface User {
  id: number;
  email: string;
  firstName: string;
  lastName?: string;
  phone?: string;
  role?: UserRole | null;
}

interface AuthState {
  user: User | null;
  token: string | null;
  authModalOpen: boolean;
  setAuthModalOpen: (open: boolean) => void;
  setAuth: (user: User, token: string) => void;
  updateUser: (data: Partial<User>) => void;
  logout: () => void;
}

export const useAuthStore = create<AuthState>()(
  persist(
    (set) => ({
      user: null,
      token: null,
      authModalOpen: false,
      setAuthModalOpen: (open) => set({ authModalOpen: open }),
      setAuth: (user, token) => set({ user, token }),
      updateUser: (data) =>
        set((state) => ({
          user: state.user ? { ...state.user, ...data } : null,
        })),
      logout: () => set({ user: null, token: null }),
    }),
    {
      name: 'auth-session-storage',
      partialize: (state) => ({ token: state.token, user: state.user }),
    }
  )
);
