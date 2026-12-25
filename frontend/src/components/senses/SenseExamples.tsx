import { useEffect, useRef, useState } from 'react'
import * as examplesApi from '../../api/examples'
import * as sensesApi from '../../api/senses'
import type { Example, SavedExamplePage, Sense } from '../../api/types'
import { EditButton } from '../shared/EditButton'
import { Pagination } from '../shared/Pagination'
import { CorpusExampleLink, UsageSourceLink } from '../usage/UsageSourceLink'
import { ExampleToggle } from '../shared/ExampleToggle'
import { ExampleText } from '../shared/ExampleText'
import { ExampleEditDialog } from '../shared/ExampleEditDialog'
import { errorMessage } from '../../api/request'

type Props = {
  reviewId: string
  examplesVersion: number
  senseId?: string
  senses: Sense[]
  // Loads examples only while they are shown (for example, while their tab is open)
  active: boolean
  busy: boolean
  editable: boolean
  onApprovalChange?: (example: Example, approved: boolean) => void
  onUpdateExample: (exampleId: string, senseId: string | null, approved: boolean) => Promise<void>
}

const PAGE_SIZE = 10

export function SenseExamples({ reviewId, examplesVersion, senseId, senses, active, busy, editable, onApprovalChange,
  onUpdateExample }: Props) {
  const [editingExample, setEditingExample] = useState<Example | null>(null)
  const [requestedPage, setRequestedPage] = useState(0)
  const [approvedOnly, setApprovedOnly] = useState(false)
  const [loadedPage, setLoadedPage] = useState<{
    filterKey: string
    requestedPage: number
    version: number
    result: SavedExamplePage | null
    error: string
  } | null>(null)
  const listRef = useRef<HTMLDivElement>(null)
  const filterKey = JSON.stringify([reviewId, senseId, approvedOnly])
  const currentPage = loadedPage?.filterKey === filterKey ? loadedPage : null
  const result = currentPage?.result
  const loading = active && (currentPage?.version !== examplesVersion || currentPage.requestedPage !== requestedPage)
  const error = currentPage?.error
  const disabled = busy || loading
  const canApprove = Boolean(senseId && onApprovalChange)

  useEffect(() => {
    if (!active) return

    const controller = new AbortController()

    async function loadExamples() {
      let result: SavedExamplePage | null = null
      let error = ''
      try {
        result = senseId
          ? await sensesApi.getSenseExamplesPage(reviewId, senseId, requestedPage, PAGE_SIZE, approvedOnly, controller.signal)
          : await examplesApi.getExamplesPage(reviewId, requestedPage, PAGE_SIZE, { unassigned: true }, controller.signal)
      } catch (cause) {
        error = errorMessage(cause, 'Neizdevās ielādēt piemērus.')
      }
      if (!controller.signal.aborted) {
        setLoadedPage({ filterKey, requestedPage, version: examplesVersion, result, error })
      }
    }

    void loadExamples()
    return () => controller.abort()
  }, [active, reviewId, senseId, approvedOnly, filterKey, examplesVersion, requestedPage])

  function handlePageChange(nextPage: number) {
    setRequestedPage(nextPage)
    listRef.current?.scrollTo({ top: 0 })
  }

  async function handleSaveExample(targetSenseId: string | null, approved: boolean) {
    if (!editingExample) return
    await onUpdateExample(editingExample.id, targetSenseId, approved)
    setEditingExample(null)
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
            onToggle={() => onApprovalChange?.(example, !example.approved)}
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
      senses={senses}
      onSave={handleSaveExample}
      onClose={() => setEditingExample(null)}
    />}
  </>
}
