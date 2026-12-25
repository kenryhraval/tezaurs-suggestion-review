import { useState } from 'react'
import type { Review, ReviewSource } from '../../api/types'
import * as reviewsApi from '../../api/reviews'
import { useReviewMutation } from '../../api/queryClient'
import { can } from '../../review/permissions'
import unlinkIcon from '../../assets/icons/unlink.svg'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import chevronDown from '../../assets/icons/chevron-down.svg'
import { Icon } from '../shared/Icon'
import { errorMessage } from '../../api/request'

type Props = {
  review: Review
}

function AdditionalInformation({ source }: { source: ReviewSource }) {
  if (!source.source && !source.flagInfo && !source.notes && !source.contact) return null

  return (
    <details className="suggestion-additional">
      <summary className="disclosure-toggle">Papildu informācija <Icon src={chevronDown} /></summary>
      {source.source && <div><strong>Avots:</strong> {source.source}</div>}
      {source.flagInfo && <div><strong>Joma/stils:</strong> {source.flagInfo}</div>}
      {source.notes && <div><strong>Piezīmes:</strong> {source.notes}</div>}
      {source.contact && <div><strong>Saziņai:</strong> {source.contact}</div>}
    </details>
  )
}

const suggestionsPerPage = 3

export function SuggestionSourcesList({ review }: Props) {
  const [visibleCount, setVisibleCount] = useState(suggestionsPerPage)
  const [detaching, setDetaching] = useState<ReviewSource | null>(null)

  const detach = useReviewMutation(review.id, (suggestionId: number) =>
    reviewsApi.moveSuggestionToNewReview(review.id, suggestionId))

  const { sources } = review
  const canDetach = sources.length > 1 && can(review, 'DETACH_SUGGESTION')

  function handleDetach() {
    if (!detaching) return
    detach.mutate(detaching.id, { onSuccess: () => setDetaching(null) })
  }

  function openDetach(source: ReviewSource) {
    detach.reset()
    setDetaching(source)
  }

  // A perēklis made from a moved sense has no suggestions
  if (sources.length === 0) return null

  return (
    <section className="suggestion-sources" aria-label="Iesniegtie ieteikumi">
      <ul className="suggestion-source-list">
        {sources.slice(0, visibleCount).map((source) => (
          <li className="suggestion-source-content" key={source.id}>
            <div>
              <p>
                <strong>{source.submittedTerm}</strong>
                {source.submittedDefinition && <> – {source.submittedDefinition}</>}
                {' '}
                <time dateTime={source.createdAt}>{new Date(source.createdAt).toLocaleDateString('lv-LV')}</time>
              </p>
              {source.usageExample && <blockquote>{source.usageExample}</blockquote>}
              <AdditionalInformation source={source} />
            </div>
            {canDetach && <button
              type="button"
              className="icon-button"
              disabled={detach.isPending}
              title="Atdalīt ieteikumu"
              aria-label={`Atdalīt ieteikumu “${source.submittedTerm}”`}
              onClick={() => openDetach(source)}
            >
              <Icon src={unlinkIcon} large />
            </button>}
          </li>
        ))}
      </ul>
      {sources.length > visibleCount && <button className="text-action disclosure-toggle" data-direction="down" type="button"
        onClick={() => setVisibleCount((count) => count + suggestionsPerPage)}>Rādīt vēl <Icon src={chevronDown} /></button>}
      {visibleCount > suggestionsPerPage && sources.length > suggestionsPerPage && <button className="text-action disclosure-toggle" data-direction="up" type="button"
        onClick={() => setVisibleCount(suggestionsPerPage)}>Rādīt mazāk <Icon src={chevronDown} /></button>}
      {detaching && (
        <ConfirmationDialog
          message={`Ieteikums “${detaching.submittedTerm}” tiks atdalīts un atgriezts sarakstā “Jauns”. Šī perēkļa stāvoklis un melnraksti paliks nemainīti un netiks kopēti līdzi.`}
          error={errorMessage(detach.error)}
          busy={detach.isPending}
          onConfirm={() => handleDetach()}
          onCancel={() => setDetaching(null)}
        />
      )}
    </section>
  )
}
