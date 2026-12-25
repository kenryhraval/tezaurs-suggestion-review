import { request } from './request'
import type { SaveSense, SavedExampleCounts, SavedExamplePage, Sense } from './types'

export async function listSenses(reviewId: string, signal?: AbortSignal): Promise<Sense[]> {
  const response = await request(`/api/reviews/${reviewId}/senses`, { signal })
  return response.json()
}

// Changes return all senses of the review, in display order, because they can renumber siblings.
// New senses start unapproved.
export async function createSense(reviewId: string, sense: Omit<SaveSense, 'approved'>): Promise<Sense[]> {
  const response = await request(`/api/reviews/${reviewId}/senses`, {
    method: 'POST',
    body: JSON.stringify({ gloss: sense.gloss, parentSenseId: sense.parentSenseId }),
  })
  return response.json()
}

export async function updateSense(reviewId: string, senseId: string, sense: SaveSense): Promise<Sense[]> {
  const response = await request(`/api/reviews/${reviewId}/senses/${senseId}`, {
    method: 'PUT',
    body: JSON.stringify({ gloss: sense.gloss, parentSenseId: sense.parentSenseId, approved: sense.approved }),
  })
  return response.json()
}

export async function mergeSenses(reviewId: string, sourceSenseId: string, targetSenseId: string): Promise<Sense[]> {
  const response = await request(`/api/reviews/${reviewId}/senses/${sourceSenseId}/merge`, {
    method: 'POST', body: JSON.stringify({ targetSenseId }),
  })
  return response.json()
}

export async function moveSense(reviewId: string, senseId: string, adjacentSenseId: string): Promise<Sense[]> {
  const response = await request(`/api/reviews/${reviewId}/senses/${senseId}/move`, {
    method: 'POST',
    body: JSON.stringify({ adjacentSenseId }),
  })
  return response.json()
}

export async function detachSense(reviewId: string, senseId: string): Promise<Sense[]> {
  const response = await request(`/api/reviews/${reviewId}/senses/${senseId}/detach`, { method: 'POST' })
  return response.json()
}

export async function deleteSense(reviewId: string, senseId: string): Promise<Sense[]> {
  const response = await request(`/api/reviews/${reviewId}/senses/${senseId}`, { method: 'DELETE' })
  return response.json()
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
