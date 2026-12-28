import { replace, type LoaderFunctionArgs } from 'react-router'
import * as reviewsApi from '../api/reviews'
import { reviewPath, parseReviewPublicId } from './links'
import { queryClient } from '../api/queryClient'
import { queries } from '../api/queries'

export async function loadReview({ request, params }: LoaderFunctionArgs) {
  const publicId = parseReviewPublicId(params.publicId)
  if (publicId === null) {
    throw new Response('Nederīga perēkļa saite.', { status: 400 })
  }

  const requestedPath = new URL(request.url).pathname
  const canonicalPath = reviewPath(publicId)
  if (requestedPath !== canonicalPath) {
    return replace(canonicalPath)
  }

  // Opening a perēklis always shows it fresh; the page then reads and updates it in the cache
  const review = await reviewsApi.getReviewByPublicId(publicId, request.signal)
  queryClient.setQueryData(queries.review(review).queryKey, review)
  return review
}

export function rejectUnknownReviewPath() {
  throw new Response('Nederīga perēkļa saite.', { status: 404 })
}
