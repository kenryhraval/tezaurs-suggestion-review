import { request } from './request'
import type { CorpusMatchCount } from './types'

export async function getCorpusCounts(query: string, exactOnly: boolean, signal?: AbortSignal): Promise<CorpusMatchCount[]> {
  const parameters = new URLSearchParams({ query, exactOnly: String(exactOnly) })
  const response = await request(`/api/corpora?${parameters}`, { signal })
  return response.json()
}
