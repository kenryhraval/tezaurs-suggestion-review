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
const DEFAULT_FILTERS: QueueFilters = { status: 'NEW', typeFilter: null, sort: 'LEMMA_GROUP_SIZE', query: '', page: 0 }

export function MainPage() {
  const selectedReview = useRouteLoaderData<Review>('review')
  const location = useLocation()
  const navigation = useNavigation()

  const [queueFilters, setQueueFilters] = useState<QueueFilters>(DEFAULT_FILTERS)
  const [queue, setQueue] = useState<QueueResult>({ data: EMPTY_QUEUE, filters: null, error: '' })
  const [reloadCount, setReloadCount] = useState(0)

  const { status, typeFilter, sort, query, page } = queueFilters

  // Each response keeps the filter state that started its request.
  const loading = queue.filters !== queueFilters
  const { items, totalPages, totalItems } = queue.data

  useEffect(() => {
    const controller = new AbortController()
    const { status, typeFilter, sort, query, page } = queueFilters

    async function loadQueue() {
      try {
        const result = await reviewsApi.listReviews(status, query, page, PAGE_SIZE, sort, typeFilter === null ? [] : [typeFilter], controller.signal)
        if (controller.signal.aborted) return

        // Queue updates can leave the current page beyond the last page.
        if (result.totalPages > 0 && page >= result.totalPages) {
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
  }, [queueFilters, reloadCount])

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
    setReloadCount((current) => current + 1)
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
      <AppHeader reloadCount={reloadCount} query={query} onSearch={handleSearch} onHome={resetQueue} />

      {queue.error && <p className="error">{queue.error}</p>}

      <div className="layout">
        <SuggestionList
          items={items}
          status={status}
          typeFilter={typeFilter}
          sort={sort}
          selectedKey={selectedReview?.id ?? null}
          loading={loading}
          page={page}
          totalPages={totalPages}
          totalItems={totalItems}
          onFilterStatusChange={handleStatusFilterChange}
          onTypeFilterChange={handleTypeFilterChange}
          onSortChange={handleSortChange}
          onPageChange={handlePageChange}
        />

        {renderReviewContent()}
      </div>
    </main>
  )
}
