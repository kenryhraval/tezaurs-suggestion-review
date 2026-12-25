import { useLoaderData } from 'react-router'
import type { Review } from '../api/types'
import { ReviewDetails } from '../components/review/ReviewDetails'

export function ReviewPage() {
  const review = useLoaderData<Review>()

  return <ReviewDetails key={review.id} initialReview={review} />
}
