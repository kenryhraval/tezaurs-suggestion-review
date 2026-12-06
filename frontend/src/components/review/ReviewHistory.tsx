import { useEffect, useState } from 'react'
import { getReviewHistory } from '../../api/reviews'
import type { Review, ReviewHistoryItem, ReviewHistoryPage } from '../../api/types'
import { reviewStatusLabels, reviewTypeLabels } from '../../review/statuses'

const historyDate = new Intl.DateTimeFormat('lv-LV', { dateStyle: 'short', timeStyle: 'short' })
const submissionDate = new Intl.DateTimeFormat('lv-LV', { dateStyle: 'short' })
const historyActions = new Intl.ListFormat('lv-LV')

function describeChanges(item: ReviewHistoryItem) {
  if (item.mergedSuggestion) {
    const { submittedTerm, submittedAt } = item.mergedSuggestion
    const term = submittedTerm ? ` “${submittedTerm}”` : ''
    const date = submittedAt ? ` (iesniegts ${submissionDate.format(new Date(submittedAt))})` : ''
    return `apvienojot pievienoja ieteikumu${term}${date}`
  }

  const changes = []
  if (item.newStatus !== item.previousStatus) {
    changes.push(`mainīja perēkļa stāvokli uz “${reviewStatusLabels[item.newStatus]}”`)
  }
  if (item.newStage !== item.previousStage) {
    const stage = item.newStage === 'CHECKING_TEZAURS' ? 'Pārbaude Tēzaurā'
      : item.newStage === 'CHECKING_USAGE' ? 'Lietojuma pārbaude'
      : 'Melnraksta sagatavošana'
    changes.push(`mainīja apstrādes stadiju uz “${stage}”`)
  }
  if (item.newType !== item.previousType) {
    changes.push(`mainīja perēkļa veidu uz “${reviewTypeLabels[item.newType]}”`)
  }
  if (item.newAssignee !== item.previousAssignee) {
    if (item.newAssignee === item.changedBy) {
      changes.push('paņēma perēkli apstrādē')
    } else if (item.newAssignee === null && item.newStatus === 'READY_FOR_REVIEW') {
      changes.push('atteicās no perēkļa apstrādes')
    } else if (item.newAssignee === null) {
      changes.push('noņēma perēkļa piesaisti redaktoram')
    } else {
      changes.push(`uzdeva perēkļa apstrādi lietotājam “${item.newAssignee}”`)
    }
  }
  return historyActions.format(changes)
}

function ReviewHistoryEntries({ reviewId }: { reviewId: string }) {
  const [history, setHistory] = useState<ReviewHistoryPage>({ items: [], nextBefore: null })
  const [pageRequest, setPageRequest] = useState<{ before: number | null } | null>({ before: null })
  const [error, setError] = useState('')

  useEffect(() => {
    if (!pageRequest) return
    const controller = new AbortController()

    getReviewHistory(reviewId, pageRequest.before, controller.signal).then((page) => {
      if (controller.signal.aborted) return
      setHistory((previous) => ({
        items: [...previous.items, ...page.items],
        nextBefore: page.nextBefore,
      }))
      setPageRequest(null)
    }).catch((cause) => {
      if (controller.signal.aborted) return
      setError(cause instanceof Error ? cause.message : 'Neizdevās ielādēt vēsturi.')
      setPageRequest(null)
    })

    return () => controller.abort()
  }, [reviewId, pageRequest])

  function loadMore() {
    setError('')
    setPageRequest({ before: history.nextBefore })
  }

  return <>
    {history.items.length > 0 && (
      <ol className="review-history-list">
        {history.items.map((item) => (
          <li key={item.id}>
            <time className="muted" dateTime={item.changedAt}>{historyDate.format(new Date(item.changedAt))}</time>
            <div><strong>{item.changedBy}</strong> {describeChanges(item)}.</div>
          </li>
        ))}
      </ol>
    )}
    {pageRequest && <p className="muted" role="status">Ielādē vēsturi…</p>}
    {error && <p className="error" role="alert">{error}</p>}
    {!pageRequest && history.nextBefore !== null && (
      <button className="btn btn-sm btn-outline-secondary" type="button" onClick={loadMore}>
        Rādīt vēl
      </button>
    )}
    {!pageRequest && !error && history.items.length === 0 && <p className="muted">Šajā rīkā vēl nav reģistrētu izmaiņu.</p>}
  </>
}

export function ReviewHistory({ review, revision }: { review: Review, revision: number }) {
  const [expanded, setExpanded] = useState(false)
  const { id, status, stage, type, assignee } = review

  return <details className="review-history" onToggle={(event) => setExpanded(event.currentTarget.open)}>
    <summary>Apstrādes vēsture</summary>
    {expanded && <ReviewHistoryEntries key={JSON.stringify([id, status, stage, type, assignee, revision])} reviewId={id} />}
  </details>
}
