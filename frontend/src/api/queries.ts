import { infiniteQueryOptions, queryOptions, skipToken } from '@tanstack/react-query'
import * as corporaApi from './corpora'
import * as entriesApi from './entries'
import * as examplesApi from './examples'
import * as modelsApi from './models'
import * as reviewsApi from './reviews'
import * as sensesApi from './senses'
import * as suggestionsApi from './suggestions'
import * as tezaursApi from './tezaurs'
import type { Review, SlicePage } from './types'

// Every kind of loaded data: its cache key and how to load it, defined once.
// Everything the request uses is part of the key. A null input means there is nothing to load yet (skipToken).
// Everything belonging to one perēklis starts with ['review', id] and the queue data with ['queue'],
// so either can be marked stale at once (useReviewMutation).

export const queueKey = ['queue'] as const
export const reviewKey = (reviewId: string) => ['review', reviewId] as const

// "Show more" lists: the next page number while the server reports more
function nextPage(lastPage: SlicePage<unknown>, pages: unknown[]) {
  return lastPage.hasNext ? pages.length : undefined
}

export const queries = {
  // ---- Queue ----
  queue: (request: reviewsApi.ReviewQueueRequest) => queryOptions({
    queryKey: [...queueKey, 'list', request],
    queryFn: ({ signal }) => reviewsApi.listReviews(request, signal),
  }),
  assignees: queryOptions({
    queryKey: [...queueKey, 'assignees'],
    queryFn: ({ signal }) => reviewsApi.listAssignees(signal),
  }),
  suggestionCounts: queryOptions({
    queryKey: [...queueKey, 'suggestion-counts'],
    queryFn: ({ signal }) => suggestionsApi.getSuggestionCounts(signal),
  }),

  // ---- One perēklis ----
  review: (review: Review) => queryOptions({
    queryKey: reviewKey(review.id),
    queryFn: ({ signal }) => reviewsApi.getReviewByPublicId(review.publicId, signal),
  }),
  history: (reviewId: string) => infiniteQueryOptions({
    queryKey: [...reviewKey(reviewId), 'history'],
    queryFn: ({ pageParam, signal }) => reviewsApi.getReviewHistory(reviewId, pageParam, signal),
    initialPageParam: 0,
    getNextPageParam: nextPage,
  }),
  duplicates: (reviewId: string, query: string | null) => infiniteQueryOptions({
    queryKey: [...reviewKey(reviewId), 'duplicates', query],
    queryFn: query === null ? skipToken
      : ({ pageParam, signal }) => reviewsApi.getDuplicateReviewCandidates(query, reviewId, pageParam, signal),
    initialPageParam: 0,
    getNextPageParam: nextPage,
  }),
  senses: (reviewId: string) => queryOptions({
    queryKey: [...reviewKey(reviewId), 'senses'],
    queryFn: ({ signal }) => sensesApi.listSenses(reviewId, signal),
  }),
  entryDraft: (reviewId: string) => queryOptions({
    queryKey: [...reviewKey(reviewId), 'entry'],
    queryFn: ({ signal }) => entriesApi.getEntry(reviewId, signal),
  }),

  // ---- Examples of one perēklis ----
  exampleCountsBySense: (reviewId: string) => queryOptions({
    queryKey: [...reviewKey(reviewId), 'examples', 'counts-by-sense'],
    queryFn: ({ signal }) => sensesApi.getExampleCountsBySense(reviewId, signal),
  }),
  exampleCountsBySource: (reviewId: string, query: string | null) => queryOptions({
    queryKey: [...reviewKey(reviewId), 'examples', 'counts-by-source', query],
    queryFn: query === null ? skipToken : ({ signal }) => examplesApi.getExampleCountsBySource(reviewId, query, signal),
  }),
  // Without a sense: the examples not assigned to any sense
  senseExamples: (reviewId: string, senseId: string | null, approvedOnly: boolean, page: number, size: number) =>
    queryOptions({
      queryKey: [...reviewKey(reviewId), 'examples', 'by-sense', senseId, approvedOnly, page, size],
      queryFn: ({ signal }) => senseId
        ? sensesApi.getSenseExamplesPage(reviewId, senseId, page, size, approvedOnly, signal)
        : examplesApi.getExamplesPage(reviewId, page, size, { unassigned: true }, signal),
    }),
  // Without a corpus: the examples from other sources
  sourceExamples: (reviewId: string, corpusId: string | null, query: string, page: number, size: number) =>
    queryOptions({
      queryKey: [...reviewKey(reviewId), 'examples', 'by-source', corpusId, query, page, size],
      queryFn: ({ signal }) => examplesApi.getExamplesPage(reviewId, page, size, {
        corpus: corpusId ?? undefined,
        source: corpusId === null ? 'EXTERNAL' : undefined,
        query,
      }, signal),
    }),
  // Part of the perēklis: the results show which examples are already saved
  corpusExamples: (reviewId: string, corpusId: string | null, query: string, includeWordForms: boolean, page: number) =>
    queryOptions({
      queryKey: [...reviewKey(reviewId), 'examples', 'corpus-search', corpusId, query, includeWordForms, page],
      queryFn: corpusId === null || query === '' ? skipToken
        : ({ signal }) => examplesApi.searchCorpus(reviewId, query, corpusId, page, includeWordForms, signal),
    }),

  // ---- Shared by all perēkļi ----
  corpusCounts: (search: { query: string, includeWordForms: boolean } | null) => queryOptions({
    queryKey: ['corpus', 'counts', search],
    queryFn: search === null ? skipToken
      : ({ signal }) => corporaApi.getCorpusCounts(search.query, search.includeWordForms, signal),
  }),
  tezaursEntry: (entryId: number | null) => queryOptions({
    queryKey: ['tezaurs', 'entry', entryId],
    queryFn: entryId === null ? skipToken : ({ signal }) => tezaursApi.getEntry(entryId, signal),
  }),
  tezaursSearch: (term: string | null) => queryOptions({
    queryKey: ['tezaurs', 'search', term],
    queryFn: term === null ? skipToken : ({ signal }) => tezaursApi.searchEntries(term, signal),
  }),
  formOptions: queryOptions({
    queryKey: ['tezaurs', 'form-options'],
    queryFn: ({ signal }) => tezaursApi.getFormOptions(signal),
  }),
  clusteringModels: queryOptions({
    queryKey: ['models', 'cluster'],
    queryFn: ({ signal }) => modelsApi.getClusteringModels(signal),
  }),
  definitionModels: queryOptions({
    queryKey: ['models', 'define'],
    queryFn: ({ signal }) => modelsApi.getDefinitionModels(signal),
  }),
}
