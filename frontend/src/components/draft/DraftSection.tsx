import { useState, type ReactNode } from 'react'
import chevronDown from '../../assets/icons/chevron-down.svg'
import { Icon } from '../shared/Icon'
import type { Review, SavedExampleCounts, Sense } from '../../api/types'
import { ExampleClustering } from '../senses/ExampleClustering'
import { SenseList } from '../senses/SenseList'

type Props = {
  review: Review
  senses: Sense[]
  exampleCounts: SavedExampleCounts | null
  exampleCountsError: string
  children: ReactNode
  examplesVersion: number
  loading: boolean
  readError: string
  onSenseUpdated: (sense: Sense) => void
  onSensesReplaced: (senses: Sense[]) => void
  onExamplesChanged: () => void
  onHistoryChanged: () => void
  editable: boolean
  expanded: boolean
  onExpandedChange: (expanded: boolean) => void
}

// Step 4 of a review: cluster examples, prepare senses, then the entry draft and completion.
export function DraftSection({ review, senses, exampleCounts, exampleCountsError, examplesVersion, children,
  loading, readError, editable, expanded, onExpandedChange, onSenseUpdated, onSensesReplaced, onExamplesChanged, onHistoryChanged }: Props) {
  const [clustering, setClustering] = useState(false)

  function handleClustered(updatedSenses: Sense[]) {
    onSensesReplaced(updatedSenses)
    onExamplesChanged()
  }

  return <section className={`review-section draft-section${expanded ? ' is-open' : ''}`}>
    <details open={expanded} onToggle={(event) => onExpandedChange(event.currentTarget.open)}>
      <summary className="section-title">4. Nozīmes un melnraksts <Icon src={chevronDown} /></summary>

      <h4 className="review-subheading">4.1. Piemēru klāsterēšana</h4>
      <p className="review-subtitle">Izvēlieties modeli, lai grupētu neapstiprinātos piemērus.</p>
      <ExampleClustering
        reviewId={review.id}
        disabled={!editable || loading}
        onRunningChange={setClustering}
        onClustered={handleClustered}
      />

      <h4 className="review-subheading">4.2. Nozīmju sagatavošana</h4>
      <p className="review-subtitle">Apstipriniet nozīmes, ko iekļaut melnrakstā.</p>
      <SenseList
        review={review}
        senses={senses}
        exampleCounts={exampleCounts}
        exampleCountsError={exampleCountsError}
        examplesVersion={examplesVersion}
        loading={loading}
        readError={readError}
        editable={editable}
        busy={clustering}
        onSenseUpdated={onSenseUpdated}
        onSensesReplaced={onSensesReplaced}
        onExamplesChanged={onExamplesChanged}
        onHistoryChanged={onHistoryChanged}
      />

      {children}
    </details>
  </section>
}
