import { useState } from 'react'
import type { CitedSource, DocumentSource, WebSource } from '../api/types'
import { IconFile, IconLink } from './icons'

function parseHttp(url: string): URL | null {
  try {
    const u = new URL(url)
    return u.protocol === 'http:' || u.protocol === 'https:' ? u : null
  } catch {
    return null
  }
}

// Clique (não hover) abre o card inline: sem popup flutuante, nada some ao mover o mouse, funciona no touch.
export default function MessageSources({ sources }: { sources: CitedSource[] }) {
  const [openId, setOpenId] = useState<string | null>(null)
  const docs = sources.filter((s): s is DocumentSource => s.type !== 'web')
  const webs = sources.filter((s): s is WebSource => s.type === 'web' && parseHttp(s.url) !== null)
  const total = docs.length + webs.length
  if (total === 0) return null
  const open = docs.find((source) => source.sourceId === openId)

  return (
    <div className="message-sources">
      <span className="message-sources__label">Fontes · {total}</span>
      <div className="message-sources__chips">
        {docs.map((source) => (
          <button
            key={source.sourceId}
            type="button"
            className={`source-chip${source.sourceId === openId ? ' source-chip--active' : ''}`}
            aria-expanded={source.sourceId === openId}
            title={source.name}
            onClick={() => setOpenId(source.sourceId === openId ? null : source.sourceId)}
          >
            <IconFile size={12} />
            <span className="source-chip__name">{source.name}</span>
          </button>
        ))}
        {webs.map((source) => (
          <a
            key={source.url}
            className="source-chip source-chip--web"
            href={source.url}
            target="_blank"
            rel="noopener noreferrer"
            title={source.snippet || source.url}
          >
            <IconLink size={12} />
            <span className="source-chip__name">{source.title || parseHttp(source.url)?.hostname}</span>
          </a>
        ))}
      </div>
      {open && (
        <div className="source-card">
          <div className="source-card__title">{open.name}</div>
          {open.chunks.map((chunk) => (
            <blockquote key={chunk.chunkIndex} className="source-card__snippet">
              {chunk.snippet}
            </blockquote>
          ))}
        </div>
      )}
    </div>
  )
}
