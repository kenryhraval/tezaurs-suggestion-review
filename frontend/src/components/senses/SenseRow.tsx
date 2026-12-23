import type { Sense, SenseOrigin } from '../../api/types'
import chevronDown from '../../assets/icons/chevron-down.svg'
import eyeIcon from '../../assets/icons/eye.svg'
import eyeOffIcon from '../../assets/icons/eye-off.svg'
import unlinkIcon from '../../assets/icons/unlink.svg'
import { Icon } from '../shared/Icon'
import { TezaursGloss } from '../tezaurs/TezaursGloss'

const originLabels: Record<SenseOrigin, { label: string, title: string }> = {
  SUGGESTED: { label: 'Ieteiktā', title: 'Sākotnēji izveidota no iesniegtā skaidrojuma' },
  CLUSTERED: { label: 'Klāsterētā', title: 'Sākotnēji izveidota, klāsterējot piemērus' },
  MANUAL: { label: 'Manuālā', title: 'Sākotnēji pievienoja valodnieks' },
}

type Props = {
  sense: Sense
  // "2" or "2.1"; missing for senses not in the draft.
  number?: string
  exampleCount: number | null
  approvedExampleCount: number
  editable: boolean
  disabled: boolean
  // Approved neighbours this sense can swap places with.
  previous?: Sense
  next?: Sense
  onOpen: () => void
  onMove: (adjacent: Sense) => void
  onToggleApproval: () => void
  onDetach: () => void
}

export function SenseRow({ sense, number, exampleCount, approvedExampleCount, editable, disabled, previous, next,
  onOpen, onMove, onToggleApproval, onDetach }: Props) {
  const existing = sense.existingSenseId !== null
  const canEdit = editable && !existing
  const origin = sense.origin ? originLabels[sense.origin] : null

  return <div className="sense-row">
    {canEdit && sense.approved && <div className="sense-row-order">
      <button type="button" className="icon-button sense-move-up" title="Pārvietot augstāk"
        aria-label={`Pārvietot ${number}. nozīmi augstāk`} disabled={disabled || !previous}
        onClick={() => previous && onMove(previous)}>
        <Icon src={chevronDown} />
      </button>
      <button type="button" className="icon-button" title="Pārvietot zemāk"
        aria-label={`Pārvietot ${number}. nozīmi zemāk`} disabled={disabled || !next}
        onClick={() => next && onMove(next)}>
        <Icon src={chevronDown} />
      </button>
    </div>}
    <button type="button" className="sense-row-content" aria-haspopup="dialog"
      title={canEdit ? 'Labot nozīmi' : 'Skatīt nozīmi'} disabled={disabled} onClick={onOpen}>
      {number && <span className="sense-row-number">{number}.</span>}
      <span className="sense-row-description">
        {existing ? <TezaursGloss gloss={sense.gloss} /> : sense.gloss}
        {origin && <span className="sense-row-label sense-row-origin" title={origin.title}>{origin.label}</span>}
        {exampleCount !== null && exampleCount > 0 && <span className="sense-row-label">
          {exampleCount} {exampleCount === 1 ? 'piemērs' : 'piemēri'}
        </span>}
        {approvedExampleCount > 0 && <span className="sense-row-label sense-row-label-approved">
          {approvedExampleCount} {approvedExampleCount === 1 ? 'apstiprināts' : 'apstiprināti'}
        </span>}
      </span>
    </button>
    {!existing && <button
      type="button"
      className="sense-detach icon-button"
      aria-haspopup="dialog"
      disabled={!editable || disabled}
      title="Atdalīt uz jaunu perēkli"
      aria-label="Atdalīt uz jaunu perēkli"
      onClick={onDetach}
    >
      <Icon src={unlinkIcon} />
    </button>}
    {!existing && <button
      type="button"
      className="sense-visibility icon-button"
      aria-pressed={sense.approved}
      disabled={!editable || disabled}
      title={sense.approved ? 'Paslēpt melnrakstā' : 'Rādīt melnrakstā'}
      aria-label={sense.approved ? 'Paslēpt melnrakstā' : 'Rādīt melnrakstā'}
      onClick={onToggleApproval}
    >
      <Icon src={sense.approved ? eyeIcon : eyeOffIcon} large />
    </button>}
  </div>
}
