import { request } from './request'
import type { SaveSense, SavedExampleCounts, SavedExamplePage, Sense } from './types'

export async function listSenses(reviewId: string, signal?: AbortSignal): Promise<Sense[]> {
  const response = await request(`/api/reviews/${reviewId}/senses`, { signal })
  return response.json()
}

export async function saveSense(reviewId: string, sense: SaveSense): Promise<Sense> {
  const path = `/api/reviews/${reviewId}/senses`
  const response = await request(sense.id ? `${path}/${sense.id}` : path, {
    method: sense.id ? 'PUT' : 'POST',
    body: JSON.stringify({
      gloss: sense.gloss,
      approved: sense.approved,
      parentSenseId: sense.parentSenseId,
      flags: sense.flags,
    }),
  })
  return response.json()
}

export async function mergeSenses(reviewId: string, sourceSenseId: string, targetSenseId: string): Promise<Sense> {
  const response = await request(`/api/reviews/${reviewId}/senses/${sourceSenseId}/merge`, {
    method: 'POST', body: JSON.stringify({ targetSenseId }),
  })
  return response.json()
}

export async function deleteSense(reviewId: string, senseId: string): Promise<void> {
  await request(`/api/reviews/${reviewId}/senses/${senseId}`, { method: 'DELETE' })
}

export async function getSenseExamplesPage(reviewId: string, senseId: string, page: number, size: number,
  approvedOnly: boolean, signal?: AbortSignal,
): Promise<SavedExamplePage> {
  const parameters = new URLSearchParams({ page: String(page), size: String(size), approvedOnly: String(approvedOnly) })
  const response = await request(`/api/reviews/${reviewId}/senses/${senseId}/examples?${parameters}`, { signal })
  return response.json()
}

export async function getExampleCountsBySense(reviewId: string, signal?: AbortSignal): Promise<SavedExampleCounts> {
  const response = await request(`/api/reviews/${reviewId}/senses/examples/stats`, { signal })
  return response.json()
}
