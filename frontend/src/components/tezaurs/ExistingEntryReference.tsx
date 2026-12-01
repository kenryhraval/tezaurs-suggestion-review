import type { ReactNode } from 'react'
import type { TezaursEntryCandidate } from '../../api/types'
import { TezaursEntryLink } from './TezaursEntryLink'

type Props = {
  entry: TezaursEntryCandidate | null
  loading: boolean
  expanded: boolean
  onExpandedChange: (expanded: boolean) => void
  complete: boolean
  children: ReactNode
}

export function ExistingEntryReference({ entry, loading, children, expanded, onExpandedChange, complete }: Props) {
  return <details
    open={expanded}
    onToggle={(event) => onExpandedChange(event.currentTarget.open)}
    className="entry-draft-section review-section"
  >
    <summary className={complete ? 'section-title confirmed' : 'section-title'}>5. Labojumu melnraksts</summary>
    {loading && <p className="muted">Ielādē šķirkli...</p>}
    {entry && <div className="draft-heading">
      <span className="existing-record"><strong>{entry.heading}</strong> <TezaursEntryLink humanKey={entry.humanKey} /></span>
    </div>}
    {children}
  </details>
}
