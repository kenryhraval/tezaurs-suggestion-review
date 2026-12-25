import { QueryClient, useMutation, useQueryClient } from '@tanstack/react-query'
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

// Every change to a perēklis: runs the request, then marks the perēklis's data and the queue
// (list, assignees, counts) stale, so whatever is shown reloads. The mutation stays pending until
// that reload finishes, so the saved data is already shown when it ends.
export function useReviewMutation<TVariables = void, TResult = unknown>(
  reviewId: string, mutationFn: (variables: TVariables) => Promise<TResult>,
) {
  const client = useQueryClient()
  return useMutation({
    mutationFn,
    onSuccess: () => Promise.all([
      client.invalidateQueries({ queryKey: reviewKey(reviewId) }),
      client.invalidateQueries({ queryKey: queueKey }),
    ]),
  })
}
