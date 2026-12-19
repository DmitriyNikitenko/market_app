import type { User } from '@/store/useAuthStore';
import type { UpdateProfilePayload } from './auth';
import type { UserRole } from './roles';
import { gatewayFetch } from './api';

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

export function getUsers(section: 'admins' | 'staff' | 'users', token: string): Promise<User[]> {
  const suffix = section === 'users' ? '' : `/${section}`;
  return gatewayFetch<User[]>(`/api/users${suffix}`, {
    cache: 'no-store',
    headers: { Authorization: `Bearer ${token}` },
  });
}

export function updateManagedUser(id: number, profile: UpdateProfilePayload, token: string) {
  return gatewayFetch<User>(`/api/users/${id}`, {
    method: 'PUT',
    headers: { Authorization: `Bearer ${token}` },
    body: JSON.stringify(profile),
  });
}

export function updateManagedRole(id: number, role: Exclude<UserRole, 'OWNER'>, token: string) {
  return gatewayFetch<User>(`/api/users/${id}/role`, {
    method: 'PATCH',
    headers: { Authorization: `Bearer ${token}` },
    body: JSON.stringify({ role }),
  });
}
