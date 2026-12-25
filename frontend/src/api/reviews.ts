import { request } from './request'
import type {
  CompletionStatus,
  DuplicateReviewCandidate,
  Review,
  ReviewHistoryItem,
  ReviewPageResponse,
  ReviewSort,
  ReviewStatus,
  ReviewType,
  SaveMeaningDecision,
  SaveReviewType,
  SlicePage,
  UsageDecision,
} from './types'

export type ReviewQueueRequest = {
  status: ReviewStatus | null
  typeFilter: ReviewType | null
  assignee: string | null
  query: string
  page: number
  size: number
  sort: ReviewSort
}

export async function listReviews(
  { status, typeFilter, assignee, query, page, size, sort }: ReviewQueueRequest,
  signal?: AbortSignal,
): Promise<ReviewPageResponse> {
  const parameters = new URLSearchParams({
    query,
    page: String(page),
    size: String(size),
    sort,
  })
  if (status !== null) {
    parameters.set('status', status)
  }
  if (typeFilter !== null) {
    parameters.set('types', typeFilter)
  }
  if (assignee !== null) {
    parameters.set('assignee', assignee)
  }
  const response = await request(`/api/reviews?${parameters}`, { signal })
  return response.json()
}

export async function listAssignees(signal?: AbortSignal): Promise<string[]> {
  const response = await request('/api/reviews/assignees', { signal })
  return response.json()
}

export async function changeReviewLock(reviewId: string, locked: boolean): Promise<Review> {
  const response = await request(`/api/reviews/${reviewId}/lock`, {
    method: 'POST',
    body: JSON.stringify({ locked }),
  })
  return response.json()
}

export async function getReviewByPublicId(publicId: string, signal?: AbortSignal): Promise<Review> {
  const response = await request(`/api/reviews/by-public-id/${publicId}`, { signal })
  return response.json()
}

export async function getReviewHistory(
  reviewId: string, page: number, signal?: AbortSignal,
): Promise<SlicePage<ReviewHistoryItem>> {
  const response = await request(`/api/reviews/${reviewId}/history?page=${page}`, { signal })
  return response.json()
}

export async function getDuplicateReviewCandidates(
  query: string,
  excludedReviewId: string,
  page: number,
  signal?: AbortSignal,
): Promise<SlicePage<DuplicateReviewCandidate>> {
  const parameters = new URLSearchParams({ query, excludedReviewId, page: String(page) })
  const response = await request(`/api/reviews/duplicate-candidates?${parameters}`, { signal })
  return response.json()
}

export async function markReady(reviewId: string): Promise<Review> {
  const response = await request(`/api/reviews/${reviewId}/mark-ready`, { method: 'POST' })
  return response.json()
}

export async function discard(reviewId: string): Promise<Review> {
  const response = await request(`/api/reviews/${reviewId}/discard`, { method: 'POST' })
  return response.json()
}

export async function take(reviewId: string): Promise<Review> {
  const response = await request(`/api/reviews/${reviewId}/take`, { method: 'POST' })
  return response.json()
}

export async function release(reviewId: string): Promise<Review> {
  const response = await request(`/api/reviews/${reviewId}/release`, { method: 'POST' })
  return response.json()
}

export async function completeReview(reviewId: string, status: CompletionStatus, completionNote: string): Promise<Review> {
  const response = await request(`/api/reviews/${reviewId}/completion`, {
    method: 'POST',
    body: JSON.stringify({ status, completionNote }),
  })
  return response.json()
}

export async function mergeIntoReview(reviewId: string, sourceReviewIds: string[]): Promise<Review> {
  const response = await request(`/api/reviews/${reviewId}/merge`, {
    method: 'POST',
    body: JSON.stringify(sourceReviewIds),
  })
  return response.json()
}

export async function updateReviewTitle(reviewId: string, title: string): Promise<Review> {
  const response = await request(`/api/reviews/${reviewId}/term-correction`, {
    method: 'POST',
    body: JSON.stringify({ reviewedTerm: title }),
  })
  return response.json()
}

export async function moveSuggestionToNewReview(reviewId: string, suggestionId: number): Promise<Review> {
  const response = await request(`/api/reviews/${reviewId}/suggestions/${suggestionId}`, {
    method: 'DELETE',
  })
  return response.json()
}

export async function changeReviewType(reviewId: string, selection: SaveReviewType): Promise<Review> {
  const response = await request(`/api/reviews/${reviewId}/type`, {
    method: 'POST',
    body: JSON.stringify(selection),
  })
  return response.json()
}

export async function recordTezaursMeaningCheck(reviewId: string, decision: SaveMeaningDecision): Promise<Review> {
  const response = await request(`/api/reviews/${reviewId}/tezaurs-meaning`, {
    method: 'POST',
    body: JSON.stringify(decision),
  })
  return response.json()
}

export async function recordUsageDecision(reviewId: string, decision: UsageDecision): Promise<Review> {
  const response = await request(`/api/reviews/${reviewId}/usage/decision`, {
    method: 'POST', body: JSON.stringify({ decision }),
  })
  return response.json()
}
