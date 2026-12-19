'use client';

import { useEffect, useState } from 'react';
import type { User } from '@/store/useAuthStore';
import type { UpdateProfilePayload } from '@/services/auth';
import type { UserRole } from '@/services/roles';
import { deleteUserById, getUsers, updateManagedRole, updateManagedUser } from '@/services/users';

type Section = 'admins' | 'staff' | 'users';
type AssignableRole = Exclude<UserRole, 'OWNER'>;

interface Props {
  actorId: number;
  actorRole: 'OWNER' | 'ADMIN';
  section: Section;
  token: string;
}

const headings = { admins: 'Администраторы', staff: 'Сотрудники', users: 'Поиск пользователей' };
const input = 'mt-1 w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-slate-900';
const action = 'rounded-lg bg-emerald-700 px-3 py-2 text-sm font-medium text-white hover:bg-emerald-800 disabled:opacity-50';
const normalizePhone = (value: string) => value.replace(/\D/g, '');

export default function UserManagement({ actorId, actorRole, section, token }: Props) {
  const [users, setUsers] = useState<User[] | null>(null);
  const [query, setQuery] = useState('');
  const [search, setSearch] = useState('');
  const [reload, setReload] = useState(0);
  const [editing, setEditing] = useState<User | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');

  useEffect(() => {
    let active = true;
    getUsers(section, token)
      .then((result) => { if (active) setUsers(result); })
      .catch((cause) => { if (active) setError(cause.message); });
    return () => { active = false; };
  }, [section, token, reload]);

  function canManage(user: User) {
    return user.id !== actorId && user.role !== 'OWNER'
      && (actorRole === 'OWNER' || user.role === 'USER' || user.role === 'STAFF');
  }

  const visibleUsers = section !== 'users' ? users : search ? users?.filter((user) => {
    if (user.email.toLowerCase() === search.toLowerCase() || String(user.id) === search) return true;
    return /^[+()\d\s-]+$/.test(search) && normalizePhone(search) !== ''
      && normalizePhone(user.phone ?? '') === normalizePhone(search);
  }) : [];

  async function mutate(operation: () => Promise<User | null>, deletedId?: number) {
    setBusy(true);
    setError('');
    setNotice('');
    try {
      const updated = await operation();
      if (updated) {
        setUsers((current) => current?.flatMap((user) => {
          if (user.id !== updated.id) return [user];
          if (section === 'admins' && updated.role !== 'ADMIN') return [];
          if (section === 'staff' && updated.role !== 'STAFF') return [];
          return [updated];
        }) ?? null);
        setEditing(null);
        setNotice('Изменения сохранены.');
      } else {
        setUsers((current) => current?.filter((user) => user.id !== deletedId) ?? null);
        setEditing(null);
        setNotice('Аккаунт удалён.');
      }
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Не удалось сохранить изменения');
    } finally {
      setBusy(false);
    }
  }

  function remove(user: User) {
    if (!window.confirm(`Удалить аккаунт ${user.email}?`)) return;
    void mutate(async () => {
      await deleteUserById(user.id, token);
      return null;
    }, user.id);
  }

  return (
    <section className="mt-6 space-y-4">
      <h2 className="text-xl font-semibold text-slate-900">{headings[section]}</h2>
      {section === 'users' && (
        <form className="flex max-w-xl items-end gap-2" onSubmit={(event) => {
          event.preventDefault();
          setSearch(query.trim());
          setEditing(null);
          setNotice('');
        }}>
          <label className="grow text-sm">Email, телефон или ID
            <input className={input} value={query} onChange={(event) => setQuery(event.target.value)} />
          </label>
          <button type="submit" className={action} disabled={busy || !users}>Найти</button>
        </form>
      )}
      {error && <p role="alert" className="text-sm text-rose-700">{error}</p>}
      {notice && <p role="status" className="text-sm text-emerald-800">{notice}</p>}
      {!users && !error && <p role="status">Загружаем пользователей…</p>}
      {!users && error && (
        <button type="button" className={action} onClick={() => { setError(''); setReload(reload + 1); }}>
          Повторить загрузку
        </button>
      )}
      {users && (section !== 'users' || search) && visibleUsers?.length === 0 && (
        <p className="text-sm text-slate-600">Пользователи не найдены.</p>
      )}
      {visibleUsers?.map((user) => (
        <article key={user.id} className="rounded-xl border border-slate-200 bg-white p-4">
          <div className="flex flex-wrap items-start justify-between gap-3">
            <div className="min-w-0">
              <p className="break-words font-semibold">{[user.firstName, user.lastName].filter(Boolean).join(' ') || user.email}</p>
              <p className="break-words text-sm text-slate-600">{user.email} {user.phone && `· ${user.phone}`}</p>
              <p className="text-xs text-slate-500">ID {user.id} {user.role && `· ${user.role}`}</p>
            </div>
            {canManage(user) && (
              <div className="flex gap-3 text-sm font-medium">
                <button type="button" className="hover:underline" disabled={busy} onClick={() => { setEditing(user); setError(''); }}>
                  Редактировать
                </button>
                <button type="button" className="text-rose-700 hover:underline" disabled={busy} onClick={() => remove(user)}>
                  Удалить аккаунт
                </button>
              </div>
            )}
          </div>
          {editing?.id === user.id && canManage(user) && (
            <UserEditor
              user={editing}
              actorRole={actorRole}
              busy={busy}
              onCancel={() => setEditing(null)}
              saveProfile={(profile) => void mutate(() => updateManagedUser(user.id, profile, token))}
              saveRole={(role) => void mutate(() => updateManagedRole(user.id, role, token))}
            />
          )}
        </article>
      ))}
    </section>
  );
}

