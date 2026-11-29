import { request } from './request'
import type { CurrentUser } from './types'

export async function getCurrentUser(signal?: AbortSignal): Promise<CurrentUser> {
  const response = await request('/api/me', { signal })
  return response.json()
}
