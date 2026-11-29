import { request } from './request'
import type {
  DuplicateReviewCandidate,
  Review,
  ReviewPageResponse,
  ReviewSort,
  ReviewStatus,
  ReviewType,
  SaveReviewType,
  UsageDecision,
} from './types'

export async function listReviews(
  status: ReviewStatus | null,
  query: string,
  page: number,
  size: number,
  sort: ReviewSort,
  types: ReviewType[] = [],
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
  for (const type of types) {
    parameters.append('types', type)
  }
  const response = await request(`/api/reviews?${parameters}`, { signal })
  return response.json()
}

export async function getReviewByPublicId(publicId: string, signal?: AbortSignal): Promise<Review> {
  const response = await request(`/api/reviews/by-public-id/${publicId}`, { signal })
  return response.json()
}

export async function getDuplicateReviewCandidates(
  query: string,
  excludedReviewId: string,
  signal?: AbortSignal,
): Promise<DuplicateReviewCandidate[]> {
  const parameters = new URLSearchParams({ query, excludedReviewId })
  const response = await request(`/api/reviews/duplicate-candidates?${parameters}`, { signal })
  return response.json()
}

export async function changeReviewStatus(
  id: string,
  status: ReviewStatus,
): Promise<Review> {
  const response = await request(`/api/reviews/${id}/status`, {
    method: 'POST',
    body: JSON.stringify({ status }),
  })
  return response.json()
}

export async function mergeReviews(sourceReviewId: string, reviewId: string): Promise<Review> {
  const response = await request(`/api/reviews/${sourceReviewId}/duplicate`, {
    method: 'POST',
    body: JSON.stringify({ reviewId }),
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

export async function recordUsageDecision(reviewId: string, decision: UsageDecision): Promise<Review> {
  const response = await request(`/api/reviews/${reviewId}/usage/decision`, {
    method: 'POST', body: JSON.stringify({ decision }),
  })
  return response.json()
}
