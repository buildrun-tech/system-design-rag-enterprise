import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { useActiveAuth } from '../auth/useActiveAuth'
import { apiFetch, friendlyError } from '../api/client'
import type { Notebook, Page } from '../api/types'
import { formatDate } from '../format'
import AppShell from '../components/AppShell'
import CreateNotebookModal from '../components/CreateNotebookModal'
import LoadError from '../components/LoadError'
import Modal from '../components/Modal'
import Button from '../components/ui/Button'
import Card from '../components/ui/Card'
import { IconBook, IconPlus, IconTrash } from '../components/icons'

export default function NotebooksPage() {
  const { token } = useActiveAuth()

  const [notebooks, setNotebooks] = useState<Notebook[]>([])
  const [error, setError] = useState<string | null>(null)
  const [createOpen, setCreateOpen] = useState(false)
  const [toDelete, setToDelete] = useState<Notebook | null>(null)
  const [loadState, setLoadState] = useState<'loading' | 'ready' | 'failed'>('loading')
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    let cancelled = false
    setLoadState('loading')
    apiFetch<Page<Notebook>>('/api/v1/notebooks', token)
      .then((page) => {
        if (cancelled) return
        setNotebooks(page.content)
        setLoadState('ready')
      })
      .catch(() => {
        if (!cancelled) setLoadState('failed')
      })
    return () => {
      cancelled = true
    }
  }, [token, attempt])

  async function handleDelete(removed: Notebook) {
    setToDelete(null)
    const index = notebooks.findIndex((notebook) => notebook.id === removed.id)
    if (index === -1) return

    setError(null)
    setNotebooks((current) => current.filter((notebook) => notebook.id !== removed.id))
    try {
      await apiFetch<void>(`/api/v1/notebooks/${removed.id}`, token, { method: 'DELETE' })
    } catch (err) {
      setNotebooks((current) => [...current.slice(0, index), removed, ...current.slice(index)])
      setError(friendlyError(err, `Não foi possível excluir “${removed.name}”. Tente de novo.`))
    }
  }

  return (
    <AppShell>
      <div className="notebooks-page">
        <h1>Seus notebooks</h1>
        {error && <p role="alert" className="error-text">{error}</p>}
        {loadState === 'ready' && notebooks.length === 0 && (
          <p className="text-muted">
            Um notebook reúne documentos e links sobre um assunto para você fazer perguntas sobre eles. Crie o primeiro para começar.
          </p>
        )}
        {loadState === 'failed' ? (
          <LoadError message="Não foi possível carregar seus notebooks." onRetry={() => setAttempt(attempt + 1)} />
        ) : loadState === 'loading' ? (
          <div className="grid-cards" aria-busy="true">
            {[0, 1, 2].map((i) => (
              <span key={i} className="skeleton skeleton--card" />
            ))}
          </div>
        ) : (
          <div className="grid-cards">
            <button type="button" className="ui-card notebook-card notebook-card--new" onClick={() => setCreateOpen(true)}>
              <IconPlus size={24} />
              Criar notebook
            </button>
            {notebooks.map((notebook) => (
              <Card key={notebook.id} className="notebook-card">
                <div className="section-header">
                  <IconBook size={24} />
                  <button
                    type="button"
                    className="icon-button notebook-card-delete"
                    title="Excluir notebook"
                    aria-label={`Excluir notebook ${notebook.name}`}
                    onClick={() => setToDelete(notebook)}
                  >
                    <IconTrash size={16} />
                  </button>
                </div>
                <span className="item-text">
                  <Link to={`/notebooks/${notebook.id}`} className="notebook-card-link" title={notebook.name}>
                    {notebook.name}
                  </Link>
                  <small className="text-muted">{formatDate(notebook.createdAt)}</small>
                </span>
              </Card>
            ))}
          </div>
        )}
      </div>

      <CreateNotebookModal open={createOpen} onClose={() => setCreateOpen(false)} token={token} />

      <Modal open={toDelete !== null} onClose={() => setToDelete(null)} title="Excluir notebook">
        <p>
          Excluir <strong>{toDelete?.name}</strong>, com todas as fontes e conversas? Não dá para desfazer.
        </p>
        <div className="modal-actions">
          <Button variant="secondary" onClick={() => setToDelete(null)}>
            Cancelar
          </Button>
          <Button variant="danger" onClick={() => toDelete && handleDelete(toDelete)}>
            Excluir
          </Button>
        </div>
      </Modal>
    </AppShell>
  )
}
