import { create } from 'zustand';
import { getProducts, Product } from '@/services/products';
import { GatewayError } from '@/services/api';
import {
  addCartItemApi,
  applyPromoApi,
  checkoutApi,
  clearCartApi,
  getCartApi,
  removeCartItemApi,
  updateCartQuantityApi,
} from '@/services/cart';
import { useAuthStore } from './useAuthStore';

export interface CartItem extends Product {
  quantity: number;
}

interface CartState {
  items: CartItem[];
  loading: boolean;
  error: string | null;

  promoCode: string | null;
  discountAmount: number;
  discountType: 'percent' | 'fixed' | null;
  fixed_discount_value: number | string | null;
  percent_discount_value: number | string | null;
  promoNotice: string | null;

  fetchCart: () => Promise<void>;
  addToCart: (product: Product, quantity?: number) => Promise<void>;
  updateQuantity: (productId: number, quantity: number) => Promise<void>;
  removeFromCart: (productId: number) => Promise<void>;
  clearCart: () => Promise<void>;
  checkout: (beforeReset?: Promise<void>) => Promise<number>;
  clearLocalCart: () => void;

  applyPromoCode: (code: string) => Promise<{ ok: boolean; message: string }>;
  revalidatePromo: () => Promise<void>;
  removePromo: () => void;

  getTotalItems: () => number;
  getRawTotalPrice: () => number;
  getTotalPrice: () => number;
}

const EMPTY_PROMO = {
  promoCode: null,
  discountAmount: 0,
  fixed_discount_value: null,
  percent_discount_value: null,
  discountType: null as 'percent' | 'fixed' | null,
  promoNotice: null as string | null,
};

