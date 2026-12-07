import type { TezaursEntryCandidate } from '../../api/types'
import { TezaursEntryLink } from './TezaursEntryLink'

type Props = {
  entry: TezaursEntryCandidate | null
  loading: boolean
}

export function ExistingEntryReference({ entry, loading }: Props) {
  return <>
    {loading && <p className="muted">Ielādē šķirkli...</p>}
    {entry && <div className="draft-heading">
      <span className="existing-record"><strong>{entry.heading}</strong> <TezaursEntryLink humanKey={entry.humanKey} /></span>
    </div>}
  </>
}
