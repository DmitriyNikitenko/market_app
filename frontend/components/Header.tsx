'use client';

import { useEffect, useState } from 'react';
import Link from 'next/link';
import { usePathname, useRouter } from 'next/navigation';
import { ShoppingBag, User as UserIcon, LogOut } from 'lucide-react';
import { useCartStore } from '@/store/useCartStore';
import { useAuthStore } from '@/store/useAuthStore';
import { getPanelRole, panelLabels } from '@/services/roles';

export default function Header() {
  const router = useRouter();
  const pathname = usePathname();
  const totalItems = useCartStore((state) => state.getTotalItems());
  const { user, token, logout, authModalOpen, setAuthModalOpen } = useAuthStore();

  const [mounted, setMounted] = useState(false);
  useEffect(() => {
    setMounted(true);
  }, []);
  const panelRole = mounted && token ? getPanelRole(user?.role) : null;

  const handleCartClick = (e: React.MouseEvent<HTMLAnchorElement>) => {
    if (!token) {
      e.preventDefault();
      setAuthModalOpen(true);
    }
  };

  return (
    <>
      <header className="sticky top-0 z-50 bg-white/80 backdrop-blur-md border-b border-slate-200">
        <div className="max-w-6xl mx-auto px-4 sm:px-6 h-16 flex items-center justify-between">
          
          {/* Логотип */}
          <Link href="/" className="text-xl font-bold tracking-tight text-slate-900">
            Store<span className="text-emerald-600">.</span>
          </Link>

          {/* Навигация, Профиль и Корзина */}
          <div className="flex items-center gap-2 sm:gap-5">
            {panelRole && (
              <Link
                href="/admin"
                aria-current={pathname === '/admin' ? 'page' : undefined}
                className="rounded-md bg-emerald-50 px-2 py-1 text-xs font-semibold text-emerald-800 transition-colors hover:bg-emerald-100"
              >
                {panelLabels[panelRole]}
              </Link>
            )}
            <Link href="/" className="text-sm font-medium text-slate-600 hover:text-slate-900 transition-colors">
              Каталог
            </Link>

            {/* Блок авторизации */}
            {mounted && user ? (
              <div className="flex items-center gap-3">
                {/* Ссылка на страницу профиля */}
                <Link
                  href="/profile"
                  className="text-xs font-semibold text-slate-700 bg-slate-100 hover:bg-slate-200 px-2.5 py-1 rounded-full transition-colors cursor-pointer"
                  title="Перейти в профиль"
                >
                  {user.firstName || user.email}
                </Link>

                <button
                  type="button"
                  onClick={logout}
                  title="Выйти"
                  className="text-slate-400 hover:text-rose-600 transition-colors p-1 cursor-pointer"
                >
                  <LogOut className="w-4 h-4" />
                </button>
              </div>
            ) : (
              <Link
                href="/login"
                className="flex items-center gap-1.5 text-sm font-semibold text-slate-700 hover:text-emerald-600 transition-colors"
              >
                <UserIcon className="w-4 h-4" />
                Войти
              </Link>
            )}

            {/* Корзина */}
            <Link
              href="/cart"
              onClick={handleCartClick}
              className="relative flex items-center justify-center p-2 rounded-full text-slate-700 hover:bg-slate-100 transition-colors"
              aria-label="Корзина"
            >
              <ShoppingBag className="w-6 h-6" />
              
              {mounted && totalItems > 0 && (
                <span className="absolute -top-1 -right-1 bg-emerald-600 text-white text-xs font-bold w-5 h-5 rounded-full flex items-center justify-center animate-in zoom-in-50 duration-200">
                  {totalItems}
                </span>
              )}
            </Link>
          </div>

        </div>
      </header>

      {/* Модальное окно авторизации */}
      {authModalOpen && (
        <div
          onClick={() => setAuthModalOpen(false)}
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/40 backdrop-blur-sm px-4"
        >
          <div
            onClick={(e) => e.stopPropagation()}
            className="w-full max-w-sm rounded-xl bg-white p-6 text-center shadow-xl border border-slate-200"
          >
            <p className="text-base font-semibold text-slate-900">
              Сначала нужно авторизоваться
            </p>
            <button
              type="button"
              onClick={() => {
                setAuthModalOpen(false);
                router.push('/login');
              }}
              className="mt-4 w-full rounded-lg bg-emerald-600 px-4 py-2 text-sm font-semibold text-white hover:bg-emerald-500 active:scale-95 transition-all cursor-pointer"
            >
              Авторизоваться
            </button>
          </div>
        </div>
      )}
    </>
  );
}
