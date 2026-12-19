import { gatewayFetch } from './api';

export interface Product {
  id: number;
  title: string;
  category: string;
  price: number;
  image: string;
  is_available?: boolean;
}

export interface ProductInput {
  name: string;
  category: string;
  price: number;
  image: string;
  is_available: boolean;
}

interface ProductDTO {
  id: number;
  name?: string;
  title?: string;
  category: string;
  price: number | string;
  image: string;
  is_available?: boolean;
}

export async function getMenu() {
  const raw = await gatewayFetch<ProductDTO[] | { content?: ProductDTO[] } | null>('/api/menu', {
    method: 'GET',
  });
  return Array.isArray(raw) ? raw : raw?.content ?? [];
}

export async function getProducts(): Promise<Product[]> {
  const list = await getMenu();

  return list.map((item) => ({
    id: item.id,
    title: item.title ?? item.name ?? '',
    category: item.category,
    price: Number(item.price),
    image: item.image,
    is_available: item.is_available ?? true,
  }));
}

export function createProduct(product: ProductInput) {
  return gatewayFetch<ProductDTO>('/api/menu', {
    method: 'POST',
    body: JSON.stringify(product),
  });
}

export function updateProduct(id: number, product: ProductInput) {
  return gatewayFetch<unknown>(`/api/menu/${id}`, {
    method: 'PUT',
    body: JSON.stringify(product),
  });
}

export function deleteProduct(id: number) {
  return gatewayFetch<unknown>(`/api/menu/${id}`, { method: 'DELETE' });
}
