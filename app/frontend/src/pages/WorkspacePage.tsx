import { useEffect, useRef, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { fetchEventSource } from '@microsoft/fetch-event-source'
import ReactMarkdown from 'react-markdown'
import remarkGfm from 'remark-gfm'
import { useActiveAuth } from '../auth/useActiveAuth'
import { ApiError, apiFetch, apiUpload, friendlyError, handleUnauthorized } from '../api/client'
import { isPreparing, type CitedSource, type Conversation, type ConversationMessage, type Source, type ToolCall } from '../api/types'
import AddSourceModal from '../components/AddSourceModal'
import AppShell from '../components/AppShell'
import CreateNotebookModal from '../components/CreateNotebookModal'
import LoadError from '../components/LoadError'
import MessageSources from '../components/MessageSources'
import Modal from '../components/Modal'
import QuizPanel from '../components/QuizPanel'
import SourcesPanel from '../components/SourcesPanel'
import SseDebugPanel, { type SseLogEntry } from '../components/SseDebugPanel'
import StudioPanel from '../components/StudioPanel'
import ToolTimeline from '../components/ToolTimeline'
import type { Upload } from '../components/UploadProgress'
import Button from '../components/ui/Button'
import Input from '../components/ui/Input'
import { IconPlus, IconSend } from '../components/icons'
import { config } from '../config'
import { useDevMode } from '../dev/useDevMode'

interface NotebookDetail {
  name: string
  sources: Source[]
}

interface ChatMessage extends ConversationMessage {
  streaming?: boolean
  error?: string
  toolCalls?: ToolCall[]
}

type LoadState = 'loading' | 'ready' | 'failed'

const PREVIEW_MAX_LENGTH = 50 // mesmo limite de ConversationMessage.preview() no backend

function previewOf(content: string): string {
  return content.length <= PREVIEW_MAX_LENGTH ? content : `${content.slice(0, PREVIEW_MAX_LENGTH)}...`
}

// start insere (ordem de chegada); end/error mesclam no mesmo id mantendo posição, offset, label e input do start
function upsertToolCall(toolCalls: ToolCall[] = [], toolCall: ToolCall, at: number): ToolCall[] {
  const existing = toolCalls.find((item) => item.id === toolCall.id)
  const merged = { ...existing, ...toolCall, at: existing?.at ?? at }
  return existing ? toolCalls.map((item) => (item.id === merged.id ? merged : item)) : [...toolCalls, merged]
}

const API_BASE_URL = config.apiBaseUrl

// key: ir de um notebook a outro (ex.: "Criar notebook" no topo) recomeça a tela do zero
export default function WorkspacePage() {
  const { notebookId } = useParams<{ notebookId: string }>()
  return <Workspace key={notebookId} notebookId={notebookId!} />
}

function Workspace({ notebookId }: { notebookId: string }) {
  const { token } = useActiveAuth()

  const [notebookName, setNotebookName] = useState('')
  const [notFound, setNotFound] = useState(false)
  const [sources, setSources] = useState<Source[]>([])
  const [sourcesState, setSourcesState] = useState<LoadState>('loading')
  const [sourcesAttempt, setSourcesAttempt] = useState(0)
  const [sourceError, setSourceError] = useState<string | null>(null)
  const [upload, setUpload] = useState<Upload | null>(null)
  const [addingUrl, setAddingUrl] = useState(false)
  const [addSourceOpen, setAddSourceOpen] = useState(false)

  const [conversations, setConversations] = useState<Conversation[]>([])
  const [conversation, setConversation] = useState<Conversation | null>(null)
  const [conversationsFailed, setConversationsFailed] = useState(false)
  const [conversationsAttempt, setConversationsAttempt] = useState(0)
  const [messages, setMessages] = useState<ChatMessage[]>([])
  const [messagesState, setMessagesState] = useState<LoadState>('loading')
  const [chatError, setChatError] = useState<string | null>(null)
  const [input, setInput] = useState('')

  const [createOpen, setCreateOpen] = useState(false)
  const [quizStep, setQuizStep] = useState<'closed' | 'confirm' | 'open'>('closed')
  const [deleteConfirmOpen, setDeleteConfirmOpen] = useState(false)
  const [deleteError, setDeleteError] = useState<string | null>(null)
  const [deleting, setDeleting] = useState(false)
  const [devMode, toggleDevMode] = useDevMode()
  const [sseLog, setSseLog] = useState<SseLogEntry[]>([])

  const chatRef = useRef<HTMLDivElement>(null)
  const inputRef = useRef<HTMLInputElement>(null)
  const followRef = useRef(true)
  const abortRef = useRef<AbortController | null>(null)
  const activeIdRef = useRef<string | null>(null)

  const readyCount = sources.filter((source) => source.status === 'READY').length
  const streaming = messages.some((message) => message.streaming)

  useEffect(() => {
    if (!token) return
    let cancelled = false
    setSourcesState('loading')
    apiFetch<NotebookDetail>(`/api/v1/notebooks/${notebookId}`, token)
      .then((detail) => {
        if (cancelled) return
        setNotebookName(detail.name)
        setSources(detail.sources)
        setSourcesState('ready')
      })
      .catch((err) => {
        if (cancelled) return
        if (err instanceof ApiError && err.status === 404) setNotFound(true)
        else setSourcesState('failed')
      })
    return () => {
      cancelled = true
    }
  }, [notebookId, token, sourcesAttempt])

  useEffect(() => {
    if (!token || !sources.some(isPreparing)) return

    let cancelled = false
    const interval = setInterval(() => {
      apiFetch<Source[]>(`/api/v1/notebooks/${notebookId}/sources`, token)
        .then((list) => {
          // resposta atrasada não desfaz inclusão ou remoção feita depois da consulta
          if (!cancelled) setSources(list)
        })
        .catch(() => {}) // mantém a lista; o próximo ciclo tenta de novo
    }, 3000)
    return () => {
      cancelled = true
      clearInterval(interval)
    }
  }, [notebookId, token, sources])

  function openAddSource() {
    setSourceError(null)
    setAddSourceOpen(true)
  }

  async function addSource(request: Promise<Source>) {
    setSourceError(null)
    try {
      const created = await request
      setSources((current) => [created, ...current])
      setAddSourceOpen(false)
    } catch (err) {
      setSourceError(friendlyError(err, 'Não foi possível adicionar a fonte. Tente de novo.'))
    }
  }

  async function handleAddFile(file: File) {
    const formData = new FormData()
    formData.append('file', file)
    setUpload({ name: file.name, percent: 0 })
    await addSource(
      apiUpload<Source>(`/api/v1/notebooks/${notebookId}/sources`, token, formData, (percent) =>
        setUpload({ name: file.name, percent }),
      ),
    )
    setUpload(null)
  }

  async function handleAddUrl(url: string) {
    setAddingUrl(true)
    await addSource(
      apiFetch<Source>(`/api/v1/notebooks/${notebookId}/sources`, token, {
        method: 'POST',
        body: JSON.stringify({ type: 'URL', url }),
      }),
    )
    setAddingUrl(false)
  }

  async function handleDeleteSource(sourceId: string) {
    const index = sources.findIndex((source) => source.id === sourceId)
    if (index === -1) return
    const removed = sources[index]

    setSourceError(null)
    setSources((current) => current.filter((source) => source.id !== sourceId))
    try {
      await apiFetch<void>(`/api/v1/notebooks/${notebookId}/sources/${sourceId}`, token, { method: 'DELETE' })
    } catch (err) {
      setSources((current) => [...current.slice(0, index), removed, ...current.slice(index)])
      setSourceError(friendlyError(err, 'Não foi possível remover a fonte. Tente de novo.'))
    }
  }

  function createConversation() {
    return apiFetch<Conversation>(`/api/v1/notebooks/${notebookId}/conversations`, token, {
      method: 'POST',
      body: JSON.stringify({}),
    })
  }

  function activate(target: Conversation, state: LoadState) {
    abortRef.current?.abort()
    activeIdRef.current = target.id
    followRef.current = true
    setChatError(null)
    setConversation(target)
    setMessages([])
    setMessagesState(state)
  }

  async function openConversation(target: Conversation) {
    activate(target, 'loading')
    try {
      const history = await apiFetch<ConversationMessage[]>(`/api/v1/conversations/${target.id}/messages`, token)
      if (activeIdRef.current !== target.id) return
      setMessages(history)
      setMessagesState('ready')
    } catch {
      if (activeIdRef.current === target.id) setMessagesState('failed')
    }
  }

  useEffect(() => {
    if (!token) return
    let cancelled = false
    setConversationsFailed(false)
    ;(async () => {
      try {
        const list = await apiFetch<Conversation[]>(`/api/v1/notebooks/${notebookId}/conversations`, token)
        // antes do POST: o efeito duplo do StrictMode criaria duas conversas
        if (cancelled) return
        const all = list.length > 0 ? list : [await createConversation()]
        if (cancelled) return
        setConversations(all)
        await openConversation(all[0])
      } catch {
        if (!cancelled) setConversationsFailed(true)
      }
    })()
    return () => {
      cancelled = true
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [notebookId, token, conversationsAttempt])

  useEffect(() => () => abortRef.current?.abort(), [])

  // acompanha o stream só se o usuário já está perto do fim (não briga com scroll manual)
  useEffect(() => {
    const el = chatRef.current
    if (el && followRef.current) el.scrollTop = el.scrollHeight
  }, [messages])

  async function handleNewConversation() {
    try {
      const created = await createConversation()
      setConversations((current) => [created, ...current])
      activate(created, 'ready')
      inputRef.current?.focus()
    } catch (err) {
      setChatError(friendlyError(err, 'Não foi possível começar uma nova conversa. Tente de novo.'))
    }
  }

  async function handleDeleteConversation() {
    if (!conversation) return
    const deletedId = conversation.id
    setDeleteError(null)
    setDeleting(true)
    try {
      await apiFetch<void>(`/api/v1/notebooks/${notebookId}/conversations/${deletedId}`, token, { method: 'DELETE' })
    } catch (err) {
      setDeleteError(friendlyError(err, 'Não foi possível excluir a conversa. Tente de novo.'))
      return
    } finally {
      setDeleting(false)
    }
    setDeleteConfirmOpen(false)
    const remaining = conversations.filter((item) => item.id !== deletedId)
    setConversations(remaining)
    if (remaining.length > 0) {
      await openConversation(remaining[0])
      return
    }
    abortRef.current?.abort()
    setConversation(null)
    setMessages([])
    setMessagesState('loading')
    // a lista vazia no servidor faz a recarga criar a conversa, já com erro e nova tentativa tratados
    setConversationsAttempt((attempt) => attempt + 1)
  }

  async function handleSend(event: React.FormEvent) {
    event.preventDefault()
    if (!conversation || streaming || messagesState !== 'ready' || !input.trim()) return

    const userMessage: ChatMessage = {
      id: crypto.randomUUID(),
      role: 'user',
      content: input,
      createdAt: new Date().toISOString(),
    }
    const assistantMessage: ChatMessage = {
      id: crypto.randomUUID(),
      role: 'assistant',
      content: '',
      createdAt: new Date().toISOString(),
      streaming: true,
    }
    followRef.current = true
    setChatError(null)
    setMessages((current) => [...current, userMessage, assistantMessage])
    setInput('')
    setConversations((current) =>
      current.map((item) =>
        item.id === conversation.id && !item.preview ? { ...item, preview: previewOf(userMessage.content) } : item,
      ),
    )

    const controller = new AbortController()
    abortRef.current = controller

    const updateAssistant = (update: (message: ChatMessage) => ChatMessage) =>
      setMessages((current) => current.map((message) => (message.id === assistantMessage.id ? update(message) : message)))

    let settled = false
    function fail() {
      if (settled || controller.signal.aborted) return
      settled = true
      // sem reenvio automático: a pergunta pode já ter sido gravada no servidor
      const restore = !inputRef.current?.value.trim()
      if (restore) setInput(userMessage.content)
      updateAssistant((message) => ({
        ...message,
        streaming: false,
        error: restore
          ? 'Não foi possível responder. Sua pergunta voltou para o campo abaixo.'
          : 'Não foi possível responder. Tente de novo.',
      }))
    }

    const streamStart = performance.now()
    const elapsed = () => performance.now() - streamStart
    const log = (kind: SseLogEntry['kind'], raw: string) =>
      setSseLog((current) => [...current, { at: elapsed(), kind, raw }].slice(-300))
    setSseLog([])

    try {
      await fetchEventSource(`${API_BASE_URL}/api/v1/conversations/${conversation.id}/messages`, {
        method: 'POST',
        headers: {
          Authorization: `Bearer ${token}`,
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({ content: userMessage.content }),
        signal: controller.signal,
        openWhenHidden: true,
        async onopen(response) {
          log('open', `HTTP ${response.status} ${response.headers.get('content-type') ?? ''}`)
          if (response.status === 401) {
            handleUnauthorized()
          }
          if (!response.ok) {
            throw new Error(`stream failed: ${response.status}`)
          }
        },
        onmessage(event) {
          log('event', event.data)
          const data = JSON.parse(event.data) as { token?: string; done?: boolean; messageId?: string; sources?: CitedSource[]; error?: string; toolCall?: ToolCall }
          const at = elapsed()
          if (data.error) {
            fail()
          } else if (data.toolCall) {
            const toolCall = data.toolCall
            updateAssistant((message) => ({ ...message, toolCalls: upsertToolCall(message.toolCalls, toolCall, at) }))
          } else if (data.token) {
            updateAssistant((message) => ({ ...message, content: message.content + data.token }))
          } else if (data.done) {
            settled = true
            updateAssistant((message) => ({ ...message, id: data.messageId ?? message.id, sources: data.sources ?? [], streaming: false }))
          }
        },
        onclose() {
          log('close', '')
        },
        onerror(err) {
          log('error', String(err))
          throw err // sem isto a lib tenta reconectar e reenvia a pergunta
        },
      })
    } catch {
      // tratado abaixo, junto com o stream que fecha sem `done`
    }
    fail()
  }

  if (notFound) {
    return (
      <AppShell>
        <div className="empty-state">
          <strong>Não encontramos este notebook.</strong>
          <Link to="/notebooks">Ver seus notebooks</Link>
        </div>
      </AppShell>
    )
  }

  return (
    <AppShell
      notebookName={notebookName}
      actions={
        <Button variant="secondary" className="create-notebook" aria-label="Criar notebook" onClick={() => setCreateOpen(true)}>
          <IconPlus size={16} />
          <span>Criar notebook</span>
        </Button>
      }
      settings={
        import.meta.env.DEV && (
          <button type="button" className="menu-item" aria-pressed={devMode} onClick={toggleDevMode}>
            Modo DEV: {devMode ? 'ligado' : 'desligado'}
          </button>
        )
      }
      left={{
        label: 'Fontes',
        title: readyCount > 0 ? `Fontes · ${readyCount}` : 'Fontes',
        render: () => (
          <SourcesPanel
            sources={sources}
            loading={sourcesState === 'loading'}
            failed={sourcesState === 'failed'}
            error={addSourceOpen ? null : sourceError}
            upload={addSourceOpen ? null : upload}
            onAdd={openAddSource}
            onDelete={handleDeleteSource}
            onRetry={() => setSourcesAttempt(sourcesAttempt + 1)}
          />
        ),
      }}
      right={{
        label: 'Estúdio',
        render: (closeDrawer) => (
          <StudioPanel
            conversations={conversations}
            activeId={conversation?.id}
            failed={conversationsFailed}
            onQuiz={() => setQuizStep('confirm')}
            onNew={() => {
              closeDrawer()
              handleNewConversation()
            }}
            onSelect={(target) => {
              closeDrawer()
              if (target.id !== conversation?.id) openConversation(target)
            }}
            onDelete={() => {
              setDeleteError(null)
              setDeleteConfirmOpen(true)
            }}
            onRetry={() => setConversationsAttempt(conversationsAttempt + 1)}
          />
        ),
      }}
    >
      <div
        className="chat-scroll"
        ref={chatRef}
        onScroll={(event) => {
          const el = event.currentTarget
          followRef.current = el.scrollHeight - el.scrollTop - el.clientHeight < 120
        }}
      >
        <div className="chat-column">
          {conversationsFailed || messagesState === 'failed' ? (
            <LoadError
              message="Não foi possível carregar a conversa."
              onRetry={() =>
                conversationsFailed || !conversation ? setConversationsAttempt(conversationsAttempt + 1) : openConversation(conversation)
              }
            />
          ) : messagesState === 'loading' ? (
            <div className="stack" aria-busy="true">
              <span className="skeleton skeleton--card" />
              <span className="skeleton skeleton--card" />
            </div>
          ) : messages.length === 0 ? (
            <div className="welcome">
              <span className="welcome-wave" aria-hidden="true">
                👋
              </span>
              {readyCount > 0 ? (
                <>
                  <h1>O que você quer saber?</h1>
                  <p>Faça uma pergunta e a resposta virá com base nas suas fontes.</p>
                </>
              ) : (
                <>
                  <h1>Vamos começar seu notebook</h1>
                  <p>Adicione documentos ou links e faça perguntas sobre eles.</p>
                  <Button onClick={openAddSource}>
                    <IconPlus size={16} />
                    Adicionar fontes
                  </Button>
                </>
              )}
            </div>
          ) : (
            messages.map((message) => (
              <div key={message.id} className={`message message--${message.role}`}>
                <span className="sr-only">{message.role === 'user' ? 'Você' : 'Assistente'}</span>
                {message.toolCalls && message.toolCalls.length > 0 && (
                  <ToolTimeline toolCalls={message.toolCalls} streaming={message.streaming} dev={devMode} />
                )}
                {message.streaming && message.content === '' ? (
                  !message.toolCalls?.some((item) => item.status === 'start') && (
                    <span className="shimmer">{message.toolCalls?.length ? 'Escrevendo resposta…' : 'Pensando…'}</span>
                  )
                ) : (
                  <ReactMarkdown remarkPlugins={[remarkGfm]}>{message.content}</ReactMarkdown>
                )}
                {message.error && <p role="alert" className="error-text">{message.error}</p>}
                {message.sources && message.sources.length > 0 && <MessageSources sources={message.sources} />}
              </div>
            ))
          )}
        </div>
      </div>

      <div className="composer">
        {chatError && <p role="alert" className="error-text">{chatError}</p>}
        <form onSubmit={handleSend} className="composer-form">
          <Input
            ref={inputRef}
            value={input}
            onChange={(event) => setInput(event.target.value)}
            aria-label="Sua pergunta"
            placeholder="Pergunte sobre suas fontes"
          />
          <button
            type="submit"
            className="send-button"
            title="Enviar"
            aria-label="Enviar"
            disabled={streaming || messagesState !== 'ready' || !input.trim()}
          >
            <IconSend size={18} />
          </button>
        </form>
        <small className="text-muted">A IA pode errar. Confira as respostas.</small>
      </div>

      {devMode && (
        <aside className="debug-drawer">
          <SseDebugPanel entries={sseLog} onClear={() => setSseLog([])} onClose={toggleDevMode} />
        </aside>
      )}

      <AddSourceModal
        open={addSourceOpen}
        onClose={() => setAddSourceOpen(false)}
        onAddFile={handleAddFile}
        onAddUrl={handleAddUrl}
        upload={upload}
        addingUrl={addingUrl}
        error={sourceError}
      />

      <CreateNotebookModal open={createOpen} onClose={() => setCreateOpen(false)} token={token} />

      <Modal open={quizStep === 'confirm'} onClose={() => setQuizStep('closed')} title="Criar quiz">
        <p>Vamos criar perguntas com base nas fontes desta conversa. Ao fechar a janela, o quiz é descartado.</p>
        <div className="modal-actions">
          <Button variant="secondary" onClick={() => setQuizStep('closed')}>
            Cancelar
          </Button>
          <Button onClick={() => setQuizStep('open')}>Criar quiz</Button>
        </div>
      </Modal>

      <Modal open={quizStep === 'open'} onClose={() => setQuizStep('closed')} title="Quiz">
        {conversation && <QuizPanel conversationId={conversation.id} token={token} />}
      </Modal>

      <Modal open={deleteConfirmOpen} onClose={() => setDeleteConfirmOpen(false)} title="Excluir conversa">
        <p>Excluir esta conversa e todas as mensagens? Não dá para desfazer.</p>
        {deleteError && <p role="alert" className="error-text">{deleteError}</p>}
        <div className="modal-actions">
          <Button variant="secondary" onClick={() => setDeleteConfirmOpen(false)}>
            Cancelar
          </Button>
          <Button variant="danger" disabled={deleting} onClick={handleDeleteConversation}>
            Excluir
          </Button>
        </div>
      </Modal>
    </AppShell>
  )
}
