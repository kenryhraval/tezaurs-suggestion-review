import { QueryClient, useQueryClient } from '@tanstack/react-query'
import { queueKey, reviewKey } from './queries'

// Loaded server data is cached by key (queries.ts). After a change, the affected keys are marked stale
// (invalidated) and every component that shows that data loads it again.
export const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      // Show a failed request at once instead of retrying it silently
      retry: false,
      refetchOnWindowFocus: false,
    },
  },
})

// After any change to a perēklis: its data and the queue (list, assignees, counts) are reloaded.
export function useRefreshReview(reviewId: string) {
  const client = useQueryClient()
  return async () => {
    await Promise.all([
      client.invalidateQueries({ queryKey: reviewKey(reviewId) }),
      client.invalidateQueries({ queryKey: queueKey }),
    ])
  }
}
