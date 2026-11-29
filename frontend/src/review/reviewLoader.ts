import { replace, type LoaderFunctionArgs } from 'react-router'
import * as reviewsApi from '../api/reviews'
import { reviewPath, parseReviewPublicId } from './links'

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

  return reviewsApi.getReviewByPublicId(publicId, request.signal)
}

export function rejectUnknownReviewPath() {
  throw new Response('Nederīga perēkļa saite.', { status: 404 })
}
