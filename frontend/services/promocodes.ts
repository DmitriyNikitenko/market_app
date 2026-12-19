import { gatewayFetch } from './api';

export interface PromoInput {
  code: string;
  discount_type: 'percent' | 'fixed';
  discount_value: string;
  min_order_amount: string;
  max_discount_amount: string | null;
  is_active: boolean;
  valid_until: string | null;
}

export interface PromoCode extends Omit<PromoInput, 'discount_value' | 'min_order_amount' | 'max_discount_amount'> {
  id: number;
  discount_value: string | number;
  min_order_amount: string | number | null;
  max_discount_amount: string | number | null;
}

const path = '/api/promocodes';

export function getPromocodes() {
  return gatewayFetch<PromoCode[]>(path, { cache: 'no-store' });
}

export function savePromocode(id: number | null, input: PromoInput) {
  return gatewayFetch<PromoCode>(id === null ? path : `${path}/${id}`, {
    method: id === null ? 'POST' : 'PATCH',
    body: JSON.stringify(input),
  });
}

export function deletePromocode(id: number) {
  return gatewayFetch<void>(`${path}/${id}`, { method: 'DELETE' });
}
