export type UserRole = 'USER' | 'OWNER' | 'ADMIN' | 'STAFF';

export const panelLabels = {
  OWNER: 'Владелец',
  ADMIN: 'Админ',
  STAFF: 'Сотрудник',
} as const;

export function getPanelRole(role: UserRole | null | undefined) {
  return role === 'OWNER' || role === 'ADMIN' || role === 'STAFF' ? role : null;
}
