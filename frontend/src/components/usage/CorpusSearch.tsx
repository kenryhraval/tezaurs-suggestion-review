import { useEffect, useState, type FormEvent } from 'react'
import * as corporaApi from '../../api/corpora'
import * as examplesApi from '../../api/examples'
import type { ExampleSourceCount, SaveExample, SelectCorpusExamples, Sense } from '../../api/types'
import { SearchField } from '../shared/SearchField'
import { ExampleSourceDialog } from './ExampleSourceDialog'

type Props = {
  reviewId: string
  initialQuery: string
  senses: Sense[]
  senseLoadState?: 'loading' | 'error'
  examplesVersion: number
  saving: boolean
  editable: boolean
  onExamplesChanged: () => void
  onSaveExample: (example: SaveExample) => Promise<void>
  onSaveCorpusExamples: (selection: SelectCorpusExamples) => Promise<void>
  onRemoveExample: (id: string) => Promise<void>
  onRemoveExamplesBySource: (corpus: string | null) => Promise<void>
}

type SubmittedSearch = {
  query: string
  includeWordForms: boolean
  savedOnly: boolean
}

type SearchResult = {
  submittedSearch: SubmittedSearch
  counts: ExampleSourceCount[]
  error: string
  someCorporaUnavailable: boolean
}

