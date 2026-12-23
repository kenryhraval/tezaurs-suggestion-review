import { useState } from 'react'
import chevronDown from '../../assets/icons/chevron-down.svg'
import { Icon } from '../shared/Icon'
import * as examplesApi from '../../api/examples'
import * as sensesApi from '../../api/senses'
import type { Review, SavedExampleCounts, Sense } from '../../api/types'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import { TezaursGloss } from '../tezaurs/TezaursGloss'
import { CreateSenseDialog } from './CreateSenseDialog'
import { SenseDialog } from './SenseDialog'
import { SenseRow } from './SenseRow'
import { UnassignedExamplesDialog } from './UnassignedExamplesDialog'

type Props = {
  review: Review
  senses: Sense[]
  exampleCounts: SavedExampleCounts | null
  exampleCountsError: string
  examplesVersion: number
  loading: boolean
  readError: string
  editable: boolean
  // Another action (like clustering) is running; the list is read-only meanwhile.
  busy: boolean
  onSenseUpdated: (sense: Sense) => void
  onSensesReplaced: (senses: Sense[]) => void
  onExamplesChanged: () => void
  onHistoryChanged: () => void
}

type OpenDialog = { kind: 'sense'; senseId: string } | { kind: 'create' } | { kind: 'unassigned' }

