import { useCallback, useEffect, useState } from 'react'
import { Navigate, Outlet, useLocation, useRouteLoaderData, useNavigation } from 'react-router'
import * as reviewsApi from '../api/reviews'
import type { ReviewPageContext } from './ReviewPage'
import { ReviewLoading } from '../components/review/ReviewLoading'
import { SuggestionList } from '../components/review/SuggestionList'
import { AppHeader } from '../components/layout/AppHeader'
import type { ReviewType, Review, ReviewPageResponse, ReviewSort, ReviewStatus } from '../api/types'
import { reviewPath } from '../review/links'

const PAGE_SIZE = 20

type QueueFilters = {
  status: ReviewStatus | null
  typeFilter: ReviewType | null
  assignee: string | null
  sort: ReviewSort
  query: string
  page: number
}

type QueueResult = {
  data: ReviewPageResponse
  filters: QueueFilters | null
  error: string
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
  const [queue, setQueue] = useState<QueueResult>({ data: EMPTY_QUEUE, filters: null, error: '' })
  const [queueRefreshVersion, setQueueRefreshVersion] = useState(0)
  const [assignees, setAssignees] = useState<string[]>([])
  const [assigneesError, setAssigneesError] = useState('')

  const { status, typeFilter, assignee, sort, query, page } = queueFilters

  // Each response keeps the filter state that started its request.
  const loading = queue.filters !== queueFilters
  const { items, totalPages, totalItems } = queue.data

  useEffect(() => {
    const controller = new AbortController()
    async function loadQueue() {
      try {
        const result = await reviewsApi.listReviews({ ...queueFilters, size: PAGE_SIZE }, controller.signal)
        if (controller.signal.aborted) return

        // Queue updates can leave the current page beyond the last page.
        if (result.totalPages > 0 && queueFilters.page >= result.totalPages) {
          setQueueFilters({ ...queueFilters, page: result.totalPages - 1 })
          return
        }

        setQueue({ data: result, filters: queueFilters, error: '' })
      } catch (cause) {
        if (!controller.signal.aborted) {
          setQueue({
            data: EMPTY_QUEUE,
            filters: queueFilters,
            error: cause instanceof Error ? cause.message : 'Neizdevās ielādēt ieteikumus.',
          })
        }
      }
    }

    loadQueue()
    return () => controller.abort()
  }, [queueFilters, queueRefreshVersion])

  useEffect(() => {
    const controller = new AbortController()

    async function loadAssignees() {
      try {
        const users = await reviewsApi.listAssignees(controller.signal)
        if (controller.signal.aborted) return

        setAssignees(users)
        setAssigneesError('')
        setQueueFilters((current) => current.assignee !== null && !users.includes(current.assignee)
          ? { ...current, assignee: null, page: 0 }
          : current)
      } catch {
        if (!controller.signal.aborted) setAssigneesError('Neizdevās ielādēt valodniekus.')
      }
    }

    void loadAssignees()
    return () => controller.abort()
  }, [queueRefreshVersion])

  function handleStatusFilterChange(status: ReviewStatus | null) {
    setQueueFilters((current) => {
      let sort = current.sort

      if (status === 'NEW' && sort === 'MOST_SUGGESTIONS') {
        sort = DEFAULT_FILTERS.sort
      }

      return { ...current, status, sort, page: 0 }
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

  function reloadQueue() {
    setQueueRefreshVersion((version) => version + 1)
  }

  function renderReviewContent() {
    if (navigation.state === 'loading') {
      return <ReviewLoading />
    }

    if (location.pathname !== '/') {
      const context: ReviewPageContext = {
        onReviewUpdated: reloadQueue,
      }
      return <Outlet context={context} />
    }

    if (loading || queue.error) {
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
      <AppHeader queueRefreshVersion={queueRefreshVersion} query={query} onSearch={handleSearch} onHome={resetQueue} />

      {queue.error && <p className="error">{queue.error}</p>}

      <div className="layout">
        <SuggestionList
          items={items}
          status={status}
          typeFilter={typeFilter}
          assignee={assignee}
          assignees={assignees}
          assigneesError={assigneesError}
          sort={sort}
          selectedKey={selectedReview?.id ?? null}
          loading={loading}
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
