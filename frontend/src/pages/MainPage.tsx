import { useCallback, useState } from 'react'
import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { Navigate, Outlet, useLocation, useRouteLoaderData, useNavigation } from 'react-router'
import { ReviewLoading } from '../components/review/ReviewLoading'
import { SuggestionList } from '../components/review/SuggestionList'
import { AppHeader } from '../components/layout/AppHeader'
import type { ReviewType, Review, ReviewPageResponse, ReviewSort, ReviewStatus } from '../api/types'
import { queries } from '../api/queries'
import { reviewPath } from '../review/links'
import { errorMessage } from '../api/request'

const PAGE_SIZE = 20

type QueueFilters = {
  status: ReviewStatus | null
  typeFilter: ReviewType | null
  assignee: string | null
  sort: ReviewSort
  query: string
  page: number
}

const EMPTY_QUEUE: ReviewPageResponse = { items: [], page: 0, totalPages: 0, totalItems: 0 }
const DEFAULT_FILTERS: QueueFilters = {
  status: 'NEW', typeFilter: null, assignee: null, sort: 'LEMMA_GROUP_SIZE', query: '', page: 0,
}

export function MainPage() {
  const selectedReview = useRouteLoaderData<Review>('review')
  const location = useLocation()
  const navigation = useNavigation()
  const [queueFilters, setQueueFilters] = useState<QueueFilters>(DEFAULT_FILTERS)

  const queue = useQuery({
    ...queries.queue({ ...queueFilters, size: PAGE_SIZE }),
    // Keep showing the previous list while the next filters load
    placeholderData: keepPreviousData,
  })
  const assigneesQuery = useQuery(queries.assignees)

  const { status, typeFilter, assignee, sort, query, page } = queueFilters
  const loading = queue.isLoading || queue.isPlaceholderData
  const { items, totalPages, totalItems } = queue.data ?? EMPTY_QUEUE
  const assignees = assigneesQuery.data ?? []

  // The loaded data can make the filters outdated; they are corrected while rendering, before the next request.
  // Queue updates can leave the current page beyond the last page.
  if (!queue.isPlaceholderData && totalPages > 0 && page >= totalPages) {
    setQueueFilters({ ...queueFilters, page: totalPages - 1 })
  }
  // A selected assignee who no longer has reviews is dropped from the filter.
  if (assignee !== null && assigneesQuery.data && !assigneesQuery.data.includes(assignee)) {
    setQueueFilters({ ...queueFilters, assignee: null, page: 0 })
  }

  function handleStatusFilterChange(status: ReviewStatus | null) {
    setQueueFilters((current) => {
      return { ...current, status, page: 0 }
    })
  }

  function handleSortChange(sort: ReviewSort) {
    setQueueFilters((current) => ({ ...current, sort, page: 0 }))
  }

  function handleTypeFilterChange(typeFilter: ReviewType | null) {
    setQueueFilters((current) => ({ ...current, typeFilter, page: 0 }))
  }

  function handleAssigneeChange(assignee: string | null) {
    setQueueFilters((current) => ({ ...current, assignee, page: 0 }))
  }

  function handlePageChange(page: number) {
    setQueueFilters((current) => ({ ...current, page }))
  }

  const handleSearch = useCallback((searchText: string) => {
    setQueueFilters((current) => ({ ...current, query: searchText, page: 0 }))
  }, [])

  function resetQueue() {
    setQueueFilters(DEFAULT_FILTERS)
  }

  function renderReviewContent() {
    if (navigation.state === 'loading') {
      return <ReviewLoading />
    }

    if (location.pathname !== '/') {
      return <Outlet />
    }

    if (loading || errorMessage(queue.error)) {
      return null
    }

    const firstItem = items[0]

    if (firstItem) {
      return <Navigate to={reviewPath(firstItem.publicId)} replace />
    }

    return <section className="details"><p>Atlasē nav ieteikumu.</p></section>
  }

  return (
    <main className="app-shell">
      <AppHeader query={query} onSearch={handleSearch} onHome={resetQueue} />

      {queue.error && <p className="error" role="alert">{errorMessage(queue.error)}</p>}

      <div className="layout">
        <SuggestionList
          items={items}
          loading={loading}
          selectedKey={selectedReview?.id ?? null}
          status={status}
          typeFilter={typeFilter}
          assignee={assignee}
          assignees={assignees}
          assigneesError={errorMessage(assigneesQuery.error)}
          sort={sort}
          page={page}
          totalPages={totalPages}
          totalItems={totalItems}
          onFilterStatusChange={handleStatusFilterChange}
          onTypeFilterChange={handleTypeFilterChange}
          onAssigneeChange={handleAssigneeChange}
          onSortChange={handleSortChange}
          onPageChange={handlePageChange}
        />

        {renderReviewContent()}
      </div>
    </main>
  )
}
