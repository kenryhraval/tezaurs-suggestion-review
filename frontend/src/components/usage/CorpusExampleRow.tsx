import type { ReactNode } from 'react'
import { CorpusExampleLink, UsageSourceLink } from './UsageSourceLink'
import { ExampleToggle } from '../shared/ExampleToggle'
import { EditButton } from '../shared/EditButton'

type Props = {
  selected: boolean
  sourceLabel: string | null
  sourceUrl: string | null
  corpusExampleUrl: string | null
  exampleText: ReactNode
  busy: boolean
  onToggle?: () => void
  onEditSense?: () => void
}

export function CorpusExampleRow({ selected, sourceLabel, sourceUrl, corpusExampleUrl, exampleText, busy, onToggle,
  onEditSense }: Props) {
  let actionLabel = selected ? 'Noņemt piemēra atzīmi' : 'Atzīmēt piemēru'

  if (selected && !onToggle) actionLabel = 'Atzīmēts piemērs'

  return <article className="corpus-example-row">
    <p>
      {exampleText}
      <UsageSourceLink label={sourceLabel} sourceUrl={sourceUrl} />
    </p>
    <div className="example-row-actions">
      <ExampleToggle selected={selected} label={actionLabel} disabled={busy} onToggle={onToggle} />
      {onEditSense && <EditButton label="Mainīt piemēra nozīmi" disabled={busy} onClick={onEditSense} />}
      {corpusExampleUrl && <CorpusExampleLink url={corpusExampleUrl} />}
    </div>
  </article>
}
