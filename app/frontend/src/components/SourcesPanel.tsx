import { isPreparing, type Source } from '../api/types'
import { IconAlert, IconFile, IconLink, IconPlus, IconSpinner, IconTrash } from './icons'
import LoadError from './LoadError'
import UploadProgress, { type Upload } from './UploadProgress'
import Button from './ui/Button'

function SourceIcon({ source }: { source: Source }) {
  if (isPreparing(source)) return <IconSpinner size={18} />
  if (source.status === 'FAILED') return <IconAlert size={18} />
  return source.type === 'URL' ? <IconLink size={18} /> : <IconFile size={18} />
}

interface SourcesPanelProps {
  sources: Source[]
  loading: boolean
  failed: boolean
  error: string | null
  upload: Upload | null
  onAdd: () => void
  onDelete: (sourceId: string) => void
  onRetry: () => void
}

export default function SourcesPanel({ sources, loading, failed, error, upload, onAdd, onDelete, onRetry }: SourcesPanelProps) {
  return (
    <div className="panel-body">
      <Button variant="secondary" className="full-width" onClick={onAdd}>
        <IconPlus size={16} />
        Adicionar fontes
      </Button>
      {upload && <UploadProgress {...upload} />}
      {error && <p role="alert" className="error-text">{error}</p>}
      {sources.some(isPreparing) && <p className="hint">Isso pode levar alguns minutos.</p>}

      {loading ? (
        <div className="stack" aria-busy="true">
          {[0, 1, 2].map((i) => (
            <span key={i} className="skeleton" />
          ))}
        </div>
      ) : failed ? (
        <LoadError message="Não foi possível carregar suas fontes." onRetry={onRetry} />
      ) : sources.length === 0 && !upload ? (
        <div className="empty-state">
          <IconFile size={24} />
          <strong>As fontes salvas vão aparecer aqui</strong>
          <span>Adicione arquivos ou links e faça perguntas sobre eles.</span>
        </div>
      ) : (
        <ul className="item-list">
          {sources.map((source) => (
            <li className={`source-item${source.status === 'FAILED' ? ' source-item--failed' : ''}`} key={source.id}>
              <SourceIcon source={source} />
              <span className="item-text">
                <span className="truncate" title={source.name}>
                  {source.name}
                </span>
                {isPreparing(source) && (
                  <>
                    <small className="text-muted">{source.status === 'PENDING' ? 'Na fila…' : 'Lendo o conteúdo…'}</small>
                    <span className="progress progress--indeterminate" aria-hidden="true">
                      <span className="progress__bar" />
                    </span>
                  </>
                )}
                {source.status === 'FAILED' && (
                  <small className="error-text">{source.errorMessage ?? 'Não foi possível preparar esta fonte.'}</small>
                )}
              </span>
              <button
                type="button"
                className="icon-button"
                title="Remover fonte"
                aria-label={`Remover fonte ${source.name}`}
                onClick={() => onDelete(source.id)}
              >
                <IconTrash size={16} />
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
