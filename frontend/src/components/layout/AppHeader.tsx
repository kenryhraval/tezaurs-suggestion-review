import { useState, type MouseEvent } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import { queries } from '../../api/queries'
import headerImage from '../../assets/tip-header.svg'
import { HeaderSearch } from './HeaderSearch'

type Props = {
  query: string
  onSearch: (query: string) => void
  onHome: () => void
}

export function AppHeader({ query, onSearch, onHome }: Props) {
  const [searchVersion, setSearchVersion] = useState(0)

  // The counts are only informative; the header works without them.
  const { data: counts } = useQuery(queries.suggestionCounts)

  function handleHomeClick(event: MouseEvent<HTMLAnchorElement>) {
    if (event.button !== 0 || event.ctrlKey || event.metaKey || event.shiftKey || event.altKey) {
      return
    }
    onHome()
    setSearchVersion((version) => version + 1)
  }

  return <header className="app-header">
    <Link className="app-brand" to="/" onClick={handleHomeClick} aria-label="TIP sākumlapa">
      <img src={headerImage} width="290" height="55" alt="TIP" />
    </Link>
    <HeaderSearch key={searchVersion} query={query} onSearch={onSearch} />
    <div className="app-header-info">
      <h1>Tēzaura ieteikumu perēklis</h1>
      {counts && <>
        <p>{counts.suggestions.toLocaleString('lv-LV')} ieteikumi</p>
        <p>{counts.reviews.toLocaleString('lv-LV')} perēkļi</p>
      </>}
    </div>
  </header>
}
