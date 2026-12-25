import { useState, type ReactNode } from 'react'
import chevronDown from '../../assets/icons/chevron-down.svg'
import { Icon } from '../shared/Icon'

type Props = {
  className: string
  title: string
  children: ReactNode
  // Kept outside the collapsible part, so a dialog still opens when the section is collapsed.
  dialogs?: ReactNode
}

// One numbered, collapsible step of the review page.
export function ReviewSection({ className, title, children, dialogs }: Props) {
  const [expanded, setExpanded] = useState(true)

  return <section className={`review-section ${className}${expanded ? ' is-open' : ''}`}>
    <details open={expanded} onToggle={(event) => setExpanded(event.currentTarget.open)}>
      <summary className="section-title">{title} <Icon src={chevronDown} /></summary>
      {children}
    </details>
    {dialogs}
  </section>
}
