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
import { useReviewMutation } from '../../api/queryClient'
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
  // The source's count is shown until the dialog loads its first page.
  const { id: corpusId, label, total: initialTotal } = source
  const canShowCorpusResults = corpusId !== null && query !== ''
  // External sources and searches with no text only have a saved-examples view.
  const startingView = canShowCorpusResults ? initialView : 'saved'

  const [view, setView] = useState<ExampleView>(startingView)
  const [corpusPageNumber, setCorpusPageNumber] = useState(0)
  const [savedPageNumber, setSavedPageNumber] = useState(0)
  const [requestedSampleSize, setRequestedSampleSize] = useState(50)
  const [pendingRemoval, setPendingRemoval] = useState<string | null>(null)
  const [editingExample, setEditingExample] = useState<CorpusExample['saved']>(null)
  // Changes to many examples are confirmed first; adding all asks for as many random examples as there are matches
  const [confirmingAdd, setConfirmingAdd] = useState<{ corpus: string, count: number, all: boolean } | null>(null)
  const [confirmingRemoveAll, setConfirmingRemoveAll] = useState(false)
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

  const saveExample = useReviewMutation(reviewId, ({ result, example }: { result: CorpusSearchResult, example: CorpusExample }) => {
    const matchStart = example.left.trimStart().length
    return examplesApi.saveCorpusExample(reviewId, {
      corpus: result.corpus,
      tokenNumber: example.tokenNumber,
      query: result.query,
      citation: example.citation,
      matchStart,
      matchEnd: matchStart + example.match.length,
      reference: example.reference || null,
    })
  })
  const removeExample = useReviewMutation(reviewId, (exampleId: string) => examplesApi.deleteExample(reviewId, exampleId))
  const addExamples = useReviewMutation(reviewId, ({ corpus, count }: { corpus: string, count: number }) =>
    examplesApi.selectCorpusExamples(reviewId, { corpus, query, includeWordForms, count }))
  const removeAll = useReviewMutation(reviewId, () => examplesApi.deleteExamplesBySource(reviewId, corpusId))

  // The tab shown; each tab remembers its own page
  const showingSavedExamples = view === 'saved'
  const currentQuery = showingSavedExamples ? savedQuery : corpusQuery
  const currentPageNumber = showingSavedExamples ? savedPageNumber : corpusPageNumber
  const corpusPage = showingSavedExamples ? null : corpusQuery.data
  const savedPage = showingSavedExamples ? savedQuery.data : null

  // Loading and saving; only one change runs at a time
  const loading = currentQuery.isFetching
  const refreshing = loading && currentQuery.data != null
  const pageError = loading ? '' : errorMessage(currentQuery.error)
  const saving = saveExample.isPending || removeExample.isPending || addExamples.isPending || removeAll.isPending
  const busy = saving || loading
  const statusMessage = saving ? 'Saglabā piemērus…' : refreshing ? 'Atjaunina piemērus…' : ''

  // Counts and paging; the source button supplies the count for the starting tab until its first page loads
  const savedCount = savedQuery.data?.total ?? (startingView === 'saved' ? initialTotal : null)
  const corpusMatchCount = corpusQuery.data?.total ?? (startingView === 'corpus' ? initialTotal : null)
  const randomSelectionCount = corpusMatchCount === null ? requestedSampleSize : Math.min(requestedSampleSize, corpusMatchCount)
  const totalPages = showingSavedExamples ? savedPage?.totalPages ?? 0
    : Math.ceil((corpusMatchCount ?? 0) / (corpusPage?.pageSize ?? PAGE_SIZE))
  const displayedPage = savedPage?.page ?? corpusPage?.page ?? currentPageNumber

  // What the user may do now
  const canEditExamples = editable && !pageError
  const selectionDisabled = busy || !canEditExamples || !corpusMatchCount || corpusQuery.isError
  const canRemoveAll = canShowCorpusResults || !query
  const noRemovableExamples = !query && savedPage != null && savedPage.total <= savedPage.approvedTotal

  // Dialog title: the source, the searched text and, without corpus results, the saved count
  const sourceTitle = query ? `${label} – “${query}”` : label
  const title = canShowCorpusResults || savedCount === null ? sourceTitle : `${sourceTitle} (${savedCount})`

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

    saveExample.reset()
    removeExample.reset()
    setView(nextView)
    exampleListRef.current?.scrollTo({ top: 0 })
  }

  // Changes to many examples are confirmed first
  function requestAddAll() {
    if (corpusId === null) return
    addExamples.reset()
    setConfirmingAdd({ corpus: corpusId, count: corpusMatchCount ?? 0, all: true })
  }

  function requestRandomSelection() {
    if (corpusId === null) return
    addExamples.reset()
    setConfirmingAdd({ corpus: corpusId, count: randomSelectionCount, all: false })
  }

  function requestRemoveAll() {
    removeAll.reset()
    setConfirmingRemoveAll(true)
  }

  // A corpus example can be saved again from the results; one from another source would be lost, so it is confirmed
  function handleRemoveExample(exampleId: string) {
    if (corpusId === null) {
      removeExample.reset()
      setPendingRemoval(exampleId)
    } else {
      removeExample.mutate(exampleId)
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
      {saveExample.error && <p className="error" role="alert">{errorMessage(saveExample.error)}</p>}
      {removeExample.error && !pendingRemoval && <p className="error" role="alert">{errorMessage(removeExample.error)}</p>}
      {pageError && <p className="error" role="alert">{pageError}{' '}
        <button
          className="btn btn-sm btn-outline-secondary"
          type="button"
          disabled={saving}
          onClick={() => currentQuery.refetch()}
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
            ? () => removeExample.mutate(saved.id)
            : () => saveExample.mutate({ result: corpusPage, example })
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
              onClick={requestAddAll}
            >
              Pievienot visus
            </button>}
            <button
              type="button"
              disabled={busy || !canEditExamples || noRemovableExamples}
              title="Noņemt neapstiprināto piemēru atlasi"
              onClick={requestRemoveAll}
            >
              Noņemt visus
            </button>
          </div>
          {canShowCorpusResults && <div className="corpus-random-selection">
            <button
              type="button"
              disabled={selectionDisabled || !Number.isInteger(randomSelectionCount) || randomSelectionCount < 1}
              onClick={requestRandomSelection}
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
      onClose={() => setEditingExample(null)}
    />}
    {confirmingAdd && <ConfirmationDialog
      message={confirmingAdd.all ? 'Pievienot visus atrastos piemērus?' : `Atlasīt nejauši (${confirmingAdd.count})?`}
      error={errorMessage(addExamples.error)}
      busy={addExamples.isPending}
      onConfirm={() => addExamples.mutate(confirmingAdd, { onSuccess: () => setConfirmingAdd(null) })}
      onCancel={() => setConfirmingAdd(null)}
    />}
    {confirmingRemoveAll && <ConfirmationDialog
      message="Noņemt visus šī avota neapstiprinātos piemērus?"
      error={errorMessage(removeAll.error)}
      busy={removeAll.isPending}
      onConfirm={() => removeAll.mutate(undefined, { onSuccess: () => setConfirmingRemoveAll(false) })}
      onCancel={() => setConfirmingRemoveAll(false)}
    />}
    {pendingRemoval && <ConfirmationDialog
      message="Noņemt šo atradumu no perēkļa?"
      error={errorMessage(removeExample.error)}
      busy={removeExample.isPending}
      onConfirm={() => removeExample.mutate(pendingRemoval, { onSuccess: () => setPendingRemoval(null) })}
      onCancel={() => {
        setPendingRemoval(null)
        removeExample.reset()
      }}
    />}
  </>
}
