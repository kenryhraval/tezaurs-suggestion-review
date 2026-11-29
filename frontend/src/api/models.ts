import { request } from './request'
import type { ModelOptionResponse } from './types'

export async function getClusteringModels(signal?: AbortSignal): Promise<ModelOptionResponse[]> {
  const response = await request('/api/models/cluster', { signal })
  return response.json()
}

export async function getDefinitionModels(signal?: AbortSignal): Promise<ModelOptionResponse[]> {
  const response = await request('/api/models/define', { signal })
  return response.json()
}
