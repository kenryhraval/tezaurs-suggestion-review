import { useEffect, useRef, useState } from 'react'
import { getSavedExamplePage, searchCorpus } from '../../api/client'
import type { CorpusExample, CorpusSearchResult, SavedExamplePage, SaveExample, SelectCorpusExamples } from '../../api/types'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import { ExampleText } from '../shared/ExampleText'
import { Dialog } from '../shared/Dialog'
import { Pagination } from '../shared/Pagination'
import { CorpusExampleRow } from './CorpusExampleRow'

type ExampleView = 'corpus' | 'saved'

type Props = {
  reviewId: string
  examplesVersion: number
  corpusId: string | null
  label: string
  initialTotal: number | null
  initialView: ExampleView
  query: string
  exactOnly: boolean
  saving: boolean
  editable: boolean
  onSaveExample: (example: SaveExample) => Promise<void>
  onSaveCorpusExamples: (selection: SelectCorpusExamples) => Promise<void>
  onRemoveExample: (id: string) => Promise<void>
  onRemoveExamplesBySource: (corpus: string | null) => Promise<void>
  onClose: () => void
}

const PAGE_SIZE = 25

type PageRequest = { page: number }

type LoadedPage<T> = {
  request: PageRequest
  examplesVersion: number
  result: T | null
  error?: string
}

