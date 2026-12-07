import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { getReviewHistory } from '../../api/reviews'
import type { Review, ReviewHistoryItem, ReviewHistoryPage } from '../../api/types'
import { reviewPath } from '../../review/links'
import { reviewStatusLabels, reviewTypeLabels } from '../../review/statuses'

const historyDate = new Intl.DateTimeFormat('lv-LV', { dateStyle: 'short', timeStyle: 'short' })
const submissionDate = new Intl.DateTimeFormat('lv-LV', { dateStyle: 'short' })
const historyActions = new Intl.ListFormat('lv-LV')

function describeChanges(item: ReviewHistoryItem) {
  if (item.newTitle !== null) {
    return `pārdēvēja perēkli no “${item.previousTitle}” uz “${item.newTitle}”`
  }

  if (item.suggestionChange) {
    const { action, submittedTerm, submittedAt, relatedReviewPublicId, relatedReviewTerm, senseGloss } = item.suggestionChange
    const term = submittedTerm ? ` “${submittedTerm}”` : ''
    const date = submittedAt ? ` (iesniegts ${submissionDate.format(new Date(submittedAt))})` : ''

    if (action === 'MERGED') {
      return `pievienoja ieteikumu${term}${date}`
    }

    const related = relatedReviewPublicId
      ? <Link to={reviewPath(relatedReviewPublicId)}>“{relatedReviewTerm}”</Link>
      : <>“{relatedReviewTerm}”</>

    switch (action) {
      case 'DETACHED': return <>atdalīja ieteikumu{term}{date} uz {related}</>
      case 'CREATED_FROM_DETACH': return <>izveidoja no ieteikuma{term}{date}, kas atdalīts no {related}</>
      case 'SENSE_DETACHED': return <>atdalīja nozīmi “{senseGloss}” uz {related}</>
      case 'CREATED_FROM_SENSE': return <>izveidoja no nozīmes “{senseGloss}”, kas atdalīta no {related}</>
    }
  }

  if (item.newStatus === 'GARBAGE' && item.previousStatus !== 'GARBAGE') {
    const clearedWork = item.previousType !== item.newType || item.previousStage !== item.newStage
    return clearedWork
      ? 'pārvietoja uz atkritumiem un dzēsa saglabāto darbu'
      : 'pārvietoja uz atkritumiem'
  }

  const changes = []
  const assigneeChanged = item.newAssignee !== item.previousAssignee
  const tookReview = assigneeChanged && item.newAssignee === item.changedBy
  const releasedReview = assigneeChanged && item.newAssignee === null && item.newStatus === 'READY_FOR_REVIEW'

  if (item.newStatus !== item.previousStatus
    && !(tookReview && item.newStatus === 'IN_PROGRESS') && !releasedReview) {
    changes.push(`mainīja stāvokli uz “${reviewStatusLabels[item.newStatus]}”`)
  }
  if (item.newStage !== item.previousStage) {
    const stage = item.newStage === 'CHECKING_TEZAURS' ? 'Pārbaude Tēzaurā'
      : item.newStage === 'CHECKING_USAGE' ? 'Lietojuma pārbaude'
      : 'Melnraksta sagatavošana'
    changes.push(`mainīja stadiju uz “${stage}”`)
  }
  if (item.newType !== item.previousType) {
    changes.push(`mainīja veidu uz “${reviewTypeLabels[item.newType]}”`)
  }
  if (assigneeChanged) {
    if (tookReview) {
      changes.push('paņēma apstrādē')
    } else if (releasedReview) {
      changes.push('atteicās no apstrādes')
    } else if (item.newAssignee === null) {
      changes.push('noņēma piesaisti redaktoram')
    } else {
      changes.push(`uzdeva apstrādi lietotājam “${item.newAssignee}”`)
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

  function showLatest() {
    const latest = history.items[0]
    if (!latest) return

    setError('')
    setHistory({ items: [latest], nextBefore: latest.id })
  }

  if (!pageRequest && !error && history.items.length === 0) return null

  return <section className="review-history" aria-label="Apstrādes vēsture">
    {history.items.length > 0 && (
      <ol className="review-history-list">
        {history.items.map((item) => (
          <li key={item.id}>
            <time dateTime={item.changedAt}>{historyDate.format(new Date(item.changedAt))}</time>
            {' '}{item.changedBy} {describeChanges(item)}.
          </li>
        ))}
      </ol>
    )}
    {pageRequest && <p className="muted" role="status">Ielādē vēsturi…</p>}
    {error && <p className="error" role="alert">{error}</p>}
    {!pageRequest && history.nextBefore !== null && (
      <button className="text-action disclosure-toggle" data-direction="down" type="button" onClick={loadMore}>
        Rādīt vēl
      </button>
    )}
    {!pageRequest && history.items.length > 1 && (
      <button className="text-action disclosure-toggle" data-direction="up" type="button" onClick={showLatest}>
        Rādīt mazāk
      </button>
    )}
  </section>
}

export function ReviewHistory({ review, revision }: { review: Review, revision: number }) {
  const { id, status, stage, type, assignee } = review

  return <ReviewHistoryEntries key={JSON.stringify([id, status, stage, type, assignee, revision])} reviewId={id} />
}
