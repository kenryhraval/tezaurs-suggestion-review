import { useState, type FormEvent } from 'react'
import { useQuery } from '@tanstack/react-query'
import type { ExampleSourceCount } from '../../api/types'
import { SearchField } from '../shared/SearchField'
import { ExampleSourceDialog } from './ExampleSourceDialog'
import { errorMessage } from '../../api/request'
import { queries } from '../../api/queries'

type Props = {
  reviewId: string
  // Fills the search field at first; the linguist can then change it
  initialQuery: string
  editable: boolean
}

type SubmittedSearch = {
  query: string
  includeWordForms: boolean
  savedOnly: boolean
}

export function CorpusSearch({ reviewId, initialQuery, editable }: Props) {
  const [searchInput, setSearchInput] = useState(initialQuery)
  const [submittedSearch, setSubmittedSearch] = useState<SubmittedSearch | null>(null)
  const [includeWordForms, setIncludeWordForms] = useState(false)
  const [showSavedExamples, setShowSavedExamples] = useState(false)
  const [openedCorpus, setOpenedCorpus] = useState<ExampleSourceCount | null>(null)

  // Saved examples belong to the perēklis and reload after example edits; corpus counts only depend on the search.
  // Only the query for the submitted kind of search loads.
  const savedCounts = useQuery(queries.exampleCountsBySource(reviewId,
    submittedSearch?.savedOnly ? submittedSearch.query : null))
  const corpusCounts = useQuery(queries.corpusCounts(submittedSearch?.savedOnly ? null : submittedSearch))

  const search = submittedSearch?.savedOnly ? savedCounts : corpusCounts
  const counts = search.data
  // An unavailable corpus does not fail the search: the server reports it and the other corpora are shown
  const unavailableCorpora = submittedSearch?.savedOnly ? [] : corpusCounts.data?.filter((corpus) => corpus.error) ?? []
  const unavailableMessage = unavailableCorpora[0]?.error ?? null
  const allCorporaUnavailable = counts !== undefined && counts.length > 0 && unavailableCorpora.length === counts.length

  function startSearch(nextSearch: SubmittedSearch) {
    setOpenedCorpus(null)
    const next = nextSearch.query || nextSearch.savedOnly ? nextSearch : null
    // Submitting the same search again loads it again (for example, after an error)
    if (next && JSON.stringify(next) === JSON.stringify(submittedSearch)) {
      void search.refetch()
    }
    setSubmittedSearch(next)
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

  const visibleSources = counts?.filter((source) => (source.total ?? 0) > 0) ?? []

  let emptyMessage = unavailableCorpora.length > 0 ? 'Pieejamajos korpusos sakritību nav.' : 'Korpusos sakritību nav.'
  if (submittedSearch?.savedOnly) {
    emptyMessage = submittedSearch.query ? 'Atzīmētajos piemēros sakritību nav.' : 'Nav atzīmētu piemēru.'
  }

  return (
    <div className="usage-search">
      <form className="corpus-controls" onSubmit={handleSearchSubmit}>
        <p className="review-subtitle">
          {showSavedExamples ? 'Meklējiet atzīmētajos piemēros.'
            : `Meklējiet lietojumu${counts?.length ? ` ${counts.length} korpusos` : ' korpusos'}.`}
        </p>

        <SearchField
          label={showSavedExamples ? 'Meklēt atzīmētajos piemēros' : 'Meklēt lietojumu korpusos'}
          value={searchInput}
          maxLength={255}
          required={!showSavedExamples}
          onChange={handleSearchInputChange}
        />

        <div className="corpus-search-options">
          <label>
            <input
              type="checkbox"
              checked={showSavedExamples}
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
              disabled={showSavedExamples}
              onChange={(event) => {
                const includeForms = event.target.checked
                setIncludeWordForms(includeForms)
                searchCurrentInput(showSavedExamples, includeForms)
              }}
            />
            Visas vārda formas
          </label>
        </div>
      </form>

      {submittedSearch && search.isLoading && <p className="muted" role="status">
        {submittedSearch.savedOnly ? 'Meklē atzīmētajos piemēros…' : 'Meklē korpusos…'}
      </p>}

      {unavailableMessage && (
        <p className="error" role="alert">{unavailableMessage}</p>
      )}

      {search.error && <p className="error" role="alert">{errorMessage(search.error)}</p>}

      {visibleSources.length > 0 && (
        <ul
          className="review-result-list corpus-result-list"
          tabIndex={0}
          aria-label={showSavedExamples ? 'Atzīmēto piemēru avoti' : 'Korpusu meklēšanas rezultāti'}
        >
          {visibleSources.map((corpus) => (
            <li className="review-result" key={String(corpus.id)}>
              <button
                className="review-result-row corpus-result-button"
                type="button"
                aria-haspopup="dialog"
                title={showSavedExamples ? `${corpus.total} atzīmēti piemēri` : `${corpus.total} atrasti šajā meklēšanā`}
                onClick={() => setOpenedCorpus(corpus)}
              >
                <span>{corpus.label}</span>
                <span className="corpus-result-count">{corpus.total}</span>
              </button>
            </li>
          ))}
        </ul>
      )}

      {counts && !search.isLoading && !allCorporaUnavailable && visibleSources.length === 0 && <p className="muted">{emptyMessage}</p>}

      {openedCorpus && submittedSearch && <ExampleSourceDialog
        key={String(openedCorpus.id)}
        reviewId={reviewId}
        source={openedCorpus}
        initialView={submittedSearch.savedOnly ? 'saved' : 'corpus'}
        query={submittedSearch.query}
        includeWordForms={submittedSearch.includeWordForms}
        editable={editable}
        onClose={() => setOpenedCorpus(null)}
      />}
    </div>
  )
}
