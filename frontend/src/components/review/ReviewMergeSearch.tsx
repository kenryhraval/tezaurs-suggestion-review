import { useState, useId, type FormEvent } from 'react'
import { Link } from 'react-router'
import * as reviewsApi from '../../api/reviews'
import type { DuplicateReviewCandidate, Review } from '../../api/types'
import linkIcon from '../../assets/icons/link.svg'
import { reviewPath } from '../../review/links'
import { reviewStatusLabels } from '../../review/statuses'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import { Icon } from '../shared/Icon'
import { SearchField } from '../shared/SearchField'

type Props = {
  review: Review
  onMerge?: (sourceIds: string[]) => Promise<void>
}

export function ReviewMergeSearch({ review, onMerge }: Props) {
  const searchId = useId()
  const [query, setQuery] = useState(review.reviewedTerm.slice(0, 255))
  const [visibleCount, setVisibleCount] = useState(10)
  const [nextPage, setNextPage] = useState<number | null>(null)
  const [results, setResults] = useState<DuplicateReviewCandidate[] | null>(null)
  const [selectedIds, setSelectedIds] = useState<string[]>([])
  const [searching, setSearching] = useState(false)
  const [confirming, setConfirming] = useState(false)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  const visibleResults = results?.slice(0, visibleCount) ?? []

  function showLess() {
    setVisibleCount(10)
    const firstPageIds = results?.slice(0, 10).map((item) => item.id) ?? []
    setSelectedIds((ids) => ids.filter((id) => firstPageIds.includes(id)))
  }

  async function showMore() {
    if (nextPage !== null && visibleCount >= (results?.length ?? 0)) {
      if (!await loadResults(nextPage)) return
    }
    setVisibleCount((count) => count + 10)
  }

  async function handleSearch(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    await loadResults(0)
  }

  async function loadResults(page: number) {
    if (searching || query.trim().length < 2) return
    setSearching(true)
    if (page === 0) {
      setVisibleCount(10)
      setResults(null)
      setSelectedIds([])
      setNextPage(null)
    }
    setError('')

    try {
      const matches = await reviewsApi.getDuplicateReviewCandidates(query.trim(), review.id, page)
      setResults((previous) => page === 0 ? matches : [...(previous ?? []), ...matches])
      setNextPage(matches.length === 10 ? page + 1 : null)
      return true
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Neizdevās atrast perēkļus.')
      return false
    } finally {
      setSearching(false)
    }
  }

  async function handleMerge() {
    if (!onMerge || saving) return

    setSaving(true)
    setError('')
    try {
      await onMerge(selectedIds)
      setResults(null)
      setSelectedIds([])
      setNextPage(null)
      setConfirming(false)
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Neizdevās apvienot perēkļus.')
    } finally {
      setSaving(false)
    }
  }

  return <>
    <form onSubmit={handleSearch}>
      <label className="muted" htmlFor={searchId}>Meklēt citus, iespējams, dublējošus perēkļus</label>
      <SearchField
        id={searchId}
        label="Meklēt perēkļus"
        value={query}
        required
        minLength={2}
        maxLength={255}
        disabled={searching}
        onChange={(value) => {
          setQuery(value)
          setResults(null)
          setSelectedIds([])
          setNextPage(null)
          setError('')
        }}
      />
    </form>
    {searching && results === null && <p className="muted" role="status">Meklē perēkļus…</p>}
    {error && !confirming && <p className="error" role="alert">{error}</p>}
    {results?.length === 0 && <p className="muted">Atbilstoši perēkļi netika atrasti.</p>}
    {results && results.length > 0 && <div className="review-merge-results">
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
                <span>{item.reviewedTerm}</span>
              </label>
              <span className={item.canBeMergeSource ? undefined : 'error'}>{reviewStatusLabels[item.status]}</span>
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
      {(nextPage !== null || visibleCount < results.length) && <button className="btn btn-sm btn-light" type="button" disabled={searching}
        onClick={showMore}>{searching ? 'Ielādē…' : 'Rādīt vairāk'}</button>}
      {visibleResults.length > 10 && <button className="btn btn-sm btn-light" type="button" disabled={searching}
        onClick={showLess}>Rādīt mazāk</button>}
    </div>}
    {confirming && onMerge && <ConfirmationDialog
      title="Apvienot perēkļus"
      message={`Atlasīto perēkļu ieteikumi tiks pievienoti perēklim “${review.reviewedTerm}”. Atlasītie perēkļi, to atradumi un melnraksti tiks dzēsti.`}
      busy={saving}
      error={error}
      onConfirm={handleMerge}
      onCancel={() => { setError(''); setConfirming(false) }}
    />}
  </>
}
