'use client';

import { useEffect, useState, type FormEvent } from 'react';
import { createProduct, deleteProduct, getMenu, updateProduct, type ProductInput } from '@/services/products';

type Menu = Awaited<ReturnType<typeof getMenu>>;
type ProductForm = Omit<ProductInput, 'price'> & { price: string };

const emptyForm: ProductForm = {
  name: '',
  category: '',
  price: '',
  image: '',
  is_available: true,
};

const inputClass = 'mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 text-slate-900';
const buttonClass = 'rounded-lg bg-emerald-700 px-4 py-2 text-sm font-semibold text-white hover:bg-emerald-800 disabled:opacity-50';

export default function CatalogManagement() {
  const [products, setProducts] = useState<Menu>([]);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [editingId, setEditingId] = useState<number | null>(null);
  const [form, setForm] = useState<ProductForm | null>(null);

  useEffect(() => {
    let active = true;
    getMenu()
      .then((menu) => { if (active) setProducts(menu); })
      .catch((cause) => { if (active) setError(cause.message); })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, []);

  async function reload() {
    setLoading(true);
    setError('');
    try {
      setProducts(await getMenu());
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Не удалось загрузить каталог');
    } finally {
      setLoading(false);
    }
  }

  function openForm(product?: Menu[number]) {
    setError('');
    setEditingId(product?.id ?? null);
    setForm(product ? {
      name: product.name ?? product.title ?? '',
      category: product.category,
      price: String(product.price),
      image: product.image ?? '',
      is_available: product.is_available ?? true,
    } : emptyForm);
  }

  async function mutate(action: () => Promise<unknown>, onSuccess: () => void) {
    if (busy) return;
    setBusy(true);
    setError('');
    try {
      await action();
      onSuccess();
      await reload();
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Не удалось изменить каталог');
    } finally {
      setBusy(false);
    }
  }

  function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!form) return;
    const product: ProductInput = {
      ...form,
      name: form.name.trim(),
      category: form.category.trim(),
      price: Number(form.price),
      image: form.image.trim(),
    };
    if (!product.name || !product.category || !form.price || !Number.isFinite(product.price) || product.price < 0) {
      setError('Укажите название, категорию и цену товара.');
      return;
    }
    if (product.image && !/^https?:\/\/[^\s]+$/i.test(product.image)
        && !product.image.startsWith('/static/images/')) {
      setError('Укажите HTTP- или HTTPS-ссылку на изображение.');
      return;
    }
    void mutate(
      () => editingId === null ? createProduct(product) : updateProduct(editingId, product),
      () => setForm(null),
    );
  }

  function remove(product: Menu[number]) {
    if (!window.confirm(`Удалить товар «${product.name ?? product.title ?? product.id}»?`)) return;
    void mutate(() => deleteProduct(product.id), () => {
      if (editingId === product.id) setForm(null);
    });
  }

  return (
    <section className="mt-6 space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="text-xl font-semibold text-slate-900">Товары</h2>
        <button type="button" className={buttonClass} disabled={busy} onClick={() => openForm()}>
          Добавить товар
        </button>
      </div>

      {error && <p role="alert" className="rounded-lg bg-rose-50 p-3 text-sm text-rose-800">{error}</p>}

      {form && (
        <form onSubmit={save} className="rounded-xl border border-slate-200 bg-white p-4">
          <h3 className="font-semibold">{editingId === null ? 'Новый товар' : 'Редактирование товара'}</h3>
          <fieldset disabled={busy} className="mt-3 grid gap-3 sm:grid-cols-2">
            <label className="text-sm">Название
              <input required maxLength={100} className={inputClass} value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} />
            </label>
            <label className="text-sm">Категория
              <input required maxLength={50} className={inputClass} value={form.category} onChange={(e) => setForm({ ...form, category: e.target.value })} />
            </label>
            <label className="text-sm">Цена, ₽
              <input required type="number" step="0.01" min="0" max="99999999.99" className={inputClass} value={form.price} onChange={(e) => setForm({ ...form, price: e.target.value })} />
            </label>
            <label className="text-sm">URL изображения
              <input inputMode="url" maxLength={255} className={inputClass} value={form.image} onChange={(e) => setForm({ ...form, image: e.target.value })} placeholder="https://…" />
            </label>
            <label className="flex items-center gap-2 text-sm">
              <input type="checkbox" checked={form.is_available} onChange={(e) => setForm({ ...form, is_available: e.target.checked })} />
              Доступен для покупки
            </label>
          </fieldset>
          <div className="mt-4 flex gap-3">
            <button type="submit" className={buttonClass} disabled={busy}>{busy ? 'Сохраняем…' : 'Сохранить'}</button>
            <button type="button" disabled={busy} className="px-2 text-sm text-slate-700 hover:underline" onClick={() => setForm(null)}>Отмена</button>
          </div>
        </form>
      )}

      {loading ? (
        <p role="status" className="text-sm text-slate-600">Загрузка товаров…</p>
      ) : products.length > 0 ? (
        <ul className="divide-y divide-slate-200 rounded-xl border border-slate-200 bg-white">
          {products.map((product) => (
            <li key={product.id} className="flex flex-wrap items-center justify-between gap-2 p-4">
              <div>
                <p className="font-medium text-slate-900">{product.name ?? product.title}</p>
                <p className="text-sm text-slate-600">
                  {product.category} · {Number(product.price).toLocaleString('ru-RU')} ₽
                  {product.is_available === false && ' · Недоступен'}
                </p>
              </div>
              <div className="flex gap-3 text-sm font-medium">
                <button type="button" disabled={busy} onClick={() => openForm(product)} className="text-slate-700 hover:underline">Редактировать</button>
                <button type="button" disabled={busy} onClick={() => remove(product)} className="text-rose-700 hover:underline">Удалить</button>
              </div>
            </li>
          ))}
        </ul>
      ) : !error && (
        <p className="text-sm text-slate-600">Товаров пока нет.</p>
      )}

      {error && !form && (
        <button type="button" disabled={loading || busy} className="text-sm font-semibold text-emerald-800 hover:underline" onClick={reload}>
          Обновить список
        </button>
      )}
    </section>
  );
}
