import { request } from './request'
import type {
  CompletionStatus,
  DuplicateReviewCandidate,
  Review,
  ReviewHistoryPage,
  ReviewPageResponse,
  ReviewSort,
  ReviewStatus,
  ReviewType,
  SaveMeaningDecision,
  SaveReviewType,
  UsageDecision,
} from './types'

type ReviewQueueRequest = {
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
  reviewId: string, before: number | null, signal?: AbortSignal,
): Promise<ReviewHistoryPage> {
  const page = before === null ? '' : `?before=${before}`
  const response = await request(`/api/reviews/${reviewId}/history${page}`, { signal })
  return response.json()
}

export async function getDuplicateReviewCandidates(
  query: string,
  excludedReviewId: string,
  page: number,
  signal?: AbortSignal,
): Promise<DuplicateReviewCandidate[]> {
  const parameters = new URLSearchParams({ query, excludedReviewId, page: String(page) })
  const response = await request(`/api/reviews/duplicate-candidates?${parameters}`, { signal })
  return response.json()
}

export async function markReady(id: string): Promise<Review> {
  const response = await request(`/api/reviews/${id}/mark-ready`, { method: 'POST' })
  return response.json()
}

export async function discard(id: string): Promise<Review> {
  const response = await request(`/api/reviews/${id}/discard`, { method: 'POST' })
  return response.json()
}

export async function take(id: string): Promise<Review> {
  const response = await request(`/api/reviews/${id}/take`, { method: 'POST' })
  return response.json()
}

export async function release(id: string): Promise<Review> {
  const response = await request(`/api/reviews/${id}/release`, { method: 'POST' })
  return response.json()
}

export async function completeReview(id: string, status: CompletionStatus, completionNote: string): Promise<Review> {
  const response = await request(`/api/reviews/${id}/completion`, {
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
