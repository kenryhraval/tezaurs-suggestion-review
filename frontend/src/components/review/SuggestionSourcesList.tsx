import { useState } from 'react'
import type { ReviewSource } from '../../api/types'
import unlinkIcon from '../../assets/icons/unlink.svg'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import chevronDown from '../../assets/icons/chevron-down.svg'
import { Icon } from '../shared/Icon'
import { errorMessage } from '../../api/request'

type Props = {
  sources: ReviewSource[]
  onDetach?: (suggestionId: number) => Promise<void>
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

export function SuggestionSourcesList({ sources, onDetach }: Props) {
  const [visibleCount, setVisibleCount] = useState(suggestionsPerPage)
  const [detaching, setDetaching] = useState<ReviewSource | null>(null)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  const canDetach = sources.length > 1 && onDetach !== undefined

  async function handleDetach() {
    if (!detaching || !onDetach || saving) {
      return
    }
    setSaving(true)
    setError('')
    try {
      await onDetach(detaching.id)
      setDetaching(null)
    } catch (cause) {
      setError(errorMessage(cause, 'Neizdevās atdalīt ieteikumu.'))
    } finally {
      setSaving(false)
    }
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
              disabled={saving}
              title="Atdalīt ieteikumu"
              aria-label={`Atdalīt ieteikumu “${source.submittedTerm}”`}
              onClick={() => { setError(''); setDetaching(source) }}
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
          error={error}
          busy={saving}
          onConfirm={() => handleDetach()}
          onCancel={() => setDetaching(null)}
        />
      )}
    </section>
  )
}
