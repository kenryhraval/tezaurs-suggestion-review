import { request } from './request'
import type {
  CorpusSearchResult,
  Example,
  ExampleSourceCount,
  SaveCorpusExample,
  SaveExternalExample,
  SavedExamplePage,
  SelectCorpusExamples,
} from './types'

export async function getExamplesPage(reviewId: string, page: number, size: number,
  filters: { source?: Example['source']; corpus?: string; query?: string; unassigned?: boolean },
  signal?: AbortSignal,
): Promise<SavedExamplePage> {
  const parameters = new URLSearchParams({ page: String(page), size: String(size) })
  if (filters.source) parameters.set('source', filters.source)
  if (filters.corpus) parameters.set('corpus', filters.corpus)
  if (filters.query) parameters.set('query', filters.query)
  if (filters.unassigned) parameters.set('unassigned', 'true')
  const response = await request(`/api/reviews/${reviewId}/examples?${parameters}`, { signal })
  return response.json()
}

export async function searchCorpus(
  reviewId: string, query: string, corpus: string, page: number, includeWordForms: boolean, signal?: AbortSignal,
): Promise<CorpusSearchResult> {
  // The corpus endpoint numbers pages from 1. The frontend counts from 0.
  const parameters = new URLSearchParams({ corpus, query, page: String(page + 1), exactOnly: String(!includeWordForms) })
  const response = await request(`/api/reviews/${reviewId}/examples/search?${parameters}`, { signal })
  const result: CorpusSearchResult = await response.json()
  return { ...result, page: result.page - 1 }
}

export async function getExampleCountsBySource(reviewId: string, query: string, signal?: AbortSignal): Promise<ExampleSourceCount[]> {
  const parameters = new URLSearchParams({ query })
  const response = await request(`/api/reviews/${reviewId}/examples/stats?${parameters}`, { signal })
  return response.json()
}

// Both kinds of example are saved through one endpoint; the source tells them apart
export async function saveCorpusExample(reviewId: string, example: SaveCorpusExample): Promise<Example> {
  const { corpus, tokenNumber, query, citation, matchStart, matchEnd, reference } = example
  const response = await request(`/api/reviews/${reviewId}/examples`, {
    method: 'POST',
    body: JSON.stringify({ source: 'CORPUS', corpus, tokenNumber, query, citation, matchStart, matchEnd, reference }),
  })
  return response.json()
}

export async function saveExternalExample(reviewId: string, example: SaveExternalExample): Promise<Example> {
  const { query, citation, url } = example
  const response = await request(`/api/reviews/${reviewId}/examples`, {
    method: 'POST', body: JSON.stringify({ source: 'EXTERNAL', query, citation, url }),
  })
  return response.json()
}

export async function updateExample(reviewId: string, exampleId: string, senseId: string | null, approved: boolean): Promise<Example> {
  const response = await request(`/api/reviews/${reviewId}/examples/${exampleId}`, {
    method: 'PUT', body: JSON.stringify({ senseId, approved }),
  })
  return response.json()
}

export async function deleteExample(reviewId: string, exampleId: string): Promise<void> {
  await request(`/api/reviews/${reviewId}/examples/${exampleId}`, { method: 'DELETE' })
}

export async function deleteExamplesBySource(reviewId: string, corpus: string | null): Promise<void> {
  const parameters = new URLSearchParams(corpus === null ? { source: 'EXTERNAL' } : { corpus })
  await request(`/api/reviews/${reviewId}/examples?${parameters}`, { method: 'DELETE' })
}

export async function selectCorpusExamples(reviewId: string, selection: SelectCorpusExamples): Promise<void> {
  const { includeWordForms, ...requestBody } = selection
  await request(`/api/reviews/${reviewId}/examples/select`, {
    method: 'POST', body: JSON.stringify({ ...requestBody, exactOnly: !includeWordForms }),
  })
}
