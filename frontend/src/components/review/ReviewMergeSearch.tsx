import { useState, useId, type FormEvent } from 'react'
import { useInfiniteQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import type { Review } from '../../api/types'
import linkIcon from '../../assets/icons/link.svg'
import { reviewPath } from '../../review/links'
import { reviewStatusLabels } from '../../review/statuses'
import { ConfirmationDialog } from '../shared/ConfirmationDialog'
import chevronDown from '../../assets/icons/chevron-down.svg'
import { Icon } from '../shared/Icon'
import { SearchField } from '../shared/SearchField'
import { errorMessage } from '../../api/request'
import { queries } from '../../api/queries'
import * as reviewsApi from '../../api/reviews'
import { useReviewMutation } from '../../api/queryClient'
import { can } from '../../review/permissions'

// Candidates per page, as the server returns them
const PAGE_SIZE = 10

type Props = {
  review: Review
}

// The text to search for, or null when it is too short
function searchTerm(text: string) {
  const term = text.trim()
  return term.length >= 2 ? term : null
}

export function ReviewMergeSearch({ review }: Props) {
  const searchId = useId()
  const [visibleCount, setVisibleCount] = useState(PAGE_SIZE)
  const [selectedIds, setSelectedIds] = useState<string[]>([])
  const [confirming, setConfirming] = useState(false)
  const [query, setQuery] = useState(review.reviewedTerm)
  // The perēklis's own term is searched at once
  const [submittedQuery, setSubmittedQuery] = useState(() => searchTerm(review.reviewedTerm))

  const candidates = useInfiniteQuery(queries.duplicates(review.id, submittedQuery))

  const merge = useReviewMutation(review.id, (sourceIds: string[]) => reviewsApi.mergeIntoReview(review.id, sourceIds))

  const canMerge = can(review, 'MERGE')
  const results = candidates.data?.pages.flatMap((page) => page.items)
  const visibleResults = results?.slice(0, visibleCount) ?? []
  // Not while the shown candidates reload in the background after a change
  const searching = candidates.isLoading || candidates.isFetchingNextPage

  function showLess() {
    setVisibleCount(PAGE_SIZE)
    const firstPageIds = visibleResults.slice(0, PAGE_SIZE).map((item) => item.id)
    setSelectedIds((ids) => ids.filter((id) => firstPageIds.includes(id)))
  }

  function showMore() {
    if (!results) return
    if (visibleCount + PAGE_SIZE > results.length && candidates.hasNextPage) void candidates.fetchNextPage()
    setVisibleCount((count) => count + PAGE_SIZE)
  }

  function clearResults() {
    setVisibleCount(PAGE_SIZE)
    setSubmittedQuery(null)
    setSelectedIds([])
    merge.reset()
  }

  function handleSearch(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const term = searchTerm(query)
    if (searching || term === null) return
    // Searching the same text again loads it again (for example, after an error)
    if (term === submittedQuery) void candidates.refetch()
    clearResults()
    setSubmittedQuery(term)
  }

  function handleMerge() {
    if (!canMerge) return
    // The candidates reload with the rest of the perēklis
    merge.mutate(selectedIds, {
      onSuccess: () => {
        setConfirming(false)
        setSelectedIds([])
        setVisibleCount(PAGE_SIZE)
      },
    })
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
        disabled={searching || merge.isPending}
        onChange={(value) => {
          setQuery(value)
          clearResults()
        }}
      />
    </form>
    {searching && !results && <p className="muted" role="status">Meklē perēkļus…</p>}
    {candidates.error && <p className="error" role="alert">{errorMessage(candidates.error)}</p>}
    {results?.length === 0 && <p className="muted">Atbilstoši perēkļi netika atrasti.</p>}
    {results && visibleResults.length > 0 && <div className="review-merge-results">
      <ul className="review-result-list">
        {visibleResults.map((item) => {
          const meanings = [...new Set(item.suggestedMeanings.map((meaning) => meaning.trim()).filter(Boolean))].slice(0, 3)
          return <li className="review-result" data-blocked={!item.canBeMergeSource} key={item.id}>
            <div className="review-result-row review-merge-columns">
              <label>
                <input type="checkbox" disabled={!canMerge || !item.canBeMergeSource || merge.isPending} checked={selectedIds.includes(item.id)}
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
      <button className="text-action" type="button" disabled={!canMerge || searching || selectedIds.length === 0}
        onClick={() => { merge.reset(); setConfirming(true) }}>
        Apvienot
      </button>
      {(candidates.hasNextPage || visibleCount < results.length) && <button className="text-action disclosure-toggle" data-direction="down" type="button" disabled={searching}
        onClick={showMore}>{searching ? 'Ielādē…' : 'Rādīt vairāk'} <Icon src={chevronDown} /></button>}
      {visibleResults.length > PAGE_SIZE && <button className="text-action disclosure-toggle" data-direction="up" type="button" disabled={searching}
        onClick={showLess}>Rādīt mazāk <Icon src={chevronDown} /></button>}
    </div>}
    {confirming && canMerge && <ConfirmationDialog
      title="Apvienot perēkļus"
      message={`Atlasīto perēkļu ieteikumi tiks pievienoti perēklim “${review.reviewedTerm}”. Atlasītie perēkļi, to atradumi un melnraksti tiks dzēsti.`}
      error={errorMessage(merge.error)}
      busy={merge.isPending}
      onConfirm={handleMerge}
      onCancel={() => setConfirming(false)}
    />}
  </>
}
