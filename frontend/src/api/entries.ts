import { request } from './request'
import type { Entry, Lexeme, SaveEntry, SaveLexeme } from './types'

export async function getEntry(reviewId: string, signal?: AbortSignal): Promise<Entry | null> {
  const response = await request(`/api/reviews/${reviewId}/entry`, { signal })
  if (response.status === 204) {
    return null
  }
  return response.json()
}

// Sends only the editable fields, so a whole entry can be passed
export async function updateEntry(reviewId: string, entry: SaveEntry): Promise<Entry> {
  const { heading, type, etymology, normativeComment, scientificName, source, notes } = entry
  const response = await request(`/api/reviews/${reviewId}/entry`, {
    method: 'PUT',
    body: JSON.stringify({ heading, type, etymology, normativeComment, scientificName, source, notes }),
  })
  return response.json()
}

// Lexemes are sent with only their editable fields, so a whole lexeme can be passed
function lexemeBody({ lemma, primary, roleId, paradigmId, stem1, stem2, stem3 }: SaveLexeme) {
  return JSON.stringify({ lemma, primary, roleId, paradigmId, stem1, stem2, stem3 })
}

export async function createLexeme(reviewId: string, lexeme: SaveLexeme): Promise<Lexeme> {
  const response = await request(`/api/reviews/${reviewId}/entry/lexemes`, { method: 'POST', body: lexemeBody(lexeme) })
  return response.json()
}

export async function updateLexeme(reviewId: string, lexemeId: string, lexeme: SaveLexeme): Promise<Lexeme> {
  const response = await request(`/api/reviews/${reviewId}/entry/lexemes/${lexemeId}`, {
    method: 'PUT', body: lexemeBody(lexeme),
  })
  return response.json()
}

export async function deleteLexeme(
  reviewId: string,
  lexemeId: string,
): Promise<void> {
  await request(`/api/reviews/${reviewId}/entry/lexemes/${lexemeId}`, { method: 'DELETE' })
}
