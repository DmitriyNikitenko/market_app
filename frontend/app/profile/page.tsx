'use client';

import { useEffect, useRef, useState } from 'react';
import Link from 'next/link';
import { useRouter } from 'next/navigation';
import {
  Mail,
  ShieldCheck,
  LogOut,
  Phone,
  User as UserIcon,
  Heart,
  Trash2,
  ShoppingBag,
} from 'lucide-react';
import { useAuthStore } from '@/store/useAuthStore';
import { useCartStore } from '@/store/useCartStore';
import { updateUserProfile } from '@/services/auth';
import { deleteCurrentUser } from '@/services/users';
import { getProducts, Product } from '@/services/products';
import {
  extractFavouriteIds,
  getFavourites,
  isFullProduct,
  removeFavourite,
} from '@/services/favourites';

type ProfileTab = 'profile' | 'favourites';

export default function ProfilePage() {
  const router = useRouter();
  const { user, token, updateUser, logout } = useAuthStore();
  const addToCart = useCartStore((state) => state.addToCart);
  const clearLocalCart = useCartStore((state) => state.clearLocalCart);
  const accountDeleted = useRef(false);

  const [mounted, setMounted] = useState(false);
  const [activeTab, setActiveTab] = useState<ProfileTab>('profile');

  // Состояния формы профиля
  const [firstName, setFirstName] = useState('');
  const [lastName, setLastName] = useState('');
  const [phone, setPhone] = useState('');
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState<{ type: 'success' | 'error'; text: string } | null>(null);
  const [deleting, setDeleting] = useState(false);
  const [deleteError, setDeleteError] = useState<string | null>(null);

  // Состояния вкладки "Понравившиеся"
  const [favourites, setFavourites] = useState<Product[]>([]);
  const [favLoading, setFavLoading] = useState(false);
  const [favError, setFavError] = useState<string | null>(null);
  const [removingId, setRemovingId] = useState<number | null>(null);

  useEffect(() => {
    setMounted(true);
  }, []);

  useEffect(() => {
    if (mounted && !user && !accountDeleted.current) {
      router.replace('/login');
    }
  }, [mounted, user, router]);

  useEffect(() => {
    if (user) {
      setFirstName(user.firstName || '');
      setLastName(user.lastName || '');
      setPhone(user.phone || '');
    }
  }, [user]);

  const loadFavourites = async () => {
    if (!token) return;

    try {
      setFavLoading(true);
      setFavError(null);
      const rawItems = await getFavourites(token);

      if (rawItems.length === 0) {
        setFavourites([]);
        return;
      }

      // Если бэкенд вернул полные объекты товаров — используем их сразу
      if (rawItems.every(isFullProduct)) {
        setFavourites(rawItems);
        return;
      }

      // Если бэкенд вернул только product_id — подтягиваем карточки из каталога
      const ids = new Set(extractFavouriteIds(rawItems));
      const allProducts = await getProducts();
      setFavourites(allProducts.filter((product) => ids.has(product.id)));
    } catch {
      setFavError('Не удалось загрузить понравившиеся товары');
    } finally {
      setFavLoading(false);
    }
  };

  useEffect(() => {
    if (mounted && token) {
      loadFavourites();
    }
  }, [mounted, token]);

  if (!mounted || !user) {
    return null;
  }

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!token || deleting) return;

    const payload = {
      firstName: firstName.trim(),
      lastName: lastName.trim(),
      phone: phone.trim(),
    };

    try {
      setSaving(true);
      setMessage(null);
      const updated = await updateUserProfile(payload, token);
      updateUser({ ...payload, ...updated });
      setMessage({ type: 'success', text: 'Данные профиля сохранены' });
    } catch (error) {
      setMessage({
        type: 'error',
        text: error instanceof Error ? error.message : 'Не удалось сохранить данные',
      });
    } finally {
      setSaving(false);
    }
  };

  const handleRemoveFavourite = async (productId: number) => {
    if (!token) return;

    try {
      setRemovingId(productId);
      await removeFavourite(productId, token);
      setFavourites((prev) => prev.filter((item) => item.id !== productId));
    } catch {
      setFavError('Не удалось удалить товар из понравившихся');
    } finally {
      setRemovingId(null);
    }
  };

  const handleLogout = () => {
    logout();
    router.push('/');
  };

  const handleDeleteAccount = async () => {
    if (!token || user.role === 'OWNER' || saving || deleting) return;
    if (!window.confirm('Удалить ваш аккаунт? Это действие нельзя отменить.')) return;

    setDeleting(true);
    setDeleteError(null);
    try {
      await deleteCurrentUser(token);
      if (useAuthStore.getState().token === token) {
        accountDeleted.current = true;
        clearLocalCart();
        logout();
        router.replace('/');
      }
    } catch (error) {
      setDeleteError(error instanceof Error ? error.message : 'Не удалось удалить аккаунт');
    } finally {
      setDeleting(false);
    }
  };

  const fullName = [user.firstName, user.lastName].filter(Boolean).join(' ') || 'Пользователь';

  return (
    <div className="py-10 px-4 max-w-2xl mx-auto">
      {/* Переключатель вкладок */}
      <div className="flex p-1 bg-slate-100 rounded-xl mb-6">
        <button
          type="button"
          onClick={() => setActiveTab('profile')}
          className={`flex-1 flex items-center justify-center gap-2 py-2.5 text-sm font-semibold rounded-lg transition-all cursor-pointer ${
            activeTab === 'profile'
              ? 'bg-white text-slate-900 shadow-sm'
              : 'text-slate-600 hover:text-slate-900'
          }`}
        >
          <UserIcon className="w-4 h-4" />
          Профиль
        </button>

        <button
          type="button"
          onClick={() => setActiveTab('favourites')}
          className={`flex-1 flex items-center justify-center gap-2 py-2.5 text-sm font-semibold rounded-lg transition-all cursor-pointer ${
            activeTab === 'favourites'
              ? 'bg-white text-slate-900 shadow-sm'
              : 'text-slate-600 hover:text-slate-900'
          }`}
        >
          <Heart className="w-4 h-4" />
          Понравившиеся
          {favourites.length > 0 && (
            <span className="px-2 py-0.5 text-xs rounded-full bg-rose-100 text-rose-600">
              {favourites.length}
            </span>
          )}
        </button>
      </div>

      {/* Вкладка 1: Профиль */}
      {activeTab === 'profile' && (
        <div className="max-w-md mx-auto bg-white p-6 rounded-2xl border border-slate-200 shadow-sm text-center">
          <div className="w-20 h-20 bg-emerald-100 text-emerald-700 font-bold text-2xl rounded-full flex items-center justify-center mx-auto mb-4 ring-4 ring-emerald-50">
            {user.firstName ? user.firstName.slice(0, 2).toUpperCase() : 'US'}
          </div>

          <h1 className="text-xl font-bold text-slate-900">{fullName}</h1>
          <p className="text-sm text-slate-500 flex items-center justify-center gap-1.5 mt-1 mb-4">
            <Mail className="w-4 h-4 text-slate-400" />
            {user.email}
          </p>

          <span className="inline-flex items-center gap-1.5 px-3 py-1 rounded-full text-xs font-medium bg-slate-100 text-slate-700">
            <ShieldCheck className="w-3.5 h-3.5 text-emerald-600" />
            ID: #{user.id}
          </span>

          <form onSubmit={handleSave} className="mt-6 pt-5 border-t border-slate-100 text-left space-y-4">
            <label className="block text-xs font-semibold text-slate-600">
              Имя
              <input
                type="text"
                autoComplete="given-name"
                maxLength={50}
                value={firstName}
                onChange={(e) => setFirstName(e.target.value)}
                className="mt-1.5 w-full rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 text-sm text-slate-900 focus:border-emerald-500"
              />
            </label>
            <div>
              <label htmlFor="lastName" className="block text-xs font-semibold text-slate-600 mb-1.5">
                Фамилия
              </label>
              <div className="relative">
                <UserIcon className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
                <input
                  id="lastName"
                  type="text"
                  value={lastName}
                  onChange={(e) => setLastName(e.target.value)}
                  placeholder="Иванов"
                  className="w-full pl-9 pr-3 py-2 text-sm text-slate-900 bg-slate-50 border border-slate-200 rounded-xl focus:bg-white focus:border-emerald-500 focus:ring-2 focus:ring-emerald-500/20 outline-none transition-all"
                />
              </div>
            </div>

            <div>
              <label htmlFor="phone" className="block text-xs font-semibold text-slate-600 mb-1.5">
                Телефон
              </label>
              <div className="relative">
                <Phone className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
                <input
                  id="phone"
                  type="tel"
                  value={phone}
                  onChange={(e) => setPhone(e.target.value)}
                  placeholder="+7 (999) 123-45-67"
                  className="w-full pl-9 pr-3 py-2 text-sm text-slate-900 bg-slate-50 border border-slate-200 rounded-xl focus:bg-white focus:border-emerald-500 focus:ring-2 focus:ring-emerald-500/20 outline-none transition-all"
                />
              </div>
            </div>

            {message && (
              <p
                className={`text-xs font-medium text-center ${
                  message.type === 'success' ? 'text-emerald-600' : 'text-rose-600'
                }`}
              >
                {message.text}
              </p>
            )}

            <button
              type="submit"
              disabled={saving || deleting}
              className="w-full rounded-xl bg-emerald-600 py-2.5 px-4 text-sm font-semibold text-white shadow-sm hover:bg-emerald-500 active:scale-95 disabled:opacity-60 transition-all cursor-pointer"
            >
              {saving ? 'Сохранение...' : 'Сохранить'}
            </button>
          </form>

          <div className="border-t border-slate-100 mt-6 pt-4">
            <button
              type="button"
              onClick={handleLogout}
              disabled={deleting}
              className="w-full flex items-center justify-center gap-2 text-sm font-semibold text-slate-600 hover:bg-slate-100 py-2.5 px-3 rounded-xl transition-colors cursor-pointer disabled:opacity-60"
            >
              <LogOut className="w-4 h-4" />
              Выйти из аккаунта
            </button>
            {token && user.role !== 'OWNER' && (
              <>
                <button
                  type="button"
                  onClick={handleDeleteAccount}
                  disabled={saving || deleting}
                  className="mt-1 w-full flex items-center justify-center gap-2 text-sm font-semibold text-rose-700 hover:bg-rose-50 py-2.5 px-3 rounded-xl transition-colors cursor-pointer disabled:opacity-60"
                >
                  <Trash2 className="w-4 h-4" />
                  {deleting ? 'Удаляем аккаунт…' : 'Удалить аккаунт'}
                </button>
                {deleteError && <p role="alert" className="mt-2 text-sm text-rose-700">{deleteError}</p>}
              </>
            )}
          </div>
        </div>
      )}

      {/* Вкладка 2: Понравившиеся товары */}
      {activeTab === 'favourites' && (
        <div className="bg-white p-6 rounded-2xl border border-slate-200 shadow-sm">
          <h2 className="text-lg font-bold text-slate-900 mb-4">Понравившиеся товары</h2>

          {favLoading && (
            <div className="space-y-3">
              {[1, 2, 3].map((n) => (
                <div key={n} className="h-24 rounded-xl bg-slate-100 animate-pulse" />
              ))}
            </div>
          )}

          {!favLoading && favError && (
            <div className="text-center py-6">
              <p className="text-sm text-rose-600 mb-3">{favError}</p>
              <button
                type="button"
                onClick={loadFavourites}
                className="rounded-lg bg-slate-900 px-4 py-2 text-sm font-semibold text-white hover:bg-slate-800 cursor-pointer"
              >
                Повторить
              </button>
            </div>
          )}

          {!favLoading && !favError && favourites.length === 0 && (
            <div className="text-center py-10">
              <Heart className="w-10 h-10 text-slate-300 mx-auto mb-3" />
              <p className="text-sm text-slate-500 mb-4">У вас пока нет понравившихся товаров</p>
              <Link
                href="/"
                className="inline-flex items-center justify-center rounded-xl bg-emerald-600 px-4 py-2 text-sm font-semibold text-white hover:bg-emerald-500 transition-colors"
              >
                Перейти в каталог
              </Link>
            </div>
          )}

          {!favLoading && !favError && favourites.length > 0 && (
            <div className="space-y-3">
              {favourites.map((product) => (
                <div
                  key={product.id}
                  className="flex items-center gap-4 p-3 rounded-xl border border-slate-200 hover:border-slate-300 transition-colors"
                >
                  <img
                    src={product.image}
                    alt={product.title}
                    className="w-20 h-20 rounded-lg object-cover bg-slate-100 shrink-0"
                  />

                  <div className="flex-1 min-w-0">
                    <span className="text-xs font-semibold uppercase text-slate-400">
                      {product.category}
                    </span>
                    <h3 className="text-sm font-semibold text-slate-900 truncate">
                      {product.title}
                    </h3>
                    <p className="mt-1 text-base font-bold text-slate-900">
                      {product.price.toLocaleString('ru-RU')} ₽
                    </p>
                  </div>

                  <div className="flex items-center gap-2 shrink-0">
                    <button
                      type="button"
                      disabled={product.is_available === false}
                      onClick={() => addToCart(product)}
                      className="flex items-center gap-1.5 rounded-lg bg-emerald-600 px-3 py-2 text-xs font-semibold text-white hover:bg-emerald-500 active:scale-95 transition-all cursor-pointer disabled:opacity-50"
                    >
                      <ShoppingBag className="w-4 h-4" />
                      {product.is_available === false ? 'Недоступен' : 'В корзину'}
                    </button>

                    <button
                      type="button"
                      disabled={removingId === product.id}
                      onClick={() => handleRemoveFavourite(product.id)}
                      title="Убрать из понравившихся"
                      className="p-2 rounded-lg text-slate-400 hover:text-rose-600 hover:bg-rose-50 disabled:opacity-50 transition-colors cursor-pointer"
                    >
                      <Trash2 className="w-4 h-4" />
                    </button>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      )}
    </div>
  );
}
