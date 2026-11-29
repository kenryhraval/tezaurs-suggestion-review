type Props = {
  src: string
  large?: boolean
}

export function Icon({ src, large = false }: Props) {
  return (
    <span
      className={large ? 'svg-icon svg-icon-large' : 'svg-icon'}
      style={{ maskImage: `url("${src}")` }}
      aria-hidden="true"
    />
  )
}
