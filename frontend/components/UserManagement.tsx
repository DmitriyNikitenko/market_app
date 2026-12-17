'use client';

import { useState, type FormEvent } from 'react';
import type { User } from '@/store/useAuthStore';
import { deleteUserById, getUserById } from '@/services/users';

interface UserManagementProps {
  actorId: number;
  actorRole: 'OWNER' | 'ADMIN';
  token: string;
}

export default function UserManagement({ actorId, actorRole, token }: UserManagementProps) {
  const [idInput, setIdInput] = useState('');
  const [user, setUser] = useState<User | null>(null);
  const [operation, setOperation] = useState<'search' | 'delete' | null>(null);
  const [feedback, setFeedback] = useState<{ type: 'error' | 'success'; text: string } | null>(null);

  const canDelete = user && user.id !== actorId && user.role !== 'OWNER'
    && (actorRole === 'OWNER' || user.role !== 'ADMIN');

  async function search(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (operation) return;

    const id = Number(idInput);
    setUser(null);
    if (!/^\d+$/.test(idInput.trim()) || !Number.isSafeInteger(id) || id <= 0) {
      setFeedback({ type: 'error', text: 'Введите корректный ID пользователя.' });
      return;
    }

    setOperation('search');
    setFeedback(null);
    try {
      setUser(await getUserById(id, token));
    } catch (error) {
      setFeedback({ type: 'error', text: error instanceof Error ? error.message : 'Не удалось найти пользователя' });
    } finally {
      setOperation(null);
    }
  }

  async function remove() {
    if (!user || !canDelete || operation) return;
    if (!window.confirm(`Удалить аккаунт ${user.email} (ID ${user.id})? Это действие нельзя отменить.`)) return;

    setOperation('delete');
    setFeedback(null);
    try {
      await deleteUserById(user.id, token);
      setUser(null);
      setFeedback({ type: 'success', text: 'Аккаунт удалён.' });
    } catch (error) {
      setFeedback({ type: 'error', text: error instanceof Error ? error.message : 'Не удалось удалить аккаунт' });
    } finally {
      setOperation(null);
    }
  }

  return (
    <section className="mt-6 max-w-xl space-y-4">
      <h2 className="text-xl font-semibold text-slate-900">Поиск пользователя по ID</h2>
      <form onSubmit={search} className="flex flex-wrap items-end gap-2">
        <label className="min-w-40 flex-1 text-sm font-medium text-slate-700">
          ID пользователя
          <input
            type="text"
            inputMode="numeric"
            required
            value={idInput}
            onChange={(event) => {
              setIdInput(event.target.value);
              setUser(null);
              setFeedback(null);
            }}
            disabled={operation !== null}
            className="mt-1 block w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-slate-900"
          />
        </label>
        <button type="submit" disabled={operation !== null} className="rounded-lg bg-emerald-700 px-4 py-2 text-sm font-semibold text-white hover:bg-emerald-800 disabled:opacity-50">
          {operation === 'search' ? 'Ищем…' : 'Найти'}
        </button>
      </form>

      {user && (
        <div className="flex flex-wrap items-center justify-between gap-4 rounded-xl border border-slate-200 bg-white p-4">
          <div className="min-w-0">
            <p className="break-words font-semibold text-slate-900">
              {[user.firstName, user.lastName].filter(Boolean).join(' ') || user.email}
            </p>
            <p className="break-words text-sm text-slate-600">{user.email}</p>
            <p className="mt-1 text-xs text-slate-500">ID {user.id}{user.role && ` · ${user.role}`}</p>
          </div>
          {canDelete && (
            <button type="button" disabled={operation !== null} onClick={remove} className="rounded-lg px-3 py-2 text-sm font-semibold text-rose-700 hover:bg-rose-50 disabled:opacity-50">
              {operation === 'delete' ? 'Удаляем аккаунт…' : 'Удалить аккаунт'}
            </button>
          )}
        </div>
      )}

      {feedback && (
        <p
          role={feedback.type === 'error' ? 'alert' : 'status'}
          className={feedback.type === 'error' ? 'text-sm text-rose-700' : 'text-sm text-emerald-800'}
        >
          {feedback.text}
        </p>
      )}
    </section>
  );
}
