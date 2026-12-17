import type { User } from '@/store/useAuthStore';
import { gatewayFetch } from './api';

export function getUserById(id: number, token: string): Promise<User> {
  return gatewayFetch<User>(`/api/users/${id}`, {
    cache: 'no-store',
    headers: { Authorization: `Bearer ${token}` },
  });
}

export async function deleteUserById(id: number, token: string): Promise<void> {
  await gatewayFetch<void>(`/api/users/${id}`, {
    method: 'DELETE',
    headers: { Authorization: `Bearer ${token}` },
  });
}

export async function deleteCurrentUser(token: string): Promise<void> {
  await gatewayFetch<void>('/api/users/me', {
    method: 'DELETE',
    headers: { Authorization: `Bearer ${token}` },
  });
}
