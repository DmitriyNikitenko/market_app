'use client';

import { useCallback, useContext, useEffect, useState } from 'react';
import { CatalogReadyContext } from '@/components/CheckoutTransition';
import { Heart } from 'lucide-react';
import { useCartStore } from '@/store/useCartStore';
import { useAuthStore } from '@/store/useAuthStore';
import { getProducts, Product } from '@/services/products';
import {
  addFavourite,
  extractFavouriteIds,
  getFavourites,
  removeFavourite,
} from '@/services/favourites';

export default function HomePage() {
  const addToCart = useCartStore((state) => state.addToCart);
  const items = useCartStore((state) => state.items);
  const fetchCart = useCartStore((state) => state.fetchCart);
  const updateQuantity = useCartStore((state) => state.updateQuantity);
  const cartLoading = useCartStore((state) => state.loading);
  const cartError = useCartStore((state) => state.error);

  const [pendingCartIds, setPendingCartIds] = useState<Set<number>>(
    () => new Set(),
  );
  const { token, setAuthModalOpen } = useAuthStore();

  const [products, setProducts] = useState<Product[]>([]);
  const [loading, setLoading] = useState(true);
  const catalogReady = useContext(CatalogReadyContext);
  useEffect(() => {
    if (!loading) catalogReady();
  }, [loading, catalogReady]);
  const [error, setError] = useState<string | null>(null);

  const [favouriteIds, setFavouriteIds] = useState<number[]>([]);
  const [togglingId, setTogglingId] = useState<number | null>(null);

  const loadProducts = useCallback(() => {
    return getProducts()
      .then(setProducts)
      .catch(() => setError('Не удалось загрузить каталог'))
      .finally(() => setLoading(false));
  }, []);

  useEffect(() => {
    void loadProducts();
  }, [loadProducts]);

  useEffect(() => {
    void fetchCart();
  }, [token, fetchCart]);

  // Загружаем список понравившихся товаров, если пользователь авторизован
  useEffect(() => {
    if (!token) {
      setFavouriteIds([]);
      return;
    }

    getFavourites(token)
      .then((data) => setFavouriteIds(extractFavouriteIds(data)))
      .catch(() => {
        // Не ломаем каталог, если сервис избранного временно недоступен
      });
  }, [token]);

  const handleCartQuantity = async (product: Product, nextQuantity: number) => {
    const currentQuantity = items.find((item) => item.id === product.id)?.quantity ?? 0;
    if (product.is_available === false && nextQuantity > currentQuantity) return;
    if (!token) {
      setAuthModalOpen(true);
      return;
    }

    if (cartLoading || pendingCartIds.has(product.id)) return;


    setPendingCartIds((ids) => new Set(ids).add(product.id));

    try {
      if (currentQuantity === 0) {
        await addToCart(product, nextQuantity);
      } else {
        await updateQuantity(product.id, nextQuantity);
      }
    } finally {
      setPendingCartIds((ids) => {
        const updatedIds = new Set(ids);
        updatedIds.delete(product.id);
        return updatedIds;
      });
    }
  };

  const chooseAsFavorite = async (product: Product) => {
    if (!token) {
      setAuthModalOpen(true);
      return;
    }

    const isFav = favouriteIds.includes(product.id);
    setTogglingId(product.id);

    try {
      if (isFav) {
        await removeFavourite(product.id, token);
        setFavouriteIds((prev) => prev.filter((id) => id !== product.id));
      } else {
        await addFavourite(product.id, token);
        setFavouriteIds((prev) => [...prev, product.id]);
      }
    } catch (err) {
      console.error('Ошибка при обновлении избранного:', err);
    } finally {
      setTogglingId(null);
    }
  };

  return (
    <div className="py-10 px-4 sm:px-6 lg:px-8">
      <div className="max-w-6xl mx-auto">
        <header className="mb-8 border-b border-slate-200 pb-5">
          <h1 className="text-3xl font-extrabold text-slate-900 tracking-tight">Каталог товаров</h1>
          <p className="mt-2 text-sm text-slate-500">Выберите товары, чтобы добавить их в корзину</p>
        </header>
        
        {token && cartError && (
          <p role="alert" className="mb-4 text-sm text-red-700">
            {cartError}
          </p>
        )}

        {loading && (
          <div className="grid grid-cols-1 sm:grid-cols-2 md:grid-cols-3 lg:grid-cols-4 gap-6">
            {[1, 2, 3, 4].map((n) => (
              <div key={n} className="h-80 rounded-xl bg-slate-100 animate-pulse border border-slate-200" />
            ))}
          </div>
        )}

        {!loading && error && (
          <div className="rounded-xl border border-transparent p-6 text-center">
            <p className="text-sm font-medium text-red-700">{error}</p>
            <button
              type="button"
              onClick={() => {
                setLoading(true);
                setError(null);
                void loadProducts();
              }}
              className="mt-3 rounded-lg bg-red-600 px-4 py-2 text-sm font-semibold text-white hover:bg-red-500 cursor-pointer"
            >
              Повторить попытку
            </button>
          </div>
        )}

        {!loading && !error && products.length === 0 && (
          <p className="text-center text-sm text-slate-500 py-12">Список товаров пока пуст</p>
        )}

        {!loading && !error && products.length > 0 && (
          <div className="grid grid-cols-1 sm:grid-cols-2 md:grid-cols-3 lg:grid-cols-4 gap-6">
            {products.map((product) => {
              const isFav = favouriteIds.includes(product.id);
              const quantity = token
                ? items.find((item) => item.id === product.id)?.quantity ?? 0
                : 0;
              const cartActionDisabled = cartLoading || pendingCartIds.has(product.id);
              const unavailable = product.is_available === false;

              return (
                <article
                  key={product.id}
                  className="flex flex-col bg-white rounded-xl shadow-sm border border-slate-200 overflow-hidden"
                >
                  <div className="relative aspect-square w-full bg-slate-100 overflow-hidden">
                    <img
                      src={product.image}
                      alt={product.title}
                      className="w-full h-full object-cover object-center"
                    />
                    <button
                      type="button"
                      disabled={togglingId === product.id}
                      onClick={() => chooseAsFavorite(product)}
                      aria-label={isFav ? 'Убрать из понравившихся' : 'Добавить в понравившиеся'}
                      className="absolute top-3 right-3 p-2 rounded-full bg-white/90 backdrop-blur-sm shadow-sm hover:bg-white active:scale-90 disabled:opacity-60 transition-all cursor-pointer"
                    >
                      <Heart
                        className={`w-5 h-5 transition-colors ${
                          isFav ? 'fill-rose-500 text-rose-500' : 'text-slate-500 hover:text-rose-500'
                        }`}
                      />
                    </button>
                  </div>

                  <div className="p-4 flex flex-col flex-1 justify-between">
                    <div>
                      <span className="text-xs font-semibold uppercase text-slate-400">{product.category}</span>
                      <h2 className="mt-1 text-base font-medium text-slate-900 line-clamp-2">{product.title}</h2>
                      {unavailable && <p className="mt-1 text-sm text-slate-500">Недоступен</p>}
                    </div>
                    <div className="mt-4 pt-3 border-t border-slate-100 flex items-center justify-between">
                      <span className="text-lg font-bold text-slate-900">
                        {product.price.toLocaleString('ru-RU')} ₽
                      </span>
                      {quantity === 0 ? (
                        <button
                          type="button"
                          disabled={cartActionDisabled || unavailable}
                          onClick={() => handleCartQuantity(product, 1)}
                          className="rounded-lg bg-emerald-600 px-3.5 py-2 text-sm font-semibold text-white hover:bg-emerald-500 disabled:opacity-50"
                        >
                          В корзину
                        </button>
                      ) : (
                        <div className="flex items-center gap-1 rounded-lg bg-slate-100">
                          <button
                            type="button"
                            disabled={cartActionDisabled}
                            onClick={() => handleCartQuantity(product, quantity - 1)}
                            aria-label={`Уменьшить количество: ${product.title}`}
                            className="px-2 py-1 hover:bg-slate-200 disabled:opacity-50"
                          >
                            −
                          </button>
                          <span className="min-w-5 text-center text-sm font-semibold">{quantity}</span>
                          <button
                            type="button"
                            disabled={cartActionDisabled || unavailable}
                            onClick={() => handleCartQuantity(product, quantity + 1)}
                            aria-label={`Увеличить количество: ${product.title}`}
                            className="px-2 py-1 hover:bg-slate-200 disabled:opacity-50"
                          >
                            +
                          </button>
                        </div>
                      )}
                    </div>
                  </div>
                </article>
              );
            })}
          </div>
        )}
      </div>
    </div>
  );
}