// The review's senses: existing Tēzaurs senses, approved new senses (the draft) and unapproved candidates.
export function SenseList({ review, senses, exampleCounts, exampleCountsError, examplesVersion,
  loading, readError, editable, busy, onSenseUpdated, onSensesReplaced, onExamplesChanged, onHistoryChanged }: Props) {
  const [unapprovedExpanded, setUnapprovedExpanded] = useState<boolean | null>(null)
  const showUnapproved = unapprovedExpanded ?? editable
  const [moving, setMoving] = useState(false)
  const [dialog, setDialog] = useState<OpenDialog | null>(null)
  const [savingApproval, setSavingApproval] = useState(false)
  const [error, setError] = useState('')
  const [detaching, setDetaching] = useState<Sense | null>(null)
  const [detachError, setDetachError] = useState('')

  const selectedSense = dialog?.kind === 'sense'
    ? senses.find((sense) => sense.id === dialog.senseId) ?? null
    : null
  const existingSenses = senses.filter((sense) => sense.existingSenseId !== null)
  const newSenses = senses.filter((sense) => sense.existingSenseId === null)
  const approvedSenses = newSenses.filter((sense) => sense.approved)
  const unapprovedSenses = newSenses.filter((sense) => !sense.approved)

  function countSenseExamples(sense: Sense | null) {
    if (!exampleCounts) return null
    return sense ? exampleCounts.bySense[sense.id] ?? 0 : exampleCounts.unassigned
  }

  async function handleSaveSense(gloss: string, approved: boolean, parentSenseId: string | null) {
    onSensesReplaced(await sensesApi.saveSense(review.id, {
      id: selectedSense?.id,
      gloss,
      approved,
      parentSenseId,
    }))
    if (!selectedSense && !approved) setUnapprovedExpanded(true)
  }

  async function handleMoveSense(sense: Sense, adjacent: Sense) {
    setMoving(true)
    setError('')
    try {
      onSensesReplaced(await sensesApi.moveSense(review.id, sense.id, adjacent.id))
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Neizdevās mainīt nozīmju secību.')
    } finally {
      setMoving(false)
    }
  }

  async function handleToggleSenseApproval(sense: Sense) {
    setSavingApproval(true)
    setError('')
    try {
      onSensesReplaced(await sensesApi.saveSense(review.id, {
        id: sense.id,
        gloss: sense.gloss,
        parentSenseId: sense.parentSenseId,
        approved: !sense.approved,
      }))
      if (sense.approved) setUnapprovedExpanded(true)
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Neizdevās mainīt nozīmes apstiprinājumu.')
    } finally {
      setSavingApproval(false)
    }
  }

  async function handleDetachSense() {
    if (!detaching) return
    setSavingApproval(true)
    setDetachError('')
    try {
      onSensesReplaced(await sensesApi.detachSense(review.id, detaching.id))
      onExamplesChanged()
      onHistoryChanged()
      setDetaching(null)
    } catch (cause) {
      setDetachError(cause instanceof Error ? cause.message : 'Neizdevās atdalīt nozīmi.')
    } finally {
      setSavingApproval(false)
    }
  }

  async function handleDeleteSense() {
    if (!selectedSense) return
    onSensesReplaced(await sensesApi.deleteSense(review.id, selectedSense.id))
    onExamplesChanged()
  }

  async function handleMergeSenses(targetSenseId: string) {
    if (!selectedSense) return
    onSensesReplaced(await sensesApi.mergeSenses(review.id, selectedSense.id, targetSenseId))
    onExamplesChanged()
  }

  async function handleUpdateExample(exampleId: string, senseId: string | null, approved: boolean) {
    await examplesApi.updateExample(review.id, exampleId, senseId, approved)
    onExamplesChanged()
  }

  const existingRoots = existingSenses.filter((sense) => sense.parentSenseId === null)
  const approvedRoots = approvedSenses.filter((sense) => sense.parentSenseId === null)
  const candidateParentIds = [...new Set(unapprovedSenses.map((sense) => sense.parentSenseId ?? sense.id))]
  const canInteract = !loading && !busy && !savingApproval && !moving

  function renderSenseRow(sense: Sense, previous?: Sense, next?: Sense) {
    return <SenseRow
      key={sense.id}
      sense={sense}
      number={senseNumber(sense)}
      exampleCount={countSenseExamples(sense)}
      approvedExampleCount={exampleCounts?.approvedBySense[sense.id] ?? 0}
      editable={editable}
      disabled={!canInteract}
      previous={previous}
      next={next}
      onOpen={() => setDialog({ kind: 'sense', senseId: sense.id })}
      onMove={(adjacent) => handleMoveSense(sense, adjacent)}
      onToggleApproval={() => handleToggleSenseApproval(sense)}
      onDetach={() => { setDetachError(''); setDetaching(sense) }}
    />
  }

  function renderParentReference(parent: Sense) {
    return <div className="sense-group-reference">
      Pamatnozīme {parent.orderNo}. <TezaursGloss gloss={parent.gloss} />
    </div>
  }

  // Numbers come from the backend: "2" for a sense, "2.1" for its first subsense.
  function senseNumber(sense: Sense) {
    if (sense.orderNo === null) return undefined
    const parent = senses.find((item) => item.id === sense.parentSenseId)
    return parent ? `${parent.orderNo}.${sense.orderNo}` : String(sense.orderNo)
  }

  function renderChildren(children: Sense[]) {
    if (children.length === 0) return null
    return <div className="sense-subsenses">
      {children.map((sense, index) => renderSenseRow(sense, children[index - 1], children[index + 1]))}
    </div>
  }

  return <>
    {loading && senses.length === 0 && <p className="muted">Ielādē nozīmes...</p>}
    {readError && <p className="error">{readError}</p>}
    {exampleCountsError && <p className="error" role="alert">{exampleCountsError}</p>}

    {review.type === 'SENSE' && <details className="sense-list-disclosure" open>
      <summary className="text-action disclosure-toggle">Esošās nozīmes <Icon src={chevronDown} /></summary>
      <div className="sense-groups">{existingRoots.map((sense) => <div className="sense-group" key={sense.id}>
        {renderSenseRow(sense)}
        {renderChildren(existingSenses.filter((child) => child.parentSenseId === sense.id))}
      </div>)}</div>
    </details>}

    {approvedSenses.length > 0 && <details className="sense-list-disclosure" open>
      <summary className="text-action disclosure-toggle">Apstiprinātās nozīmes <Icon src={chevronDown} /></summary>
      <div className="sense-groups">
        {existingRoots.map((sense) => {
          const additions = approvedSenses.filter((child) => child.parentSenseId === sense.id)
          if (additions.length === 0) return null
          return <div className="sense-group" key={sense.id}>
            {renderParentReference(sense)}
            {renderChildren(additions)}
          </div>
        })}
        {approvedRoots.map((sense, index) => <div className="sense-group" key={sense.id}>
          {renderSenseRow(sense, approvedRoots[index - 1], approvedRoots[index + 1])}
          {renderChildren(approvedSenses.filter((child) => child.parentSenseId === sense.id))}
        </div>)}
      </div>
    </details>}

    {unapprovedSenses.length > 0 && <div className="sense-list-disclosure">
      <button type="button" className="text-action disclosure-toggle" aria-expanded={showUnapproved}
        onClick={() => setUnapprovedExpanded(!showUnapproved)}>
        Neapstiprinātās nozīmes <Icon src={chevronDown} />
      </button>
      {showUnapproved && <div className="sense-groups">
        {candidateParentIds.map((id) => {
          const parent = senses.find((sense) => sense.id === id)
          if (!parent) return null

          const candidates = unapprovedSenses.filter((sense) => sense.parentSenseId === parent.id)
          const unapprovedParent = parent.existingSenseId === null && !parent.approved

          return <div className="sense-group" key={parent.id}>
            {unapprovedParent ? renderSenseRow(parent) : renderParentReference(parent)}
            {renderChildren(candidates)}
          </div>
        })}
      </div>}
    </div>}

    <div className="sense-workspace-actions">
      <button
        type="button"
        className="text-action"
        disabled={!editable || !canInteract}
        onClick={() => setDialog({ kind: 'create' })}
      >Pievienot nozīmi</button>
      {((exampleCounts?.unassigned ?? 0) > 0 || exampleCountsError) && <button
        type="button"
        className="text-action"
        disabled={loading || busy}
        onClick={() => setDialog({ kind: 'unassigned' })}
      >
        Nepiesaistītie piemēri
      </button>}
    </div>
    {error && <p className="error" role="alert">{error}</p>}
    {dialog?.kind === 'create' && <CreateSenseDialog
      senses={senses}
      onSave={(gloss, parentSenseId) => handleSaveSense(gloss, false, parentSenseId)}
      onClose={() => setDialog(null)}
    />}
    {detaching && <ConfirmationDialog
      title="Atdalīt nozīmi"
      message={`Nozīme “${detaching.gloss}” un tās piemēri tiks pārvietoti uz jaunu perēkli “${review.reviewedTerm}” `
        + 'stāvoklī “Skatāms”.'}
      busy={savingApproval}
      error={detachError}
      onConfirm={handleDetachSense}
      onCancel={() => setDetaching(null)}
    />}
    {selectedSense && <SenseDialog
      key={selectedSense.id}
      reviewId={review.id}
      examplesVersion={examplesVersion}
      sense={selectedSense}
      senses={senses}
      exampleCount={countSenseExamples(selectedSense)}
      loading={!canInteract}
      editable={editable}
      onSave={handleSaveSense}
      onDelete={handleDeleteSense}
      onMerge={handleMergeSenses}
      onUpdateExample={handleUpdateExample}
      onDefinitionGenerated={onSenseUpdated}
      onClose={() => setDialog(null)}
    />}
    {dialog?.kind === 'unassigned' && <UnassignedExamplesDialog
      reviewId={review.id}
      examplesVersion={examplesVersion}
      senses={senses}
      busy={loading || busy}
      editable={editable}
      onUpdateExample={handleUpdateExample}
      onClose={() => setDialog(null)}
    />}
  </>
}
