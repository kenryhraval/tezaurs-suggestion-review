import { useRef, useState } from 'react'
import { keepPreviousData, useQuery } from '@tanstack/react-query'
import * as examplesApi from '../../api/examples'
import type { CorpusExample, CorpusSearchResult, ExampleSourceCount } from '../../api/types'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import { ExampleText } from '../shared/ExampleText'
import { Dialog } from '../shared/Dialog'
import { ExampleEditDialog } from '../shared/ExampleEditDialog'
import { Pagination } from '../shared/Pagination'
import { CorpusExampleRow } from './CorpusExampleRow'
import { errorMessage } from '../../api/request'
import { useRefreshReview } from '../../api/queryClient'
import { queries } from '../../api/queries'

type ExampleView = 'corpus' | 'saved'

type Props = {
  reviewId: string
  source: ExampleSourceCount

  // Tab shown first: the corpus results or the examples already saved
  initialView: ExampleView
  query: string
  includeWordForms: boolean

  editable: boolean

  onClose: () => void
}

const PAGE_SIZE = 25

export function ExampleSourceDialog({ reviewId, source,
  initialView, query, includeWordForms, editable, onClose }: Props) {
  const refreshReview = useRefreshReview(reviewId)
  // The source's count is shown until the dialog loads its first page.
  const { id: corpusId, label, total: initialTotal } = source
  const canShowCorpusResults = corpusId !== null && query !== ''

  // External sources and searches with no text only have a saved-examples view.
  const startingView = canShowCorpusResults ? initialView : 'saved'
  const [view, setView] = useState<ExampleView>(startingView)
  const showingSavedExamples = view === 'saved'

  const [corpusPageNumber, setCorpusPageNumber] = useState(0)
  const [savedPageNumber, setSavedPageNumber] = useState(0)

  const [requestedSampleSize, setRequestedSampleSize] = useState(50)
  const [saving, setSaving] = useState(false)
  const [actionError, setActionError] = useState('')
  const [pendingRemoval, setPendingRemoval] = useState<string | null>(null)
  const [editingExample, setEditingExample] = useState<CorpusExample['saved']>(null)
  const [bulkAction, setBulkAction] = useState<{ message: string; run: () => Promise<unknown> } | null>(null)
  const exampleListRef = useRef<HTMLDivElement>(null)

  // Both views reload independently of which view is open; the corpus results show which examples are saved.
  // While a page reloads, its previous rows stay visible.
  const corpusQuery = useQuery({
    ...queries.corpusExamples(reviewId, corpusId, query, includeWordForms, corpusPageNumber),
    placeholderData: keepPreviousData,
  })
  const savedQuery = useQuery({
    ...queries.sourceExamples(reviewId, corpusId, query, savedPageNumber, PAGE_SIZE),
    placeholderData: keepPreviousData,
  })

  // Each tab remembers its own page
  const currentQuery = showingSavedExamples ? savedQuery : corpusQuery
  const currentPageNumber = showingSavedExamples ? savedPageNumber : corpusPageNumber
  const loading = currentQuery.isFetching
  const pageError = loading || !currentQuery.error ? undefined : errorMessage(currentQuery.error,
    showingSavedExamples ? 'Neizdevās ielādēt atzīmētos piemērus.' : 'Neizdevās ielādēt korpusa piemērus.')
  const refreshing = loading && currentQuery.data != null

  const corpusPage = showingSavedExamples ? null : corpusQuery.data
  const savedPage = showingSavedExamples ? savedQuery.data : null

  // The source button supplies the count for the starting view until its first page loads.
  const savedCount = savedQuery.data?.total ?? (startingView === 'saved' ? initialTotal : null)
  const corpusMatchCount = corpusQuery.data?.total ?? (startingView === 'corpus' ? initialTotal : null)
  const randomSelectionCount = corpusMatchCount === null ? requestedSampleSize : Math.min(requestedSampleSize, corpusMatchCount)
  const totalPages = showingSavedExamples ? savedPage?.totalPages ?? 0
    : Math.ceil((corpusMatchCount ?? 0) / (corpusPage?.pageSize ?? PAGE_SIZE))
  const displayedPage = savedPage?.page ?? corpusPage?.page ?? currentPageNumber

  const busy = saving || loading
  const canEditExamples = editable && !pageError
  const selectionDisabled = busy || !canEditExamples || !corpusMatchCount
    || corpusQuery.isError
  const canRemoveAll = canShowCorpusResults || !query
  const noRemovableExamples = !query && savedPage != null && savedPage.total <= savedPage.approvedTotal

  const sourceTitle = query ? `${label} – “${query}”` : label
  const title = canShowCorpusResults || savedCount === null ? sourceTitle : `${sourceTitle} (${savedCount})`
  const statusMessage = saving ? 'Saglabā piemērus…' : refreshing ? 'Atjaunina piemērus…' : ''

  function requestPage(page: number) {
    if (showingSavedExamples) {
      setSavedPageNumber(page)
    } else {
      setCorpusPageNumber(page)
    }
  }

  function handlePageChange(nextPage: number) {
    requestPage(nextPage)
    exampleListRef.current?.scrollTo({ top: 0 })
  }

  function handleViewChange(nextView: ExampleView) {
    if (view === nextView) return

    setActionError('')
    setView(nextView)
    exampleListRef.current?.scrollTo({ top: 0 })
  }

  // Runs a change to the review's examples, then every section reloads them.
  async function runAction(action: () => Promise<unknown>) {
    setSaving(true)
    setActionError('')
    try {
      await action()
      await refreshReview()
    } catch (cause) {
      setActionError(errorMessage(cause, 'Darbību neizdevās saglabāt.'))
    } finally {
      setSaving(false)
    }
  }

  function handleSaveExample(result: CorpusSearchResult, example: CorpusExample) {
    const matchStart = example.left.trimStart().length

    return examplesApi.saveExample(reviewId, {
      source: 'CORPUS',
      corpus: result.corpus,
      tokenNumber: example.tokenNumber,
      query: result.query,
      citation: example.citation,
      matchStart,
      matchEnd: matchStart + example.match.length,
      url: null,
      reference: example.reference || null,
    })
  }

  async function handleSaveExampleSense(senseId: string | null, approved: boolean) {
    if (!editingExample) return

    await examplesApi.updateExample(reviewId, editingExample.id, senseId, approved)
    await refreshReview()
    setEditingExample(null)
  }

  function confirmBulkAction(action: NonNullable<typeof bulkAction>) {
    setActionError('')
    setBulkAction(action)
  }

  function handleRemoveExample(exampleId: string) {
    if (corpusId === null) {
      setActionError('')
      setPendingRemoval(exampleId)
    } else {
      void runAction(() => examplesApi.deleteExample(reviewId, exampleId))
    }
  }

  return <>
    <Dialog
      title={title}
      size="tall"
      headerActions={canShowCorpusResults &&
        <div className="example-view-switch" role="group" aria-label="Rādāmie piemēri">
          <button
            type="button"
            aria-pressed={!showingSavedExamples}
            disabled={saving}
            onClick={() => handleViewChange('corpus')}
          >Visi ({corpusMatchCount ?? '…'})</button>
          <button
            type="button"
            aria-pressed={showingSavedExamples}
            disabled={saving}
            onClick={() => handleViewChange('saved')}
          >Atzīmētie ({savedCount ?? '…'})</button>
        </div>}
      busy={saving}
      showCloseButton
      onCancel={onClose}
    >
      {actionError && !pendingRemoval && !bulkAction && <p className="error" role="alert">{actionError}</p>}
      {pageError && <p className="error" role="alert">{pageError}{' '}
        <button
          className="btn btn-sm btn-outline-secondary"
          type="button"
          disabled={saving}
          onClick={() => void currentQuery.refetch()}
        >Atkārtot</button>
      </p>}
      <div
        ref={exampleListRef}
        className="example-scroll"
        role="region"
        aria-label={`${label}: piemēri`}
        tabIndex={0}
      >
        {loading && !refreshing && <p className="muted" role="status">Ielādē piemērus…</p>}
        {savedPage?.items.length === 0 && <p className="muted">Nav atzīmētu piemēru.</p>}
        {savedPage?.items.map((example) => <CorpusExampleRow
          key={example.id}
          selected
          sourceLabel={example.sourceLabel}
          sourceUrl={example.sourceUrl}
          corpusExampleUrl={example.corpusExampleUrl}
          exampleText={<ExampleText example={example} />}
          busy={busy}
          onToggle={canEditExamples && !example.approved ? () => handleRemoveExample(example.id) : undefined}
          onEditSense={editable ? () => setEditingExample(example) : undefined}
        />)}
        {corpusPage?.examples.length === 0 && <p className="muted">Piemēri netika atrasti.</p>}
        {corpusPage?.examples.map((example) => {
          const saved = example.saved
          const toggle = saved
            ? () => runAction(() => examplesApi.deleteExample(reviewId, saved.id))
            : () => runAction(() => handleSaveExample(corpusPage, example))
          return <CorpusExampleRow
            key={example.tokenNumber}
            selected={saved !== null}
            sourceLabel={example.sourceLabel}
            sourceUrl={example.sourceUrl}
            corpusExampleUrl={example.corpusExampleUrl}
            exampleText={<>{example.left}<strong>{example.match}</strong>{example.right}</>}
            busy={busy}
            onToggle={canEditExamples && !saved?.approved ? toggle : undefined}
            onEditSense={editable && saved ? () => setEditingExample(saved) : undefined}
          />
        })}
      </div>
      {(totalPages > 1 || canRemoveAll || statusMessage) && <div className="example-dialog-footer">
        <Pagination
          page={displayedPage}
          totalPages={totalPages}
          label={`${label}: lapošana`}
          disabled={busy}
          onPageChange={handlePageChange}
        />
        {statusMessage && <span className="example-dialog-progress" role="status">
          <span className="spinner-border spinner-border-sm" aria-hidden="true" />
          <span className="sr-only">{statusMessage}</span>
        </span>}
        {canRemoveAll && <div className="corpus-selection">
          <div className="corpus-selection-buttons" role="group" aria-label="Visu piemēru atlase">
            {canShowCorpusResults && <button
              type="button"
              disabled={selectionDisabled}
              onClick={() => confirmBulkAction({
                message: 'Pievienot visus atrastos piemērus?',
                run: () => examplesApi.saveCorpusExamples(reviewId, { corpus: corpusId, query, includeWordForms, count: null }),
              })}
            >
              Pievienot visus
            </button>}
            <button
              type="button"
              disabled={busy || !canEditExamples || noRemovableExamples}
              title="Noņemt neapstiprināto piemēru atlasi"
              onClick={() => confirmBulkAction({
                message: 'Noņemt visus šī avota neapstiprinātos piemērus?',
                run: () => examplesApi.deleteExamplesBySource(reviewId, corpusId),
              })}
            >
              Noņemt visus
            </button>
          </div>
          {canShowCorpusResults && <div className="corpus-random-selection">
            <button
              type="button"
              disabled={selectionDisabled || !Number.isInteger(randomSelectionCount) || randomSelectionCount < 1}
              onClick={() => confirmBulkAction({
                message: `Atlasīt nejauši (${randomSelectionCount})?`,
                run: () => examplesApi.saveCorpusExamples(reviewId, { corpus: corpusId, query, includeWordForms, count: randomSelectionCount }),
              })}
            >
              Atlasīt nejauši
            </button>
            <input
              type="number"
              min={1}
              max={corpusMatchCount ?? undefined}
              aria-label="Nejauši atlasāmo piemēru skaits"
              value={randomSelectionCount}
              disabled={selectionDisabled}
              onChange={(event) => setRequestedSampleSize(Number(event.target.value))}
            />
          </div>}
        </div>}
      </div>}
    </Dialog>
    {editingExample && <ExampleEditDialog
      example={editingExample}
      reviewId={reviewId}
      onSave={handleSaveExampleSense}
      onClose={() => setEditingExample(null)}
    />}
    {bulkAction && <ConfirmationDialog
      message={bulkAction.message}
      error={actionError}
      busy={saving}
      onConfirm={() => runAction(async () => {
        await bulkAction.run()
        setBulkAction(null)
      })}
      onCancel={() => {
        setBulkAction(null)
        setActionError('')
      }}
    />}
    {pendingRemoval && <ConfirmationDialog
      message="Noņemt šo atradumu no perēkļa?"
      error={actionError}
      busy={saving}
      onConfirm={() => runAction(async () => {
        await examplesApi.deleteExample(reviewId, pendingRemoval)
        setPendingRemoval(null)
      })}
      onCancel={() => {
        setPendingRemoval(null)
        setActionError('')
      }}
    />}
  </>
}
