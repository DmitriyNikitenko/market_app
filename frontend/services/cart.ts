import { gatewayFetch } from './api';

export interface CartItemDTO {
  id?: number;
  user_id?: number;
  product_id: number;
  quantity: number;
  name?: string;
  price?: number;
  category?: string;
  image?: string;
  is_available?: boolean;
}

export interface CheckoutResponse {
  message: string;
  order_id: number;
}

// GET /api/cart
export function getCartApi(token: string): Promise<CartItemDTO[]> {
  return gatewayFetch<CartItemDTO[]>('/api/cart', {
    method: 'GET',
    headers: { Authorization: `Bearer ${token}` },
  });
}

// POST /api/cart — добавить товар (прибавляет quantity)
export function addCartItemApi(
  productId: number,
  quantity: number,
  token: string
): Promise<{ message: string }> {
  return gatewayFetch<{ message: string }>('/api/cart', {
    method: 'POST',
    headers: { Authorization: `Bearer ${token}` },
    body: JSON.stringify({ product_id: productId, quantity }),
  });
}

// PUT /api/cart — выставить точное количество
export function updateCartQuantityApi(
  productId: number,
  quantity: number,
  token: string
): Promise<{ message: string }> {
  return gatewayFetch<{ message: string }>('/api/cart', {
    method: 'PUT',
    headers: { Authorization: `Bearer ${token}` },
    body: JSON.stringify({ product_id: productId, quantity }),
  });
}

// DELETE /api/cart/:product_id — удалить одну позицию
export function removeCartItemApi(
  productId: number,
  token: string
): Promise<{ message: string }> {
  return gatewayFetch<{ message: string }>(`/api/cart/${productId}`, {
    method: 'DELETE',
    headers: { Authorization: `Bearer ${token}` },
  });
}

// DELETE /api/cart — очистить всю корзину
export function clearCartApi(token: string): Promise<{ message: string }> {
  return gatewayFetch<{ message: string }>('/api/cart', {
    method: 'DELETE',
    headers: { Authorization: `Bearer ${token}` },
  });
}

// POST /api/checkout
export function checkoutApi(token: string): Promise<CheckoutResponse> {
  return gatewayFetch<CheckoutResponse>('/api/checkout', {
    method: 'POST',
    headers: { Authorization: `Bearer ${token}` },
  });
}


export interface ApplyPromoResponse {
  is_valid: boolean;
  code: string;
  discount_type?: 'percent' | 'fixed' | null;
  discount_amount?: number | string | null;
  final_total?: number | string | null;
  fixed_discount_value?: number | string | null;
  percent_discount_value?: number | string | null;
  message: string;
}

// POST /api/cart/promo — проверка промокода через order_service -> promo_service
export function applyPromoApi(
  code: string,
  token: string
): Promise<ApplyPromoResponse> {
  return gatewayFetch<ApplyPromoResponse>('/api/cart/promo', {
    method: 'POST',
    headers: { Authorization: `Bearer ${token}` },
    body: JSON.stringify({ code }),
  });
}