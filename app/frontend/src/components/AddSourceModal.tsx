import { useRef, useState } from 'react'
import { IconSpinner, IconUpload } from './icons'
import Modal from './Modal'
import UploadProgress, { type Upload } from './UploadProgress'
import Button from './ui/Button'
import Input from './ui/Input'

interface AddSourceModalProps {
  open: boolean
  onClose: () => void
  onAddFile: (file: File) => void
  onAddUrl: (url: string) => void
  upload: Upload | null
  addingUrl: boolean
  error: string | null
}

export default function AddSourceModal({ open, ...props }: AddSourceModalProps) {
  return (
    <Modal open={open} onClose={props.onClose} title="Adicionar fontes">
      <AddSourceForm {...props} />
    </Modal>
  )
}

function AddSourceForm({ onClose, onAddFile, onAddUrl, upload, addingUrl, error }: Omit<AddSourceModalProps, 'open'>) {
  const [url, setUrl] = useState('')
  const busy = upload !== null || addingUrl
  const fileInputRef = useRef<HTMLInputElement>(null)

  function handleFileSelected(event: React.ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0]
    event.target.value = ''
    if (file) onAddFile(file)
  }

  function handleSubmitUrl(event: React.FormEvent) {
    event.preventDefault()
    onAddUrl(url.trim())
  }

  return (
    <>
      <div className="stack">
        {upload ? (
          <UploadProgress {...upload} />
        ) : (
          <>
            <Button type="button" variant="secondary" disabled={busy} onClick={() => fileInputRef.current?.click()}>
              <IconUpload size={16} />
              Escolher arquivo
            </Button>
            <small className="text-muted">PDF, DOCX ou Markdown</small>
          </>
        )}
        <input
          ref={fileInputRef}
          type="file"
          aria-label="Arquivo"
          accept=".pdf,.docx,.md"
          hidden
          onChange={handleFileSelected}
        />
      </div>

      <div className="divider">ou</div>

      <form className="stack" onSubmit={handleSubmitUrl}>
        <label htmlFor="source-url">Link de uma página</label>
        <Input
          id="source-url"
          type="url"
          placeholder="https://"
          pattern="https://.*"
          title="O link precisa começar com https://"
          maxLength={2048}
          required
          value={url}
          onChange={(event) => setUrl(event.target.value)}
          aria-describedby="source-url-hint"
        />
        <small id="source-url-hint" className="text-muted">
          A página precisa ser pública e ter texto.
        </small>
        {error && <p role="alert" className="error-text">{error}</p>}
        <p className="hint">Para usar novas fontes, comece uma nova conversa.</p>
        <div className="modal-actions">
          <Button type="button" variant="secondary" onClick={onClose}>
            Cancelar
          </Button>
          <Button type="submit" disabled={busy}>
            {addingUrl && <IconSpinner size={16} />}
            {addingUrl ? 'Adicionando…' : 'Adicionar link'}
          </Button>
        </div>
      </form>
    </>
  )
}
