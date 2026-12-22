import type { Conversation } from '../api/types'
import { formatDate } from '../format'
import { IconPlus, IconQuiz, IconTrash } from './icons'
import LoadError from './LoadError'
import Button from './ui/Button'

interface StudioPanelProps {
  conversations: Conversation[]
  activeId?: string
  failed: boolean
  onQuiz: () => void
  onNew: () => void
  onSelect: (conversation: Conversation) => void
  onDelete: () => void
  onRetry: () => void
}

export default function StudioPanel({ conversations, activeId, failed, onQuiz, onNew, onSelect, onDelete, onRetry }: StudioPanelProps) {
  return (
    <div className="panel-body">
      <button type="button" className="studio-card" disabled={!activeId} onClick={onQuiz}>
        <IconQuiz />
        Quiz
      </button>

      <div className="section-header">
        <h2>Conversas</h2>
        <Button variant="secondary" disabled={!activeId} onClick={onNew}>
          <IconPlus size={16} />
          Nova conversa
        </Button>
      </div>

      {failed ? (
        <LoadError message="Não foi possível carregar suas conversas." onRetry={onRetry} />
      ) : (
        <ul className="item-list panel-scroll">
          {conversations.map((conversation) => (
            <li key={conversation.id}>
              <button
                type="button"
                className="conversation-item"
                aria-current={conversation.id === activeId ? 'true' : undefined}
                onClick={() => onSelect(conversation)}
              >
                <span className="truncate">{conversation.preview || 'Nova conversa'}</span>
                <small className="text-muted">{formatDate(conversation.createdAt)}</small>
              </button>
            </li>
          ))}
        </ul>
      )}

      <Button variant="secondary" className="full-width danger-text" disabled={!activeId} onClick={onDelete}>
        <IconTrash size={16} />
        Excluir conversa
      </Button>
    </div>
  )
}
