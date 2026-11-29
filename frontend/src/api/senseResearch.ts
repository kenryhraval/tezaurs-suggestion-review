import { request } from './request'
import type { Sense } from './types'

export async function regroupSenses(reviewId: string, modelId: string, additionalInstructions: string): Promise<Sense[]> {
  const response = await request(`/api/reviews/${reviewId}/sense-research/regroup`, {
    method: 'POST', body: JSON.stringify({ modelId, additionalInstructions }),
  })
  return response.json()
}

export async function generateSenseDefinitions(reviewId: string, modelId: string, additionalInstructions: string): Promise<Sense[]> {
  const response = await request(`/api/reviews/${reviewId}/sense-research/definitions`, {
    method: 'POST', body: JSON.stringify({ modelId, additionalInstructions }),
  })
  return response.json()
}
