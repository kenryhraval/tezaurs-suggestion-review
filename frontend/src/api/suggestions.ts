import { request } from './request'

export async function getSuggestionCounts(signal?: AbortSignal): Promise<{ suggestions: number; reviews: number }> {
  const response = await request('/api/suggestions/counts', { signal })
  return response.json()
}
