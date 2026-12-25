import { LinkIcon } from '../shared/LinkIcon'

type Props = {
  label: string | null
  sourceUrl: string | null
  corpusLabel?: string | null
}

export function UsageSourceLink({ label, sourceUrl, corpusLabel }: Props) {
  const sourceText = label ?? sourceUrl

  if (!sourceText && !corpusLabel) return null

  return <small className="usage-source">
    {' — '}
    {corpusLabel && <span>{corpusLabel}{sourceText && ': '}</span>}
    {sourceText && (sourceUrl
      ? <a href={sourceUrl} target="_blank" rel="noreferrer">{sourceText}</a>
      : <span>{sourceText}</span>)}
  </small>
}

export function CorpusExampleLink({ url }: { url: string }) {
  return <a
    className="icon-button"
    href={url}
    target="_blank"
    rel="noreferrer"
    title="Atvērt piemēru korpusā"
    aria-label="Atvērt piemēru korpusā"
  >
    <LinkIcon />
  </a>
}