export function ExampleSourceDialog({ reviewId, examplesVersion, corpusId, label, initialTotal, initialView,
  query, exactOnly, saving, editable,
  onSaveExample, onSaveCorpusExamples, onRemoveExample, onRemoveExamplesBySource, onClose }: Props) {
  const canShowCorpusResults = corpusId !== null && query !== ''
  // External sources and searches with no text only have a saved-examples view.
  const startingView = canShowCorpusResults ? initialView : 'saved'
  const [view, setView] = useState<ExampleView>(startingView)
  const showingSavedExamples = view === 'saved'
  const [corpusRequest, setCorpusRequest] = useState<PageRequest>({ page: 0 })
  const [savedRequest, setSavedRequest] = useState<PageRequest>({ page: 0 })
  const [loadedCorpusPage, setLoadedCorpusPage] = useState<LoadedPage<CorpusSearchResult> | null>(null)
  const [loadedSavedPage, setLoadedSavedPage] = useState<LoadedPage<SavedExamplePage> | null>(null)
  const [requestedSampleSize, setRequestedSampleSize] = useState(50)
  const [actionError, setActionError] = useState('')
  const [pendingRemoval, setPendingRemoval] = useState<string | null>(null)
  const exampleListRef = useRef<HTMLDivElement>(null)

  // Each tab remembers its own requested page and last response.
  const pageRequest = showingSavedExamples ? savedRequest : corpusRequest
  const pageResponse = showingSavedExamples ? loadedSavedPage : loadedCorpusPage

  // Paging, retrying, or editing examples refreshes the page while its previous rows remain visible.
  const loading = pageResponse?.request !== pageRequest || pageResponse.examplesVersion !== examplesVersion
  const pageError = loading ? undefined : pageResponse.error
  const refreshing = loading && pageResponse?.result != null

  const corpusPage = showingSavedExamples ? null : loadedCorpusPage?.result
  const savedPage = showingSavedExamples ? loadedSavedPage?.result : null
  // The source button supplies the count for the starting view until its first page loads.
  const savedCount = loadedSavedPage?.result?.total ?? (startingView === 'saved' ? initialTotal : null)
  const corpusMatchCount = loadedCorpusPage?.result?.total ?? (startingView === 'corpus' ? initialTotal : null)
  const randomSelectionCount = corpusMatchCount === null ? requestedSampleSize : Math.min(requestedSampleSize, corpusMatchCount)
  const totalPages = showingSavedExamples ? savedPage?.totalPages ?? 0
    : Math.ceil((corpusMatchCount ?? 0) / (corpusPage?.pageSize ?? PAGE_SIZE))
  const displayedPage = savedPage?.page ?? (corpusPage ? corpusPage.page - 1 : pageRequest.page)
  const busy = saving || loading
  const canEditExamples = editable && !pageError
  const selectionDisabled = busy || !canEditExamples || !corpusPage?.total
  const canRemoveAll = !showingSavedExamples || !query
  const sourceTitle = query ? `${label} – “${query}”` : label
  const title = canShowCorpusResults || savedCount === null ? sourceTitle : `${sourceTitle} (${savedCount})`
  const statusMessage = saving ? 'Saglabā piemērus…' : refreshing ? 'Atjaunina piemērus…' : ''

  // Both views start at page one and reload independently of which view is open.
  useEffect(() => {
    if (corpusId === null || !query) return
    const controller = new AbortController()

    async function loadCorpusPage(corpus: string) {
      try {
        const result = await searchCorpus(reviewId, query, corpus, corpusRequest.page + 1, exactOnly, controller.signal)
        if (!controller.signal.aborted) setLoadedCorpusPage({ request: corpusRequest, examplesVersion, result })
      } catch (cause) {
        const error = cause instanceof Error ? cause.message : 'Neizdevās ielādēt korpusa piemērus.'
        if (!controller.signal.aborted) {
          setLoadedCorpusPage((previous) => ({
            request: corpusRequest, examplesVersion, result: previous?.result ?? null, error,
          }))
        }
      }
    }

    void loadCorpusPage(corpusId)
    return () => controller.abort()
  }, [reviewId, query, corpusId, exactOnly, corpusRequest, examplesVersion])

  useEffect(() => {
    const controller = new AbortController()

    async function loadSavedPage() {
      try {
        const result = await getSavedExamplePage(reviewId, savedRequest.page, PAGE_SIZE, {
          corpus: corpusId ?? undefined,
          source: corpusId === null ? 'EXTERNAL' : undefined,
          query,
        }, controller.signal)
        if (!controller.signal.aborted) setLoadedSavedPage({ request: savedRequest, examplesVersion, result })
      } catch (cause) {
        const error = cause instanceof Error ? cause.message : 'Neizdevās ielādēt atzīmētos piemērus.'
        if (!controller.signal.aborted) {
          setLoadedSavedPage((previous) => ({
            request: savedRequest, examplesVersion, result: previous?.result ?? null, error,
          }))
        }
      }
    }

    void loadSavedPage()
    return () => controller.abort()
  }, [reviewId, query, corpusId, savedRequest, examplesVersion])

  function requestPage(page: number) {
    if (showingSavedExamples) {
      setSavedRequest({ page })
    } else {
      setCorpusRequest({ page })
    }
  }

  function changePage(nextPage: number) {
    requestPage(nextPage)
    exampleListRef.current?.scrollTo({ top: 0 })
  }

  function changeView(nextView: ExampleView) {
    if (view === nextView) return
    setActionError('')
    setView(nextView)
    exampleListRef.current?.scrollTo({ top: 0 })
  }

  async function perform(action: () => Promise<void>) {
    setActionError('')
    try {
      await action()
    } catch (cause) {
      setActionError(cause instanceof Error ? cause.message : 'Darbību neizdevās saglabāt.')
    }
  }

  function saveExample(result: CorpusSearchResult, example: CorpusExample) {
    const matchStart = example.left.trimStart().length
    return onSaveExample({ source: 'CORPUS', corpus: result.corpus, tokenNumber: example.tokenNumber,
      query: result.query, citation: example.citation, matchStart, matchEnd: matchStart + example.match.length,
      url: result.url, reference: example.reference || null, note: null })
  }

  function removeSavedExample(exampleId: string) {
    if (corpusId === null) {
      setActionError('')
      setPendingRemoval(exampleId)
    } else {
      void perform(() => onRemoveExample(exampleId))
    }
  }

  return <>
    <Dialog title={title} busy={saving} size="tall" showCloseButton onCancel={onClose}
      headerActions={canShowCorpusResults &&
        <div className="example-view-switch" role="group" aria-label="Rādāmie piemēri">
          <button type="button" aria-pressed={!showingSavedExamples} disabled={saving}
            onClick={() => changeView('corpus')}>Visi ({corpusMatchCount ?? '…'})</button>
          <button type="button" aria-pressed={showingSavedExamples} disabled={saving}
            onClick={() => changeView('saved')}>Atzīmētie ({savedCount ?? '…'})</button>
        </div>}>
      {actionError && !pendingRemoval && <p className="error" role="alert">{actionError}</p>}
      {pageError && <p className="error" role="alert">{pageError}{' '}
        <button className="btn btn-sm btn-outline-secondary" type="button" disabled={saving}
          onClick={() => requestPage(pageRequest.page)}>Atkārtot</button>
      </p>}
      <div ref={exampleListRef} className="example-scroll" role="region" aria-label={`${label}: piemēri`} tabIndex={0}>
        {loading && !refreshing && <p className="muted" role="status">Ielādē piemērus…</p>}
        {savedPage?.items.length === 0 && <p className="muted">Nav atzīmētu piemēru.</p>}
        {savedPage?.items.map((example) => <CorpusExampleRow key={example.id} selected busy={busy}
          sourceLabel={example.sourceLabel} sourceUrl={example.sourceUrl ?? example.url}
          originalSource={example.sourceUrl !== null}
          onToggle={canEditExamples && !example.approved ? () => removeSavedExample(example.id) : undefined}>
          <ExampleText example={example} />
        </CorpusExampleRow>)}
        {corpusPage?.examples.length === 0 && <p className="muted">Piemēri netika atrasti.</p>}
        {corpusPage?.examples.map((example) => {
          const saved = example.saved
          const toggle = saved
            ? () => perform(() => onRemoveExample(saved.id))
            : () => perform(() => saveExample(corpusPage, example))
          return <CorpusExampleRow key={example.tokenNumber} selected={saved !== null} busy={busy}
            sourceLabel={example.sourceLabel} sourceUrl={example.sourceUrl ?? corpusPage.url}
            originalSource={example.sourceUrl !== null} onToggle={canEditExamples && !saved?.approved ? toggle : undefined}>
            {example.left}<strong>{example.match}</strong>{example.right}
          </CorpusExampleRow>
        })}
      </div>
      {(totalPages > 1 || canRemoveAll || statusMessage) && <div className="example-dialog-footer">
        <Pagination page={displayedPage} totalPages={totalPages} disabled={busy}
          label={`${label}: lapošana`} onPageChange={changePage} />
        {statusMessage && <span className="example-dialog-progress" role="status">
          <span className="spinner-border spinner-border-sm" aria-hidden="true" />
          <span className="sr-only">{statusMessage}</span>
        </span>}
        {canRemoveAll && <div className="corpus-selection">
          <div className="corpus-selection-buttons" role="group" aria-label="Visu piemēru atlase">
            {!showingSavedExamples && corpusId !== null && <button type="button" disabled={selectionDisabled}
              onClick={() => perform(() => onSaveCorpusExamples({ corpus: corpusId, query, exactOnly, count: null }))}>
              Pievienot visus
            </button>}
            <button type="button"
              disabled={busy || !canEditExamples || (savedPage != null && savedPage.total <= savedPage.approvedTotal)}
              title="Noņemt neapstiprināto piemēru atlasi" onClick={() => perform(() => onRemoveExamplesBySource(corpusId))}>
              Noņemt visus
            </button>
          </div>
          {!showingSavedExamples && corpusId !== null && <div className="corpus-random-selection">
            <button type="button"
              disabled={selectionDisabled || !Number.isInteger(randomSelectionCount) || randomSelectionCount < 1}
              onClick={() => perform(() => onSaveCorpusExamples({ corpus: corpusId, query, exactOnly, count: randomSelectionCount }))}>
              Atlasīt nejauši
            </button>
            <input type="number" min={1} max={corpusMatchCount ?? undefined}
              aria-label="Nejauši atlasāmo piemēru skaits" value={randomSelectionCount} disabled={selectionDisabled}
              onChange={(event) => setRequestedSampleSize(Number(event.target.value))} />
          </div>}
        </div>}
      </div>}
    </Dialog>
    {pendingRemoval && <ConfirmationDialog destructive busy={saving} error={actionError}
      message="Noņemt šo atradumu no perēkļa?" onConfirm={() => perform(async () => {
        await onRemoveExample(pendingRemoval)
        setPendingRemoval(null)
      })} onCancel={() => {
        setPendingRemoval(null)
        setActionError('')
      }} />}
  </>
}
