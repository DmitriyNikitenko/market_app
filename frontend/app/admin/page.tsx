'use client';

import { useState, useSyncExternalStore } from 'react';
import Link from 'next/link';
import { useAuthStore } from '@/store/useAuthStore';
import { getPanelRole } from '@/services/roles';
import CatalogManagement from '@/components/CatalogManagement';
import UserManagement from '@/components/UserManagement';
import PromoManagement from '@/components/PromoManagement';

const sectionLabels = {
  catalog: 'Товары',
  staff: 'Сотрудники',
  admins: 'Администраторы',
  users: 'Поиск пользователей',
  promos: 'Промокоды',
} as const;

type Section = keyof typeof sectionLabels;

const roleSections = {
  OWNER: ['catalog', 'admins', 'staff', 'users', 'promos'],
  ADMIN: ['catalog', 'staff', 'users', 'promos'],
  STAFF: ['catalog'],
} satisfies Record<string, Section[]>;

const panelTitles = {
  OWNER: 'Панель владельца',
  ADMIN: 'Панель администратора',
  STAFF: 'Панель сотрудника',
} as const;

const subscribeToAuthHydration = (listener: () => void) =>
  useAuthStore.persist?.onFinishHydration(listener) ?? (() => {});
const isAuthHydrated = () => useAuthStore.persist?.hasHydrated() ?? false;

export default function ManagementPage() {
  const token = useAuthStore((state) => state.token);
  const currentUser = useAuthStore((state) => state.user);
  const hydrated = useSyncExternalStore(
    subscribeToAuthHydration,
    isAuthHydrated,
    () => false,
  );
  const [selectedSection, selectSection] = useState<Section>('catalog');
  const panelRole = token ? getPanelRole(currentUser?.role) : null;

  if (!hydrated) return null;

  if (!panelRole) {
    return (
      <section className="mx-auto max-w-6xl px-4 py-10 sm:px-6">
        <h1 className="text-2xl font-bold text-slate-900">Панель управления</h1>
        <p className="mt-2 text-slate-600">
          {token ? 'Панель доступна сотрудникам магазина.' : 'Войдите, чтобы открыть панель.'}
        </p>
        <Link href={token ? '/' : '/login'} className="mt-4 inline-block font-semibold text-emerald-700 hover:underline">
          {token ? 'В каталог' : 'Войти'}
        </Link>
      </section>
    );
  }

  const sections: Section[] = roleSections[panelRole];
  const section = sections.includes(selectedSection) ? selectedSection : 'catalog';

  return (
    <section className="mx-auto max-w-6xl px-4 py-8 sm:px-6">
      <h1 className="text-2xl font-bold text-slate-900">{panelTitles[panelRole]}</h1>
      <nav aria-label="Разделы управления" className="mt-5 flex flex-wrap gap-2 border-b border-slate-200 pb-4">
        {sections.map((key) => (
          <button
            key={key}
            type="button"
            aria-pressed={section === key}
            onClick={() => selectSection(key)}
            className="rounded-lg px-3 py-2 text-sm font-medium text-slate-700 hover:bg-slate-100 aria-pressed:bg-emerald-100 aria-pressed:text-emerald-900"
          >
            {sectionLabels[key]}
          </button>
        ))}
      </nav>

      {section === 'catalog' ? (
        <CatalogManagement />
      ) : section === 'promos' ? (
        <PromoManagement />
      ) : token && currentUser && (panelRole === 'OWNER' || panelRole === 'ADMIN') && (
        <UserManagement key={section} section={section} actorId={currentUser.id} actorRole={panelRole} token={token} />
      )}
    </section>
  );
}
