import { useLoaderData, useOutletContext } from 'react-router'
import type { Review } from '../api/types'
import { ReviewDetails } from '../components/review/ReviewDetails'

export type ReviewPageContext = {
  onQueueOutdated: () => void
}

export function ReviewPage() {
  const review = useLoaderData<Review>()
  const context = useOutletContext<ReviewPageContext>()

  return <ReviewDetails
    key={review.id}
    initialReview={review}
    onQueueOutdated={context.onQueueOutdated}
  />
}
