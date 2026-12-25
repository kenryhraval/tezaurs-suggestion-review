import { useEffect, useState, useId, type FormEvent } from 'react'
import { Link } from 'react-router'
import * as reviewsApi from '../../api/reviews'
import type { DuplicateReviewCandidate, Review } from '../../api/types'
import linkIcon from '../../assets/icons/link.svg'
import { reviewPath } from '../../review/links'
import { reviewStatusLabels } from '../../review/statuses'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import chevronDown from '../../assets/icons/chevron-down.svg'
import { Icon } from '../shared/Icon'
import { SearchField } from '../shared/SearchField'
import { errorMessage } from '../../api/request'

const pageSize = 10

type Props = {
  review: Review
  onMerge?: (sourceIds: string[]) => Promise<void>
}

export function ReviewMergeSearch({ review, onMerge }: Props) {
  const searchId = useId()
  const initialQuery = review.reviewedTerm.slice(0, 255)
  const [query, setQuery] = useState(initialQuery)
  const [visibleCount, setVisibleCount] = useState(pageSize)
  const [results, setResults] = useState<{ items: DuplicateReviewCandidate[], nextPage: number | null } | null>(null)
  const [selectedIds, setSelectedIds] = useState<string[]>([])
  const [pendingPage, setPendingPage] = useState<number | null>(() => initialQuery.trim().length >= 2 ? 0 : null)
  const searching = pendingPage !== null
  const [confirming, setConfirming] = useState(false)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  const visibleResults = results?.items.slice(0, visibleCount) ?? []

  useEffect(() => {
    if (pendingPage === null) return
    const controller = new AbortController()

    const page = pendingPage

    async function loadCandidates() {
      try {
        const matches = await reviewsApi.getDuplicateReviewCandidates(query.trim(), review.id, page, controller.signal)
        if (controller.signal.aborted) return
        setResults((previous) => ({
          items: page === 0 ? matches : [...(previous?.items ?? []), ...matches],
          nextPage: matches.length === pageSize ? page + 1 : null,
        }))
        if (page > 0) setVisibleCount((count) => count + pageSize)
      } catch (cause) {
        if (!controller.signal.aborted) setError(errorMessage(cause, 'Neizdevās atrast perēkļus.'))
      } finally {
        if (!controller.signal.aborted) setPendingPage(null)
      }
    }

    void loadCandidates()

    return () => controller.abort()
  }, [pendingPage, query, review.id])

  function showLess() {
    setVisibleCount(pageSize)
    const firstPageIds = visibleResults.slice(0, pageSize).map((item) => item.id)
    setSelectedIds((ids) => ids.filter((id) => firstPageIds.includes(id)))
  }

  function showMore() {
    if (!results) return
    if (visibleCount < results.items.length) {
      setVisibleCount((count) => count + pageSize)
    } else {
      setError('')
      setPendingPage(results.nextPage)
    }
  }

  function clearResults() {
    setVisibleCount(pageSize)
    setResults(null)
    setSelectedIds([])
    setError('')
  }

  function searchFirstPage() {
    clearResults()
    setPendingPage(0)
  }

  function handleSearch(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!searching && query.trim().length >= 2) searchFirstPage()
  }

  async function handleMerge() {
    if (!onMerge || saving) return

    setSaving(true)
    setError('')
    try {
      await onMerge(selectedIds)
      setConfirming(false)
      searchFirstPage()
    } catch (cause) {
      setError(errorMessage(cause, 'Neizdevās apvienot perēkļus.'))
    } finally {
      setSaving(false)
    }
  }

  return <>
    <form onSubmit={handleSearch}>
      <label className="review-subtitle" htmlFor={searchId}>Meklējiet perēkļus par to pašu vārdu.</label>
      <SearchField
        label="Meklēt perēkļus"
        value={query}
        id={searchId}
        minLength={2}
        maxLength={255}
        required
        disabled={searching || saving}
        onChange={(value) => {
          setQuery(value)
          clearResults()
        }}
      />
    </form>
    {searching && results === null && <p className="muted" role="status">Meklē perēkļus…</p>}
    {error && !confirming && <p className="error" role="alert">{error}</p>}
    {results?.items.length === 0 && <p className="muted">Atbilstoši perēkļi netika atrasti.</p>}
    {results && visibleResults.length > 0 && <div className="review-merge-results">
      <ul className="review-result-list">
        {visibleResults.map((item) => {
          const meanings = [...new Set(item.suggestedMeanings.map((meaning) => meaning.trim()).filter(Boolean))].slice(0, 3)
          return <li className="review-result" data-blocked={!item.canBeMergeSource} key={item.id}>
            <div className="review-result-row review-merge-columns">
              <label>
                <input type="checkbox" disabled={!onMerge || !item.canBeMergeSource || saving} checked={selectedIds.includes(item.id)}
                  onChange={(event) => {
                    const checked = event.target.checked
                    setSelectedIds((ids) => checked ? [...ids, item.id] : ids.filter((id) => id !== item.id))
                  }} />
                <span>
                  {item.reviewedTerm} <span className={item.canBeMergeSource ? 'muted' : 'error'}>({reviewStatusLabels[item.status]})</span>
                </span>
              </label>
              <span title="Ieteikumu skaits"><span className="sr-only">Ieteikumi: </span>{item.sourceCount}</span>
              <Link className="review-merge-link" to={reviewPath(item.publicId)} target="_blank" rel="noopener"
                aria-label={`Atvērt perēkli “${item.reviewedTerm}” jaunā cilnē`}>
                <Icon src={linkIcon} />
              </Link>
            </div>
            {meanings.length > 0 && (
              <div className="review-result-preview" tabIndex={0} aria-label="Ieteiktās nozīmes">
                {meanings.map((meaning) => <div key={meaning}>{meaning}</div>)}
              </div>
            )}
          </li>
        })}
      </ul>
      <button className="text-action" type="button" disabled={!onMerge || searching || selectedIds.length === 0}
        onClick={() => { setError(''); setConfirming(true) }}>
        Apvienot
      </button>
      {(results.nextPage !== null || visibleCount < results.items.length) && <button className="text-action disclosure-toggle" data-direction="down" type="button" disabled={searching}
        onClick={showMore}>{searching ? 'Ielādē…' : 'Rādīt vairāk'} <Icon src={chevronDown} /></button>}
      {visibleResults.length > pageSize && <button className="text-action disclosure-toggle" data-direction="up" type="button" disabled={searching}
        onClick={showLess}>Rādīt mazāk <Icon src={chevronDown} /></button>}
    </div>}
    {confirming && onMerge && <ConfirmationDialog
      title="Apvienot perēkļus"
      message={`Atlasīto perēkļu ieteikumi tiks pievienoti perēklim “${review.reviewedTerm}”. Atlasītie perēkļi, to atradumi un melnraksti tiks dzēsti.`}
      error={error}
      busy={saving}
      onConfirm={handleMerge}
      onCancel={() => { setError(''); setConfirming(false) }}
    />}
  </>
}
