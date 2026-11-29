import { request } from './request'
import type { Sense } from './types'

export async function clusterExamples(reviewId: string, modelId: string): Promise<Sense[]> {
  const response = await request(`/api/reviews/${reviewId}/senses/cluster`, {
    method: 'POST', body: JSON.stringify({ modelId }),
  })
  return response.json()
}

export async function generateSenseDefinition(
  reviewId: string,
  senseId: string,
  modelId: string,
): Promise<Sense> {
  const response = await request(`/api/reviews/${reviewId}/senses/${senseId}/definition`, {
    method: 'POST', body: JSON.stringify({ modelId }),
  })
  return response.json()
}
