import { reviewTypeLabels, reviewStatusLabels } from '../../review/statuses'
import chevronDown from '../../assets/icons/chevron-down.svg'
import { Icon } from '../shared/Icon'
import type { ReviewType, ReviewListItem, ReviewSort, ReviewStatus } from '../../api/types'
import { reviewPath } from '../../review/links'
import { Link } from 'react-router'
import { Pagination } from '../shared/Pagination'

const statuses: ReviewStatus[] = [
  'NEW',
  'READY_FOR_REVIEW',
  'IN_PROGRESS',
  'INVENTED',
  'ALREADY_EXISTS',
  'INSUFFICIENT_DATA',
  'NEEDS_EXPERT',
  'COMPLETED',
  'GARBAGE',
]
const reviewTypes: ReviewType[] = ['UNKNOWN', 'ENTRY', 'SENSE']

type Props = {
  items: ReviewListItem[]
  status: ReviewStatus | null
  typeFilter: ReviewType | null
  assignee: string | null
  assignees: string[]
  assigneesError: string
  sort: ReviewSort
  selectedKey: string | null
  loading: boolean
  page: number
  totalPages: number
  totalItems: number
  onFilterStatusChange: (status: ReviewStatus | null) => void
  onTypeFilterChange: (type: ReviewType | null) => void
  onAssigneeChange: (assignee: string | null) => void
  onSortChange: (sort: ReviewSort) => void
  onPageChange: (page: number) => void
}

export function SuggestionList({
  items,
  status,
  typeFilter,
  assignee,
  assignees,
  assigneesError,
  sort,
  selectedKey,
  loading,
  page,
  totalPages,
  totalItems,
  onFilterStatusChange,
  onTypeFilterChange,
  onAssigneeChange,
  onSortChange,
  onPageChange,
}: Props) {
  return (
    <aside aria-label="Ieteikumu saraksts">
      <details className="suggestion-filter-panel">
        <summary className="suggestion-count disclosure-toggle">
          <span role="status">{loading ? 'Ielādē...' : `${totalItems} atbilstoši ieraksti`}</span>
          <span> ({status === null ? 'Visi' : reviewStatusLabels[status]}{assignee && ` · ${assignee}`})</span> <Icon src={chevronDown} />
        </summary>
        <div className="suggestion-filters">
          <select
            className="custom-select custom-select-sm"
            aria-label="Stāvoklis"
            onChange={(event) => onFilterStatusChange(event.target.value === '' ? null : event.target.value as ReviewStatus)}
            value={status ?? ''}
          >
            <option value="">Visi</option>
            {statuses.map((value) => (
              <option key={value} value={value}>{reviewStatusLabels[value]}</option>
            ))}
          </select>
          <select
            className="custom-select custom-select-sm"
            aria-label="Kārtot"
            onChange={(event) => onSortChange(event.target.value as ReviewSort)}
            value={sort}
          >
            <option value="NEWEST">Jaunākie</option>
            <option value="OLDEST">Vecākie</option>
            <option value="LEMMA_GROUP_SIZE">Biežākās lemmas</option>
            {status !== 'NEW' && (
              <option value="MOST_SUGGESTIONS">Vairāk ieteikumu</option>
            )}
          </select>
          <select
            className="custom-select custom-select-sm"
            aria-label="Perēkļa veids"
            onChange={(event) => onTypeFilterChange(event.target.value === '' ? null : event.target.value as ReviewType)}
            value={typeFilter ?? ''}
          >
            <option value="">Visi veidi</option>
            {reviewTypes.map((type) => (
              <option key={type} value={type}>{type === 'UNKNOWN' ? 'Nezināms veids' : reviewTypeLabels[type]}</option>
            ))}
          </select>
          <select
            className="custom-select custom-select-sm"
            aria-label="Valodnieks"
            onChange={(event) => onAssigneeChange(event.target.value || null)}
            value={assignee ?? ''}
            disabled={assignees.length === 0}
          >
            <option value="">Visi valodnieki</option>
            {assignees.map((username) => (
              <option key={username} value={username}>{username}</option>
            ))}
          </select>
          {assigneesError && <p className="error" role="alert">{assigneesError}</p>}
        </div>
      </details>

      <section
        className="suggestion-group"
        aria-label={status === null ? 'Visi' : reviewStatusLabels[status]}
        aria-busy={loading}
      >
        {!loading && items.length === 0 && <p className="empty-group">Nav ieteikumu.</p>}

        {items.length > 0 && (
          <ul className="suggestion-list" inert={loading}>
            {items.map((item) => (
              <li key={item.id}>
                <Link
                  className={item.id === selectedKey ? 'suggestion-select selected' : 'suggestion-select'}
                  aria-current={item.id === selectedKey ? 'page' : undefined}
                  to={reviewPath(item.publicId)}
                >
                  <span>{item.reviewedTerm}</span>
                  {status === null ? <small>{reviewStatusLabels[item.status]}</small> : item.status !== 'NEW' && (
                    <small>
                      {item.sourceCount}{' '}
                      {item.sourceCount === 1 ? 'ieteikums' : 'ieteikumi'}
                    </small>
                  )}
                </Link>
              </li>
            ))}
          </ul>
        )}
      </section>

      <Pagination
        page={page}
        totalPages={totalPages}
        disabled={loading}
        label="Ieteikumu saraksta lapošana"
        onPageChange={onPageChange}
      />
    </aside>
  )
}