export function CorpusSearch({
  reviewId, initialQuery, senses, senseLoadState, examplesVersion, saving, editable, onExamplesChanged,
  onSaveExample, onSaveCorpusExamples, onRemoveExample, onRemoveExamplesBySource,
}: Props) {
  const [searchInput, setSearchInput] = useState(initialQuery)
  const [submittedSearch, setSubmittedSearch] = useState<SubmittedSearch | null>(null)
  const [includeWordForms, setIncludeWordForms] = useState(false)
  const [showSavedExamples, setShowSavedExamples] = useState(false)
  const [openedCorpus, setOpenedCorpus] = useState<ExampleSourceCount | null>(null)
  const [completedResult, setCompletedResult] = useState<SearchResult | null>(null)

  // Edits change saved counts. Live corpus counts only depend on the search.
  const savedExamplesVersion = submittedSearch?.savedOnly ? examplesVersion : null

  useEffect(() => {
    if (!submittedSearch) return

    const search = submittedSearch
    const controller = new AbortController()

    async function loadSearchCounts() {
      let counts: ExampleSourceCount[] = []
      let error = ''

      try {
        counts = search.savedOnly
          ? await examplesApi.getExampleCountsBySource(reviewId, search.query, controller.signal)
          : await corporaApi.getCorpusCounts(search.query, search.includeWordForms, controller.signal)
      } catch (cause) {
        error = cause instanceof Error ? cause.message : 'Neizdevās ielādēt meklēšanas rezultātus.'
      }

      if (!controller.signal.aborted) {
        setCompletedResult({
          submittedSearch: search,
          counts,
          error,
          someCorporaUnavailable: counts.some((source) => 'error' in source && source.error),
        })
      }
    }

    void loadSearchCounts()
    return () => controller.abort()
  }, [submittedSearch, reviewId, savedExamplesVersion])

  function startSearch(search: SubmittedSearch) {
    if (saving) return

    setOpenedCorpus(null)
    setSubmittedSearch(search.query || search.savedOnly ? search : null)
  }

  function searchCurrentInput(savedOnly: boolean, includeForms: boolean) {
    startSearch({ query: searchInput.trim(), includeWordForms: includeForms, savedOnly })
  }

  function handleSearchSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    searchCurrentInput(showSavedExamples, includeWordForms)
  }

  function handleSearchInputChange(value: string) {
    setSearchInput(value)
    if (!value) {
      setSubmittedSearch(null)
      setOpenedCorpus(null)
    }
  }

  // Each submission has its own identity, even when retrying the same query.
  const currentResult = completedResult?.submittedSearch === submittedSearch ? completedResult : null
  const visibleSources = currentResult?.counts.filter((source) => (source.total ?? 0) > 0) ?? []
  visibleSources.sort((first, second) => (second.total ?? 0) - (first.total ?? 0))

  let emptyMessage = currentResult?.someCorporaUnavailable ? 'Pieejamajos korpusos sakritību nav.' : 'Korpusos sakritību nav.'
  if (submittedSearch?.savedOnly) {
    emptyMessage = submittedSearch.query ? 'Atzīmētajos piemēros sakritību nav.' : 'Nav atzīmētu piemēru.'
  }

  return (
    <div className="usage-search">
      <form className="corpus-controls" onSubmit={handleSearchSubmit}>
        <p className="review-subtitle">
          {showSavedExamples ? 'Meklējiet atzīmētajos piemēros.'
            : `Meklējiet lietojumu${currentResult?.counts.length ? ` ${currentResult.counts.length} korpusos` : ' korpusos'}.`}
        </p>

        <SearchField
          label={showSavedExamples ? 'Meklēt atzīmētajos piemēros' : 'Meklēt lietojumu korpusos'}
          value={searchInput}
          required={!showSavedExamples}
          maxLength={255}
          disabled={saving}
          onChange={handleSearchInputChange}
        />

        <div className="corpus-search-options">
          <label>
            <input
              type="checkbox"
              checked={showSavedExamples}
              disabled={saving}
              onChange={(event) => {
                const savedOnly = event.target.checked
                setShowSavedExamples(savedOnly)
                searchCurrentInput(savedOnly, includeWordForms)
              }}
            />
            Tikai atzīmētos piemērus
          </label>

          <label>
            <input
              type="checkbox"
              checked={includeWordForms}
              disabled={saving || showSavedExamples}
              onChange={(event) => {
                const includeForms = event.target.checked
                setIncludeWordForms(includeForms)
                searchCurrentInput(showSavedExamples, includeForms)
              }}
            />
            Meklēt arī citas vārda formas
          </label>
        </div>
      </form>

      {submittedSearch && !currentResult && <p className="muted" role="status">
        {submittedSearch.savedOnly ? 'Meklē atzīmētajos piemēros…' : 'Meklē korpusos…'}
      </p>}

      {currentResult?.someCorporaUnavailable && (
        <p className="muted">Daļa korpusu nebija pieejami.</p>
      )}

      {currentResult?.error && <p className="error" role="alert">{currentResult.error}</p>}

      {visibleSources.length > 0 && (
        <div
          className="corpus-selector-scroll"
          role="region"
          tabIndex={0}
          aria-label={showSavedExamples ? 'Atzīmēto piemēru avotu izvēle' : 'Korpusu izvēle'}
        >
          <ul
            className="corpus-badges"
            aria-label={showSavedExamples ? 'Atzīmēto piemēru avoti' : 'Korpusu meklēšanas rezultāti'}
          >
            {visibleSources.map((corpus) => (
              <li key={String(corpus.id)}>
                <button
                  type="button"
                  disabled={saving}
                  aria-haspopup="dialog"
                  title={showSavedExamples ? `${corpus.total} atzīmēti piemēri` : `${corpus.total} atrasti šajā meklēšanā`}
                  onClick={() => setOpenedCorpus(corpus)}
                >
                  {corpus.label}<span>{corpus.total}</span>
                </button>
              </li>
            ))}
          </ul>
        </div>
      )}

      {currentResult && !currentResult.error && visibleSources.length === 0 && <p className="muted">{emptyMessage}</p>}

      {openedCorpus && submittedSearch && <ExampleSourceDialog
        key={String(openedCorpus.id)}
        reviewId={reviewId}
        examplesVersion={examplesVersion}
        senses={senses}
        senseLoadState={senseLoadState}
        onExamplesChanged={onExamplesChanged}
        corpusId={openedCorpus.id}
        label={openedCorpus.label}
        initialTotal={openedCorpus.total}
        initialView={submittedSearch.savedOnly ? 'saved' : 'corpus'}
        query={submittedSearch.query}
        includeWordForms={submittedSearch.includeWordForms}
        saving={saving}
        editable={editable}
        onSaveExample={onSaveExample}
        onSaveCorpusExamples={onSaveCorpusExamples}
        onRemoveExample={onRemoveExample}
        onRemoveExamplesBySource={onRemoveExamplesBySource}
        onClose={() => setOpenedCorpus(null)}
      />}
    </div>
  )
}
