import { useLoaderData, useRouteLoaderData, useOutletContext } from 'react-router'
import type { CurrentUser, Review, ReviewStatus } from '../api/types'
import * as reviewsApi from '../api/reviews'
import { ReviewDetails } from '../components/review/ReviewDetails'

export type ReviewPageContext = {
  onReviewUpdated: () => void
}

export function ReviewPage() {
  const review = useLoaderData<Review>()
  const currentUser = useRouteLoaderData<CurrentUser>('root')
  const context = useOutletContext<ReviewPageContext>()

  function handleChangeReviewStatus(status: ReviewStatus, completionNote?: string): Promise<Review> {
    return reviewsApi.changeReviewStatus(review.id, status, completionNote)
  }

  return <ReviewDetails
    key={review.id}
    initialReview={review}
    username={currentUser?.username ?? null}
    onStatusChange={handleChangeReviewStatus}
    onReviewUpdated={context.onReviewUpdated}
  />
}
