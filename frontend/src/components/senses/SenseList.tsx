import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import chevronDown from '../../assets/icons/chevron-down.svg'
import { Icon } from '../shared/Icon'
import * as sensesApi from '../../api/senses'
import type { Review, Sense } from '../../api/types'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import { TezaursGloss } from '../tezaurs/TezaursGloss'
import { CreateSenseDialog } from './CreateSenseDialog'
import { SenseDialog } from './SenseDialog'
import { SenseRow } from './SenseRow'
import { UnassignedExamplesDialog } from './UnassignedExamplesDialog'
import { errorMessage } from '../../api/request'
import { useReviewMutation } from '../../api/queryClient'
import { queries } from '../../api/queries'

type Props = {
  review: Review
  editable: boolean
}

type OpenDialog = { kind: 'sense'; senseId: string } | { kind: 'create' } | { kind: 'unassigned' }

// The review's senses: existing Tēzaurs senses, approved new senses (the draft) and unapproved candidates.
export function SenseList({ review, editable }: Props) {
  const [unapprovedExpanded, setUnapprovedExpanded] = useState<boolean | null>(null)
  const [dialog, setDialog] = useState<OpenDialog | null>(null)
  const [detaching, setDetaching] = useState<Sense | null>(null)

  const sensesQuery = useQuery(queries.senses(review.id))
  const countsQuery = useQuery(queries.exampleCountsBySense(review.id))

  const move = useReviewMutation(review.id, ({ sense, adjacent }: { sense: Sense, adjacent: Sense }) =>
    sensesApi.moveSense(review.id, sense.id, adjacent.id))
  const toggleApproval = useReviewMutation(review.id, (sense: Sense) =>
    sensesApi.updateSense(review.id, sense.id, { ...sense, approved: !sense.approved }))
  const detach = useReviewMutation(review.id, (sense: Sense) => sensesApi.detachSense(review.id, sense.id))

  const senses = sensesQuery.data ?? []
  const sensesLoading = sensesQuery.isLoading
  const exampleCounts = countsQuery.data ?? null
  const listError = errorMessage(move.error ?? toggleApproval.error)
  const canInteract = !sensesLoading && !move.isPending && !toggleApproval.isPending && !detach.isPending
  // The unapproved list is open by default only for those who can edit
  const showUnapproved = unapprovedExpanded ?? editable
  const selectedSense = dialog?.kind === 'sense'
    ? senses.find((sense) => sense.id === dialog.senseId) ?? null
    : null

  // The three groups shown: dictionary senses, approved new senses (the draft) and unapproved candidates
  const existingSenses = senses.filter((sense) => sense.existingSenseId !== null)
  const newSenses = senses.filter((sense) => sense.existingSenseId === null)
  const approvedSenses = newSenses.filter((sense) => sense.approved)
  const unapprovedSenses = newSenses.filter((sense) => !sense.approved)
  const existingRoots = existingSenses.filter((sense) => sense.parentSenseId === null)
  const approvedRoots = approvedSenses.filter((sense) => sense.parentSenseId === null)
  // Unapproved candidates are grouped under their parent sense (or themselves, when they have none)
  const candidateParentIds = [...new Set(unapprovedSenses.map((sense) => sense.parentSenseId ?? sense.id))]

  function countSenseExamples(sense: Sense) {
    return exampleCounts ? exampleCounts.bySense[sense.id] ?? 0 : null
  }

  function handleMoveSense(sense: Sense, adjacent: Sense) {
    toggleApproval.reset()
    move.mutate({ sense, adjacent })
  }

  function handleToggleSenseApproval(sense: Sense) {
    move.reset()
    // An unapproved sense moves to the unapproved list; show it there
    toggleApproval.mutate(sense, { onSuccess: () => { if (sense.approved) setUnapprovedExpanded(true) } })
  }

  function handleDetachSense() {
    if (!detaching) return
    detach.mutate(detaching, { onSuccess: () => setDetaching(null) })
  }

  function renderSenseRow(sense: Sense, previous?: Sense, next?: Sense) {
    return <SenseRow
      key={sense.id}
      sense={sense}
      number={senseNumber(sense)}
      exampleCount={countSenseExamples(sense)}
      approvedExampleCount={exampleCounts?.approvedBySense[sense.id] ?? 0}
      previous={previous}
      next={next}
      editable={editable}
      disabled={!canInteract}
      onOpen={() => setDialog({ kind: 'sense', senseId: sense.id })}
      onMove={(adjacent) => handleMoveSense(sense, adjacent)}
      onToggleApproval={() => handleToggleSenseApproval(sense)}
      onDetach={() => { detach.reset(); setDetaching(sense) }}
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
    {sensesLoading && <p className="muted" role="status">Ielādē nozīmes…</p>}
    {sensesQuery.error && <p className="error" role="alert">{errorMessage(sensesQuery.error)}</p>}
    {countsQuery.error && <p className="error" role="alert">{errorMessage(countsQuery.error)}</p>}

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
      {((exampleCounts?.unassigned ?? 0) > 0 || countsQuery.error) && <button
        type="button"
        className="text-action"
        disabled={sensesLoading}
        onClick={() => setDialog({ kind: 'unassigned' })}
      >
        Nepiesaistītie piemēri
      </button>}
    </div>
    {listError && <p className="error" role="alert">{listError}</p>}
    {dialog?.kind === 'create' && <CreateSenseDialog
      reviewId={review.id}
      onCreated={() => setUnapprovedExpanded(true)}
      onClose={() => setDialog(null)}
    />}
    {detaching && <ConfirmationDialog
      title="Atdalīt nozīmi"
      message={`Nozīme “${detaching.gloss}” un tās piemēri tiks pārvietoti uz jaunu perēkli “${review.reviewedTerm}” `
        + 'stāvoklī “Skatāms”.'}
      error={errorMessage(detach.error)}
      busy={detach.isPending}
      onConfirm={handleDetachSense}
      onCancel={() => setDetaching(null)}
    />}
    {selectedSense && <SenseDialog
      key={selectedSense.id}
      reviewId={review.id}
      sense={selectedSense}
      busy={!canInteract}
      editable={editable}
      onClose={() => setDialog(null)}
    />}
    {dialog?.kind === 'unassigned' && <UnassignedExamplesDialog
      reviewId={review.id}
      busy={sensesLoading}
      editable={editable}
      onClose={() => setDialog(null)}
    />}
  </>
}
