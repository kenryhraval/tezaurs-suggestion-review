import { useState } from 'react'
import type { Review } from '../../api/types'
import { useQuery } from '@tanstack/react-query'
import { queries } from '../../api/queries'
import { can } from '../../review/permissions'
import { ReviewCompletion } from '../review/ReviewCompletion'
import { EntryForm } from './EntryForm'
import { ExampleClustering } from '../senses/ExampleClustering'
import { SenseList } from '../senses/SenseList'
import { ReviewSection } from '../review/ReviewSection'

type Props = {
  review: Review
}

// Step 4 of a review: cluster examples, prepare senses, then the entry draft and completion.
export function DraftSection({ review }: Props) {
  // Clustering changes the senses; it waits until they are loaded
  const { isLoading: sensesLoading } = useQuery(queries.senses(review.id))
  const editable = can(review, 'EDIT_DRAFT')
  const [clustering, setClustering] = useState(false)

  return <ReviewSection className="draft-section" title="4. Nozīmes un melnraksts">
    <h4 className="review-subheading">4.1. Piemēru klāsterēšana</h4>
    <p className="review-subtitle">Izvēlieties modeli, lai grupētu neapstiprinātos piemērus.</p>
    <ExampleClustering
      reviewId={review.id}
      disabled={!editable || sensesLoading}
      onRunningChange={setClustering}
    />

    <h4 className="review-subheading">4.2. Nozīmju sagatavošana</h4>
    <p className="review-subtitle">Apstipriniet nozīmes, ko iekļaut melnrakstā.</p>
    <SenseList
      review={review}
      editable={editable}
      busy={clustering}
    />

    {review.type === 'ENTRY' && <>
      <h4 className="review-subheading">4.3. Šķirkļa sagatavošana</h4>
      <p className="review-subtitle">Norādiet šķirkļa datus un leksēmas.</p>
      <EntryForm reviewId={review.id} editable={editable} />
    </>}
    <ReviewCompletion
      review={review}
      sectionNumber={review.type === 'ENTRY' ? '4.4.' : '4.3.'}
    />
  </ReviewSection>
}
