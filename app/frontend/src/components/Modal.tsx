import type { ReactNode } from 'react'
import { useLayoutEffect, useRef } from 'react'
import { IconClose } from './icons'

interface ModalProps {
  onClose: () => void
  title: string
  children: ReactNode
}

// Conteúdo só monta com o modal aberto: QuizPanel depende disso para gerar e descartar o quiz.
export default function Modal({ open, ...props }: ModalProps & { open: boolean }) {
  return open ? <ModalDialog {...props} /> : null
}

function ModalDialog({ onClose, title, children }: ModalProps) {
  const ref = useRef<HTMLDialogElement>(null)

  // layout effect: o close() do cleanup precisa rodar com o nó ainda no DOM para o navegador devolver o foco
  useLayoutEffect(() => {
    const dialog = ref.current!
    if (!dialog.open) dialog.showModal()
    dialog.querySelector<HTMLElement>('[data-autofocus]')?.focus()
    return () => dialog.close()
  }, [])

  return (
    <dialog
      ref={ref}
      className="modal"
      aria-label={title}
      onCancel={(event) => {
        // <input type="file"> também emite cancel, e ele borbulha até aqui
        if (event.target !== event.currentTarget) return
        event.preventDefault()
        onClose()
      }}
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) onClose()
      }}
    >
      <div className="modal-content">
        <div className="modal-header">
          <h2>{title}</h2>
          <button type="button" className="icon-button" onClick={onClose} title="Fechar" aria-label="Fechar">
            <IconClose />
          </button>
        </div>
        {children}
      </div>
    </dialog>
  )
}
