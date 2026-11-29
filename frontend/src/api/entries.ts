import { request } from './request'
import type { EntryDraft, LexemeDraft, SaveEntryDraft, SaveLexemeDraft } from './types'

export async function getEntry(reviewId: string, signal?: AbortSignal): Promise<EntryDraft | null> {
  const response = await request(`/api/reviews/${reviewId}/entry`, { signal })
  if (response.status === 204) {
    return null
  }
  return response.json()
}

export async function updateEntry(
  reviewId: string,
  draft: SaveEntryDraft,
): Promise<EntryDraft> {
  const response = await request(
    `/api/reviews/${reviewId}/entry`,
    { method: 'PUT', body: JSON.stringify(draft) },
  )
  return response.json()
}

export async function createLexeme(
  reviewId: string,
  lexeme: SaveLexemeDraft,
): Promise<LexemeDraft> {
  const response = await request(
    `/api/reviews/${reviewId}/entry/lexemes`,
    { method: 'POST', body: JSON.stringify(lexeme) },
  )
  return response.json()
}

export async function updateLexeme(
  reviewId: string,
  lexemeId: string,
  lexeme: SaveLexemeDraft,
): Promise<LexemeDraft> {
  const response = await request(
    `/api/reviews/${reviewId}/entry/lexemes/${lexemeId}`,
    { method: 'PUT', body: JSON.stringify(lexeme) },
  )
  return response.json()
}

export async function deleteLexeme(
  reviewId: string,
  lexemeId: string,
): Promise<void> {
  await request(`/api/reviews/${reviewId}/entry/lexemes/${lexemeId}`, { method: 'DELETE' })
}
