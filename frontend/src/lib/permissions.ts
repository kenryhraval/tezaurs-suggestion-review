import type { Review, ReviewAction } from '../api/types'

// Whether the signed-in user may perform the action on the review now; the server decides (allowedActions)
export function can(review: Review, action: ReviewAction): boolean {
  return review.allowedActions.includes(action)
}
