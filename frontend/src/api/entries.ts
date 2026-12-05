import { request } from './request'
import type { Entry, Lexeme, SaveEntry, SaveLexeme } from './types'

export async function getEntry(reviewId: string, signal?: AbortSignal): Promise<Entry | null> {
  const response = await request(`/api/reviews/${reviewId}/entry`, { signal })
  if (response.status === 204) {
    return null
  }
  return response.json()
}

export async function updateEntry(
  reviewId: string,
  entry: SaveEntry,
): Promise<Entry> {
  const response = await request(
    `/api/reviews/${reviewId}/entry`,
    { method: 'PUT', body: JSON.stringify(entry) },
  )
  return response.json()
}

export async function createLexeme(
  reviewId: string,
  lexeme: SaveLexeme,
): Promise<Lexeme> {
  const response = await request(
    `/api/reviews/${reviewId}/entry/lexemes`,
    { method: 'POST', body: JSON.stringify(lexeme) },
  )
  return response.json()
}

export async function updateLexeme(
  reviewId: string,
  lexemeId: string,
  lexeme: SaveLexeme,
): Promise<Lexeme> {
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
