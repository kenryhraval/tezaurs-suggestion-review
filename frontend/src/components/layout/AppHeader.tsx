import { useEffect, useState, type MouseEvent } from 'react'
import { Link } from 'react-router'
import * as suggestionsApi from '../../api/suggestions'
import headerImage from '../../assets/tip-header.svg'
import { HeaderSearch } from './HeaderSearch'

type Props = {
  queueVersion: number
  query: string
  onSearch: (query: string) => void
  onHome: () => void
}

export function AppHeader({ queueVersion, query, onSearch, onHome }: Props) {
  const [searchVersion, setSearchVersion] = useState(0)
  const [counts, setCounts] = useState<{ suggestions: number; reviews: number } | null>(null)

  useEffect(() => {
    const controller = new AbortController()

    async function loadSuggestionCounts() {
      try {
        const result = await suggestionsApi.getSuggestionCounts(controller.signal)
        if (!controller.signal.aborted) {
          setCounts(result)
        }
      } catch {
        // The counts are only informative; the header works without them.
      }
    }

    void loadSuggestionCounts()
    return () => controller.abort()
  }, [queueVersion])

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