function UserEditor({ user, actorRole, busy, onCancel, saveProfile, saveRole }: {
  user: User;
  actorRole: Props['actorRole'];
  busy: boolean;
  onCancel: () => void;
  saveProfile: (profile: UpdateProfilePayload) => void;
  saveRole: (role: AssignableRole) => void;
}) {
  const allowed: AssignableRole[] = actorRole === 'OWNER' ? ['USER', 'STAFF', 'ADMIN'] : ['USER', 'STAFF'];
  const [role, setRole] = useState<AssignableRole | ''>(user.role && user.role !== 'OWNER' ? user.role : '');

  return (
    <div className="mt-4 space-y-4 border-t border-slate-200 pt-4">
      <form onSubmit={(event) => {
        event.preventDefault();
        const data = new FormData(event.currentTarget);
        saveProfile({
          firstName: String(data.get('firstName') ?? '').trim(),
          lastName: String(data.get('lastName') ?? '').trim(),
          phone: String(data.get('phone') ?? '').trim(),
        });
      }}>
        <fieldset disabled={busy} className="grid gap-3 sm:grid-cols-3">
          <label className="text-sm">Имя<input name="firstName" defaultValue={user.firstName} maxLength={50} className={input} /></label>
          <label className="text-sm">Фамилия<input name="lastName" defaultValue={user.lastName} maxLength={50} className={input} /></label>
          <label className="text-sm">Телефон<input name="phone" type="tel" defaultValue={user.phone} maxLength={20} className={input} /></label>
        </fieldset>
        <button type="submit" disabled={busy} className={`mt-3 ${action}`}>Сохранить данные</button>
      </form>
      <div className="flex flex-wrap items-end gap-3">
        <label className="text-sm">Роль
          <select className={input} value={role} disabled={busy} onChange={(event) => setRole(event.target.value as AssignableRole)}>
            <option value="" disabled>Выберите роль</option>
            {allowed.map((option) => <option key={option}>{option}</option>)}
          </select>
        </label>
        <button type="button" className={action} disabled={busy || !role || role === user.role} onClick={() => { if (role) saveRole(role); }}>
          Изменить роль
        </button>
        <button type="button" disabled={busy} onClick={onCancel} className="px-2 py-2 text-sm hover:underline">Закрыть</button>
      </div>
    </div>
  );
}
