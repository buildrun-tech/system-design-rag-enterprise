import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiFetch, friendlyError } from '../api/client'
import type { Notebook } from '../api/types'
import Modal from './Modal'
import Button from './ui/Button'
import Input from './ui/Input'

interface CreateNotebookModalProps {
  open: boolean
  onClose: () => void
  token: string
}

export default function CreateNotebookModal({ open, onClose, token }: CreateNotebookModalProps) {
  return (
    <Modal open={open} onClose={onClose} title="Criar notebook">
      <CreateNotebookForm onClose={onClose} token={token} />
    </Modal>
  )
}

function CreateNotebookForm({ onClose, token }: Omit<CreateNotebookModalProps, 'open'>) {
  const navigate = useNavigate()
  const [name, setName] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)

  async function handleSubmit(event: React.FormEvent) {
    event.preventDefault()
    if (!name.trim()) {
      setError('Dê um nome ao notebook.')
      return
    }
    setError(null)
    setSaving(true)
    try {
      const created = await apiFetch<Notebook>('/api/v1/notebooks', token, {
        method: 'POST',
        body: JSON.stringify({ name: name.trim() }),
      })
      onClose()
      navigate(`/notebooks/${created.id}`)
    } catch (err) {
      setError(friendlyError(err, 'Não foi possível criar o notebook. Tente de novo.'))
      setSaving(false)
    }
  }

  return (
    <form onSubmit={handleSubmit} className="stack" noValidate>
      <label htmlFor="notebook-name">Nome do notebook</label>
      <Input
        id="notebook-name"
        data-autofocus
        value={name}
        maxLength={256}
        onChange={(event) => setName(event.target.value)}
        placeholder="Ex.: Contratos 2026"
      />
      {error && <p role="alert" className="error-text">{error}</p>}
      <div className="modal-actions">
        <Button type="button" variant="secondary" onClick={onClose}>
          Cancelar
        </Button>
        <Button type="submit" disabled={saving}>
          Criar
        </Button>
      </div>
    </form>
  )
}
