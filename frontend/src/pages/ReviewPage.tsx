import { useLoaderData, useRouteLoaderData, useNavigate, useOutletContext } from 'react-router'
import type { CurrentUser, Review, ReviewStatus } from '../api/types'
import * as reviewsApi from '../api/reviews'
import { ReviewDetails } from '../components/review/ReviewDetails'
import { reviewPath } from '../review/links'

export type ReviewPageContext = {
  onReviewUpdated: () => void
}

export function ReviewPage() {
  const review = useLoaderData<Review>()
  const currentUser = useRouteLoaderData<CurrentUser>('root')
  const context = useOutletContext<ReviewPageContext>()
  const navigate = useNavigate()

  async function handleChangeReviewStatus(status: ReviewStatus): Promise<Review> {
    const updated = await reviewsApi.changeReviewStatus(review.id, status)
    context.onReviewUpdated()
    return updated
  }

  async function handleMergeReviews(sourceReviewId: string, targetReviewId: string) {
    const target = await reviewsApi.mergeReviews(sourceReviewId, targetReviewId)
    context.onReviewUpdated()
    navigate(reviewPath(target.publicId), { replace: true })
  }

  return <ReviewDetails
    key={review.id}
    initialReview={review}
    username={currentUser?.username ?? null}
    onStatusChange={handleChangeReviewStatus}
    onReviewUpdated={context.onReviewUpdated}
    onDuplicate={handleMergeReviews}
  />
}
