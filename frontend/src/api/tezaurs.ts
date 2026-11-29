import { request } from './request'
import type { TezaursEntryCandidate, TezaursFormOptions } from './types'

export async function searchEntries(query: string, signal?: AbortSignal): Promise<TezaursEntryCandidate[]> {
  const response = await request(`/api/tezaurs/entries?query=${encodeURIComponent(query)}`, { signal })
  return response.json()
}

export async function getFormOptions(signal?: AbortSignal): Promise<TezaursFormOptions> {
  const response = await request('/api/tezaurs/form-options', { signal })
  return response.json()
}

export async function getEntry(entryId: number, signal?: AbortSignal): Promise<TezaursEntryCandidate> {
  const response = await request(`/api/tezaurs/entries/${entryId}`, { signal })
  return response.json()
}
