import { UsageCheck } from '../usage/UsageCheck'
import { useEffect } from 'react'
import { useQuery } from '@tanstack/react-query'
import type { Review } from '../../api/types'
import { queries } from '../../api/queries'
import { TezaursCheckForm } from '../tezaurs/TezaursCheckForm'
import { ReviewIntake } from './ReviewIntake'
import { ReviewSummary } from './ReviewSummary'
import { DraftSection } from '../draft/DraftSection'

type Props = {
  initialReview: Review
}

export function ReviewDetails({ initialReview }: Props) {
  // The loaded perēklis is kept in the cache, so a change reloads it with the rest of its data
  const { data: review } = useQuery({
    ...queries.review(initialReview),
    initialData: initialReview,
    // The loader has just loaded it; after that only changes (invalidation) reload it
    staleTime: Infinity,
  })

  useEffect(() => {
    const previousTitle = document.title
    document.title = `${review.reviewedTerm} | Perēklis`
    return () => { document.title = previousTitle }
  }, [review.reviewedTerm])

  const { status, stage } = review
  const showTezaurs = status !== 'NEW' && status !== 'GARBAGE' && status !== 'READY_FOR_REVIEW'
  const showUsage = showTezaurs && (stage === 'CHECKING_USAGE' || stage === 'DRAFTING')
  const showDraft = showTezaurs && stage === 'DRAFTING'

  return (
    <article className="details review-workspace">
      <ReviewSummary review={review} />

      <div className="review-content">
        <ReviewIntake review={review} />

        {showTezaurs && <TezaursCheckForm review={review} />}

        {showUsage && <UsageCheck review={review} />}

        {showDraft && <DraftSection review={review} />}
      </div>
    </article>
  )
}
