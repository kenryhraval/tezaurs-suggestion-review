import { useRef, useState } from 'react'
import { keepPreviousData, useQuery } from '@tanstack/react-query'
import * as examplesApi from '../../api/examples'
import type { Example } from '../../api/types'
import { EditButton } from '../shared/EditButton'
import { Pagination } from '../shared/Pagination'
import { CorpusExampleLink, UsageSourceLink } from '../usage/UsageSourceLink'
import { ExampleToggle } from '../shared/ExampleToggle'
import { ExampleText } from '../shared/ExampleText'
import { ExampleEditDialog } from '../shared/ExampleEditDialog'
import { errorMessage } from '../../api/request'
import { useRefreshReview } from '../../api/queryClient'
import { queries } from '../../api/queries'

type Props = {
  reviewId: string
  senseId?: string
  // Loads examples only while they are shown (for example, while their tab is open)
  active: boolean
  busy: boolean
  editable: boolean
}

const PAGE_SIZE = 10

export function SenseExamples({ reviewId, senseId, active, busy, editable }: Props) {
  const refreshReview = useRefreshReview(reviewId)
  const [saving, setSaving] = useState(false)
  const [approvalError, setApprovalError] = useState('')
  const [editingExample, setEditingExample] = useState<Example | null>(null)
  const [requestedPage, setRequestedPage] = useState(0)
  const [approvedOnly, setApprovedOnly] = useState(false)
  const listRef = useRef<HTMLDivElement>(null)
  const pageQuery = useQuery({
    ...queries.senseExamples(reviewId, senseId ?? null, approvedOnly, requestedPage, PAGE_SIZE),
    enabled: active,
    // Keep the previous rows visible while the next page loads
    placeholderData: keepPreviousData,
  })
  const result = pageQuery.data
  // Also while the shown page reloads after a change; its rows stay visible meanwhile
  const loading = active && pageQuery.isFetching
  const error = pageQuery.error ? errorMessage(pageQuery.error, 'Neizdevās ielādēt piemērus.') : ''
  const disabled = busy || loading || saving
  // Examples can be approved only within a sense
  const canApprove = Boolean(senseId)

  function handlePageChange(nextPage: number) {
    setRequestedPage(nextPage)
    listRef.current?.scrollTo({ top: 0 })
  }

  async function handleSaveExample(targetSenseId: string | null, approved: boolean) {
    if (!editingExample) return
    await examplesApi.updateExample(reviewId, editingExample.id, targetSenseId, approved)
    await refreshReview()
    setEditingExample(null)
  }

  async function handleApprovalChange(example: Example) {
    setSaving(true)
    setApprovalError('')
    try {
      await examplesApi.updateExample(reviewId, example.id, example.senseId, !example.approved)
      await refreshReview()
    } catch (cause) {
      setApprovalError(errorMessage(cause, 'Neizdevās mainīt piemēra apstiprinājumu.'))
    } finally {
      setSaving(false)
    }
  }

  return <>
    {canApprove && <label className="sense-examples-filter">
      <input
        type="checkbox"
        checked={approvedOnly}
        disabled={busy}
        onChange={(event) => { setApprovedOnly(event.target.checked); handlePageChange(0) }}
      />
        Apstiprinātie ({result?.approvedTotal ?? '…'})
    </label>}
    <div
      className="example-scroll sense-dialog-examples"
      ref={listRef}
      role="region"
      aria-label="Nozīmes piemēri"
      tabIndex={0}
    >
      {error && <p className="error" role="alert">{error}</p>}
      {approvalError && <p className="error" role="alert">{approvalError}</p>}
      {!loading && !error && result?.items.length === 0 && <p className="muted">
        {approvedOnly ? 'Nav apstiprinātu piemēru.' : 'Piemēri nav piesaistīti.'}
      </p>}
      {result?.items.map((example) => <article
        className="usage-example sense-example"
        key={example.id}
      >
        <div>
          <p>
            <ExampleText example={example} />
            <UsageSourceLink
              label={example.sourceLabel}
              sourceUrl={example.sourceUrl}
              corpusLabel={example.corpusLabel}
            />
          </p>
          {example.modelNoiseCode && <p className="muted">
            Modelis neatrada atbilstošu nozīmi ({example.modelNoiseReason || example.modelNoiseCode}).
          </p>}
        </div>
        <div className="example-row-actions">
          {canApprove && <ExampleToggle
            selected={example.approved}
            label={example.approved ? 'Atcelt piemēra apstiprinājumu' : 'Apstiprināt piemēru'}
            action="approve"
            disabled={disabled || !editable}
            onToggle={() => void handleApprovalChange(example)}
          />}
          <EditButton
            label="Mainīt piemēra nozīmi"
            disabled={disabled || !editable}
            onClick={() => setEditingExample(example)}
          />
          {example.corpusExampleUrl && <CorpusExampleLink url={example.corpusExampleUrl} />}
        </div>
      </article>)}
    </div>
    <div className="example-dialog-footer">
      <Pagination
        page={result?.page ?? 0}
        totalPages={result?.totalPages ?? 0}
        label="Nozīmes piemēru lapošana"
        disabled={disabled}
        onPageChange={handlePageChange}
      />
      <span className={`example-dialog-progress${loading ? '' : ' is-hidden'}`} role="status" aria-hidden={!loading}>
        <span className="spinner-border spinner-border-sm" aria-hidden="true" />
        {loading && <span className="sr-only">Ielādē piemērus…</span>}
      </span>
    </div>
    {editingExample && <ExampleEditDialog
      example={editingExample}
      reviewId={reviewId}
      onSave={handleSaveExample}
      onClose={() => setEditingExample(null)}
    />}
  </>
}