export const useCartStore = create<CartState>((set, get) => ({
  items: [],
  loading: false,
  error: null,
  ...EMPTY_PROMO,

  fetchCart: async () => {
    const token = useAuthStore.getState().token;
    if (!token) {
      set({ items: [], error: null, ...EMPTY_PROMO });
      return;
    }

    set({ loading: true, error: null });
    try {
      const cartRows = await getCartApi(token);

      if (!Array.isArray(cartRows) || cartRows.length === 0) {
        set({ items: [], loading: false, ...EMPTY_PROMO });
        return;
      }

      const isEnriched = cartRows.every(
        (row) => typeof row.name === 'string' && typeof row.price === 'number'
      );

      if (isEnriched) {
        const syncedItems: CartItem[] = cartRows.map((row) => ({
          id: row.product_id,
          title: row.name!,
          price: row.price!,
          category: row.category ?? '',
          image: row.image ?? '',
          is_available: row.is_available ?? true,
          quantity: row.quantity,
        }));
        set({ items: syncedItems, loading: false });
        if (get().promoCode) {
          await get().revalidatePromo();
        }
        return;
      }

      const products = await getProducts();
      const productsMap = new Map(products.map((p) => [p.id, p]));

      const syncedItems: CartItem[] = cartRows
        .map((row) => {
          const product = productsMap.get(row.product_id);
          if (!product) return null;
          return { ...product, quantity: row.quantity };
        })
        .filter((item): item is CartItem => item !== null);

      set({ items: syncedItems, loading: false });
      if (get().promoCode) {
        await get().revalidatePromo();
      }
    } catch {
      set({ error: 'Не удалось загрузить корзину', loading: false });
    }
  },

  addToCart: async (product: Product, quantity = 1) => {
    const token = useAuthStore.getState().token;
    if (!token || product.is_available === false) return;

    set({ error: null });
    try {
      await addCartItemApi(product.id, quantity, token);

      set((state) => {
        const existing = state.items.find((item) => item.id === product.id);
        if (existing) {
          return {
            items: state.items.map((item) =>
              item.id === product.id
                ? { ...item, quantity: item.quantity + quantity }
                : item
            ),
          };
        }
        return { items: [...state.items, { ...product, quantity }] };
      });

      if (get().promoCode) {
        await get().revalidatePromo();
      }
    } catch {
      set({ error: 'Не удалось добавить товар в корзину' });
    }
  },

  updateQuantity: async (productId: number, quantity: number) => {
    const token = useAuthStore.getState().token;
    if (!token) return;

    if (quantity <= 0) {
      await get().removeFromCart(productId);
      return;
    }

    set({ error: null });
    try {
      await updateCartQuantityApi(productId, quantity, token);
      set((state) => ({
        items: state.items.map((item) =>
          item.id === productId ? { ...item, quantity } : item
        ),
      }));

      if (get().promoCode) {
        await get().revalidatePromo();
      }
    } catch {
      set({ error: 'Не удалось обновить количество товара' });
    }
  },

  removeFromCart: async (productId: number) => {
    const token = useAuthStore.getState().token;
    if (!token) return;

    set({ error: null });
    try {
      await removeCartItemApi(productId, token);
      set((state) => ({
        items: state.items.filter((item) => item.id !== productId),
      }));

      if (get().items.length === 0) {
        set({ ...EMPTY_PROMO });
      } else if (get().promoCode) {
        await get().revalidatePromo();
      }
    } catch {
      set({ error: 'Не удалось удалить товар из корзины' });
    }
  },

  clearCart: async () => {
    const token = useAuthStore.getState().token;
    if (!token) return;

    set({ error: null });
    try {
      await clearCartApi(token);
      set({ items: [], ...EMPTY_PROMO });
    } catch {
      set({ error: 'Не удалось очистить корзину' });
    }
  },

  checkout: async (beforeReset) => {
    const token = useAuthStore.getState().token;
    if (!token) throw new Error('Необходимо авторизоваться');

    set({ loading: true, error: null });
    try {
      const res = await checkoutApi(token);
      if (!Number.isSafeInteger(res.order_id) || res.order_id <= 0) {
        throw new Error('Сервер не вернул номер заказа');
      }
      await beforeReset;
      get().clearLocalCart();
      return res.order_id;
    } catch (err) {
      if (err instanceof GatewayError && err.status === 400 && useAuthStore.getState().token === token) {
        await get().fetchCart();
      }
      if (useAuthStore.getState().token === token) {
        set({ error: err instanceof Error ? err.message : 'Не удалось оформить заказ', loading: false });
      }
      throw err;
    }
  },

  clearLocalCart: () => set({ items: [], loading: false, error: null, ...EMPTY_PROMO }),

  applyPromoCode: async (code: string) => {
    const token = useAuthStore.getState().token;
    if (!token) {
      return { ok: false, message: 'Необходимо авторизоваться' };
    }

    const cleanCode = code.trim().toUpperCase();
    if (!cleanCode) {
      return { ok: false, message: 'Введите промокод' };
    }

    try {
      const res = await applyPromoApi(cleanCode, token);
      if (!get().items.length) return { ok: false, message: 'Корзина пуста' };

      if (!res.is_valid) {
        return {
          ok: false,
          message: res.message || 'Промокод не найден или неактивен',
        };
      }

      const discountAmount = Number(res.discount_amount) || 0;
      
      set({
        promoCode: res.code || cleanCode,
        discountAmount,
        discountType: res.discount_type ?? null,
        fixed_discount_value: res.fixed_discount_value ?? null,
        percent_discount_value: res.percent_discount_value ?? null,
        promoNotice: null,
      });

      return {
        ok: true,
        message: res.message || 'Промокод успешно применен',
      };
    } catch (err) {
      return {
        ok: false,
        message:
          err instanceof Error
            ? err.message
            : 'Не удалось проверить промокод',
      };
    }
  },

  // Пересчитывает скидку при изменении состава/количества товаров в корзине
  revalidatePromo: async () => {
    const { promoCode, items } = get();
    const token = useAuthStore.getState().token;

    if (!promoCode || !token || items.length === 0) {
      set({ ...EMPTY_PROMO });
      return;
    }

    try {
      const res = await applyPromoApi(promoCode, token);
      if (get().promoCode !== promoCode) return;
      if (res.is_valid) {
        set({
          promoCode: res.code || promoCode,
          discountAmount: Number(res.discount_amount) || 0,
          discountType: res.discount_type ?? null,
          fixed_discount_value: res.fixed_discount_value ?? null,
          percent_discount_value: res.percent_discount_value ?? null,
          promoNotice: null,
        });
      } else {
        // Например, сумма корзины стала меньше min_order_amount
        set({
          ...EMPTY_PROMO,
          promoNotice: res.message || 'Промокод больше не применим к корзине',
        });
      }
    } catch {
      set({ ...EMPTY_PROMO });
    }
  },

  removePromo: () => set({ ...EMPTY_PROMO }),

  getTotalItems: () =>
    get().items.reduce((sum, item) => sum + item.quantity, 0),

  getRawTotalPrice: () =>
    get().items.reduce((sum, item) => sum + item.price * item.quantity, 0),

  getTotalPrice: () => {
    const raw = get().getRawTotalPrice();
    const discount = get().discountAmount;
    return Math.max(0, Number((raw - discount).toFixed(2)));
  },
}));
