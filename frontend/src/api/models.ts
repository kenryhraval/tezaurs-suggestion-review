import { request } from './request'
import type { ModelOperation, SenseModelOption } from './types'

export async function getSenseModelOptions(signal?: AbortSignal): Promise<SenseModelOption[]> {
  const response = await request('/api/sense-models', { signal })
  return response.json()
}

export async function getModelPrompt(operation: ModelOperation, signal?: AbortSignal): Promise<string> {
  const response = await request(`/api/sense-models/prompts/${operation}`, { signal })
  return response.text()
}
