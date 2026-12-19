import { useAuthStore } from '@/store/useAuthStore';

export const GATEWAY_URL =
  process.env.NEXT_PUBLIC_GATEWAY_URL || 'http://localhost:8080';

export class GatewayError extends Error {
  constructor(message: string, public readonly status: number) {
    super(message);
    this.name = 'GatewayError';
  }
}

export async function gatewayFetch<T>(
  path: string,
  options: RequestInit = {}
): Promise<T> {
  const token = useAuthStore.getState().token;

  const response = await fetch(`${GATEWAY_URL}${path}`, {
    ...options,
    headers: {
      'Content-Type': 'application/json',
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
      ...options.headers,
    },
  });

  const contentType = response.headers.get('Content-Type') ?? '';
  const body = await response.text();
  let data;
  try {
    data = JSON.parse(body);
  } catch {
    data = contentType.includes('text/plain') ? body.trim() : null;
  }

  if (!response.ok) {
    // Если токен протух или невалиден — сбрасываем сессию
    if (response.status === 401) {
      useAuthStore.getState().logout();
    }
    const details = data?.details ?? data?.detail ?? data?.message ?? data?.error;
    const message = typeof details === 'string' ? details
      : Array.isArray(details) ? details.map((issue) => issue.msg).filter(Boolean).join('. ')
      : typeof data === 'string' && !contentType.includes('text/html') ? data : '';
    throw new GatewayError(message || 'Ошибка запроса к Gateway', response.status);
  }

  return data as T;
}
