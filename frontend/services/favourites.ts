import { gatewayFetch } from './api';
import { Product } from './products';

export type RawFavouriteItem =
  | Product
  | { product_id: number }
  | { productId: number }
  | number;

export function extractFavouriteIds(items: RawFavouriteItem[]): number[] {
  return items
    .map((item) => {
      if (typeof item === 'number') return item;
      if ('product_id' in item) return item.product_id;
      if ('productId' in item) return item.productId;
      return item.id;
    })
    .filter((id): id is number => typeof id === 'number');
}

export function isFullProduct(item: RawFavouriteItem): item is Product {
  return (
    typeof item === 'object' &&
    item !== null &&
    'title' in item &&
    'price' in item
  );
}

// GET /api/favourites
export function getFavourites(token: string): Promise<RawFavouriteItem[]> {
  return gatewayFetch<RawFavouriteItem[]>('/api/favourites', {
    method: 'GET',
    headers: {
      Authorization: `Bearer ${token}`,
    },
  });
}

// POST /api/favourites
export function addFavourite(productId: number, token: string): Promise<unknown> {
  return gatewayFetch('/api/favourites', {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${token}`,
    },
    body: JSON.stringify({ product_id: productId }),
  });
}

// DELETE /api/favourites/:product_id
export function removeFavourite(productId: number, token: string): Promise<unknown> {
  return gatewayFetch(`/api/favourites/${productId}`, {
    method: 'DELETE',
    headers: {
      Authorization: `Bearer ${token}`,
    },
  });
}