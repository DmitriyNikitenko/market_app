'use client';

import { useEffect, useState, type FormEvent } from 'react';
import { deletePromocode, getPromocodes, savePromocode, type PromoCode, type PromoInput } from '@/services/promocodes';

const fieldClass = 'mt-1 w-full rounded-lg border border-slate-300 bg-white px-3 py-2';
const buttonClass = 'rounded-lg bg-emerald-700 px-4 py-2 text-sm font-semibold text-white hover:bg-emerald-800 disabled:opacity-50';
const formatNumber = new Intl.NumberFormat('ru-RU', { maximumFractionDigits: 2 });
const getErrorMessage = (cause: unknown) => cause instanceof Error ? cause.message : 'Не удалось выполнить запрос';

function localDateTime(value: string | null | undefined) {
  if (!value) return '';
  const date = new Date(value);
  return new Date(date.getTime() - date.getTimezoneOffset() * 60000).toISOString().slice(0, 19);
}

export default function PromoManagement() {
  const [promos, setPromos] = useState<PromoCode[] | null>(null);
  const [editing, setEditing] = useState<PromoCode | 'new' | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [reload, setReload] = useState(0);

  useEffect(() => {
    let active = true;
    getPromocodes()
      .then((result) => { if (active) setPromos(result); })
      .catch((cause) => { if (active) setError(getErrorMessage(cause)); });
    return () => { active = false; };
  }, [reload]);

  async function save(input: PromoInput) {
    if (!editing || busy) return;
    setBusy(true);
    setError('');
    try {
      const saved = await savePromocode(editing === 'new' ? null : editing.id, input);
      setPromos((current) => current && current.some((promo) => promo.id === saved.id)
        ? current.map((promo) => promo.id === saved.id ? saved : promo)
        : [saved, ...(current ?? [])]);
      setEditing(null);
    } catch (cause) {
      setError(getErrorMessage(cause));
    } finally {
      setBusy(false);
    }
  }

  async function remove(promo: PromoCode) {
    if (busy || !window.confirm(`Удалить промокод «${promo.code}»?`)) return;
    setBusy(true);
    setError('');
    try {
      await deletePromocode(promo.id);
      setPromos((current) => current?.filter((item) => item.id !== promo.id) ?? []);
      if (editing !== 'new' && editing?.id === promo.id) setEditing(null);
    } catch (cause) {
      setError(getErrorMessage(cause));
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className="mt-6 space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="text-xl font-semibold text-slate-900">Промокоды</h2>
        <button type="button" className={buttonClass} disabled={busy || !promos} onClick={() => { setError(''); setEditing('new'); }}>
          Добавить промокод
        </button>
      </div>
      {error && <p role="alert" className="rounded-lg bg-rose-50 p-3 text-sm text-rose-800">{error}</p>}
      {editing && (
        <PromoForm
          key={editing === 'new' ? 'new' : editing.id}
          promo={editing === 'new' ? null : editing}
          busy={busy}
          onSave={save}
          onCancel={() => { setError(''); setEditing(null); }}
        />
      )}
      {!promos && !error && <p role="status">Загружаем промокоды…</p>}
      {!promos && error && (
        <button type="button" className={buttonClass} onClick={() => { setError(''); setReload(reload + 1); }}>
          Повторить загрузку
        </button>
      )}
      {promos?.length === 0 && <p className="text-sm text-slate-600">Промокодов пока нет.</p>}
      {promos?.map((promo) => (
        <article key={promo.id} className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-slate-200 bg-white p-4">
          <div className="min-w-0">
            <p className="break-words font-semibold">{promo.code}</p>
            <p className="text-sm text-slate-600">
              {formatNumber.format(Number(promo.discount_value))}{promo.discount_type === 'percent' ? '%' : ' ₽'}
              {promo.is_active ? ' · Активен' : ' · Отключён'}
              {promo.valid_until && ` · До ${new Date(promo.valid_until).toLocaleString('ru-RU')}`}
            </p>
          </div>
          <div className="flex gap-3 text-sm font-medium">
            <button type="button" disabled={busy} onClick={() => { setError(''); setEditing(promo); }} className="hover:underline">Редактировать</button>
            <button type="button" disabled={busy} onClick={() => void remove(promo)} className="text-rose-700 hover:underline">Удалить</button>
          </div>
        </article>
      ))}
    </section>
  );
}

function PromoForm({ promo, busy, onSave, onCancel }: {
  promo: PromoCode | null;
  busy: boolean;
  onSave: (input: PromoInput) => void;
  onCancel: () => void;
}) {
  const [type, setType] = useState<PromoInput['discount_type']>(promo?.discount_type ?? 'percent');

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const data = new FormData(event.currentTarget);
    const localExpiry = String(data.get('valid_until') ?? '');
    onSave({
      code: String(data.get('code')).trim(),
      discount_type: type,
      discount_value: String(data.get('discount_value')),
      min_order_amount: String(data.get('min_order_amount') || '0'),
      max_discount_amount: String(data.get('max_discount_amount') ?? '') || null,
      is_active: data.has('is_active'),
      valid_until: localExpiry === localDateTime(promo?.valid_until)
        ? promo?.valid_until ?? null
        : localExpiry ? new Date(localExpiry).toISOString() : null,
    });
  }

  return (
    <form onSubmit={submit} className="rounded-xl border border-slate-200 bg-white p-4">
      <h3 className="font-semibold">{promo ? 'Редактирование промокода' : 'Новый промокод'}</h3>
      <fieldset disabled={busy} className="mt-3 grid gap-3 sm:grid-cols-2">
        <label className="text-sm">Код<input name="code" required maxLength={50} defaultValue={promo?.code} className={fieldClass} /></label>
        <label className="text-sm">Тип скидки
          <select value={type} onChange={(event) => setType(event.target.value as PromoInput['discount_type'])} className={fieldClass}>
            <option value="percent">Процентная</option>
            <option value="fixed">Фиксированная</option>
          </select>
        </label>
        <label className="text-sm">Скидка {type === 'percent' ? 'в процентах' : 'в рублях'}
          <input name="discount_value" required type="number" step="0.01" min="0.01" max={type === 'percent' ? 100 : 99999999.99} defaultValue={promo?.discount_value} className={fieldClass} />
        </label>
        <label className="text-sm">Минимальная сумма заказа, ₽
          <input name="min_order_amount" type="number" min="0" max="99999999.99" step="0.01" defaultValue={promo?.min_order_amount ?? ''} className={fieldClass} />
        </label>
        {type === 'percent' && (
          <label className="text-sm">Максимальная скидка, ₽
            <input name="max_discount_amount" type="number" min="0" max="99999999.99" step="0.01" defaultValue={promo?.max_discount_amount ?? ''} className={fieldClass} />
          </label>
        )}
        <label className="text-sm">Действует до (местное время)
          <input name="valid_until" type="datetime-local" step="1" defaultValue={localDateTime(promo?.valid_until)} className={fieldClass} />
        </label>
        <label className="flex items-center gap-2 text-sm">
          <input type="checkbox" name="is_active" defaultChecked={promo?.is_active ?? true} /> Активен
        </label>
      </fieldset>
      <div className="mt-4 flex gap-3">
        <button type="submit" className={buttonClass} disabled={busy}>{busy ? 'Сохраняем…' : 'Сохранить'}</button>
        <button type="button" disabled={busy} onClick={onCancel} className="px-2 text-sm hover:underline">Отмена</button>
      </div>
    </form>
  );
}
