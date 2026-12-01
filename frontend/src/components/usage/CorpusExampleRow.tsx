import type { ReactNode } from 'react'
import { CorpusExampleLink, UsageSourceLink } from './UsageSourceLink'
import { ExampleToggle } from '../shared/ExampleToggle'
import { EditButton } from '../shared/EditButton'

type Props = {
  selected: boolean
  busy: boolean
  sourceLabel: string | null
  sourceUrl: string | null
  corpusExampleUrl: string | null
  onToggle?: () => void
  onEditSense?: () => void
  exampleText: ReactNode
}

export function CorpusExampleRow({
  selected, busy, sourceLabel, sourceUrl, corpusExampleUrl, onToggle, onEditSense, exampleText,
}: Props) {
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
