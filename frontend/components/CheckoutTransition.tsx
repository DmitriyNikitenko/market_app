'use client';

import { createContext, useContext, useRef, useState, type MouseEvent, type ReactNode } from 'react';
import { useRouter } from 'next/navigation';
import { useCartStore } from '@/store/useCartStore';
import './CheckoutTransition.css';

type CheckoutHandler = (event: MouseEvent<HTMLButtonElement>) => void;
const CheckoutContext = createContext<CheckoutHandler | null>(null);
export const CatalogReadyContext = createContext<() => void>(() => {});

export function useCheckout() {
  const checkout = useContext(CheckoutContext);
  if (!checkout) throw new Error('CheckoutTransition отсутствует в layout');
  return checkout;
}

const wait = (ms: number) => new Promise<void>((resolve) => setTimeout(resolve, ms));

export default function CheckoutTransition({ children }: { children: ReactNode }) {
  const router = useRouter();
  const dialog = useRef<HTMLDialogElement>(null);
  const wave = useRef<HTMLDivElement>(null);
  const [success, setSuccess] = useState(false);
  const [onReady, setOnReady] = useState<() => void>(() => () => {});

  const handleCheckout: CheckoutHandler = async (event) => {
    const overlay = dialog.current;
    const surface = wave.current;
    const cart = useCartStore.getState();
    if (!overlay || !surface || overlay.open || cart.loading || !cart.items.length) return;

    const rect = event.currentTarget.getBoundingClientRect();
    const reduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    surface.style.left = `${rect.left + rect.width / 2}px`;
    surface.style.top = `${rect.top + rect.height / 2}px`;
    surface.style.width = `${rect.width}px`;
    surface.style.height = `${rect.height}px`;
    overlay.showModal();

    // Запрос и волна стартуют вместе. Не показываем пустую корзину под волной.
    const expansion = surface.animate([
      { borderRadius: '12px', offset: 0.2, width: surface.style.width, height: surface.style.height },
      { borderRadius: '50%', offset: 0.38, width: '420px', height: '420px' },
      { borderRadius: '50%', width: '300vmax', height: '300vmax' },
    ], { duration: reduced ? 0 : 850, easing: 'cubic-bezier(.45,0,.65,1)', fill: 'forwards' });

    try {
      await cart.checkout(expansion.finished.then(() => undefined).catch(() => undefined));
      setSuccess(true);
      const catalogReady = new Promise<void>((resolve) => setOnReady(() => resolve));
      router.replace('/');
      await Promise.all([wait(1900), Promise.race([catalogReady, wait(5000)])]);
    } catch {
      // При отказе сервера сообщение уже записано в cart.error.
      expansion.pause();
    } finally {
      await overlay.animate([{ opacity: 1 }, { opacity: 0 }], {
        duration: reduced ? 0 : 450, easing: 'ease-in-out',
      }).finished.catch(() => {});
      overlay.close();
      expansion.cancel();
      setSuccess(false);
    }
  };

  return (
    <CheckoutContext.Provider value={handleCheckout}>
      <CatalogReadyContext.Provider value={onReady}>{children}</CatalogReadyContext.Provider>
      <dialog ref={dialog} className="checkout-overlay" onCancel={(event) => event.preventDefault()}
        aria-label={success ? 'Заказ оформлен' : 'Оформляем заказ'}>
        <div ref={wave} className="checkout-wave" aria-hidden="true" />
        <div role="status" className="checkout-content">
          {success ? (
            <>
              <div className="checkout-seal" aria-hidden="true">
                <svg viewBox="0 0 100 100" fill="none" stroke="currentColor" strokeWidth="6" strokeLinecap="round" strokeLinejoin="round">
                  <circle cx="50" cy="50" r="44" pathLength="1" />
                  <path d="M32 51 L44 63 L69 37" pathLength="1" />
                </svg>
              </div>
              <h2>Заказ оформлен</h2>
              <p>Спасибо за покупку!</p>
            </>
          ) : <span className="checkout-pending">Оформляем заказ…</span>}
        </div>
      </dialog>
    </CheckoutContext.Provider>
  );
}
