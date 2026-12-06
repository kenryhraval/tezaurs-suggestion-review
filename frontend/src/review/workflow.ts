import type { Review } from '../api/types'

export function getReviewWorkflow(review: Review, username: string | null) {
  const status = review.status
  const lockedForCurrentUser = review.editingLocked && review.assignee !== username
  const editable = status === 'IN_PROGRESS' && !lockedForCurrentUser
  const canDecide = status === 'IN_PROGRESS' && username !== null && review.assignee === username
  const intakeOnly = status === 'NEW' || status === 'GARBAGE' || status === 'READY_FOR_REVIEW'
  const showWork = !intakeOnly
  const checkingTezaurs = review.stage === 'CHECKING_TEZAURS'
  const drafting = review.stage === 'DRAFTING'
  const showDraft = showWork && drafting

  return {
    status,
    editable,
    canDecide,
    lockedForCurrentUser,
    tezaurs: {
      visible: showWork,
    },
    usage: {
      visible: showWork && !checkingTezaurs,
    },
    research: {
      visible: showDraft,
    },
    draft: {
      visible: showDraft,
      newEntry: review.type === 'ENTRY',
      complete: status === 'NEEDS_EXPERT' || status === 'COMPLETED',
    },
    completion: {
      visible: drafting && (review.availableStatusActions.includes('COMPLETED')
        || review.availableStatusActions.includes('NEEDS_EXPERT')),
    },
  }
}
