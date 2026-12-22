export interface Page<T> {
  content: T[]
}

export type SourceType = 'FILE' | 'URL'
export type SourceStatus = 'PENDING' | 'PROCESSING' | 'READY' | 'FAILED'
export type MessageRole = 'user' | 'assistant'

export interface Notebook {
  id: string
  name: string
  description: string | null
  createdAt: string
  updatedAt: string
}

export interface Source {
  id: string
  name: string
  type: SourceType
  status: SourceStatus
  errorCode: string | null
  errorMessage: string | null
  createdAt: string
}

export const isPreparing = (source: Source) => source.status === 'PENDING' || source.status === 'PROCESSING'

export interface Conversation {
  id: string
  notebookId: string
  activeSourceIds?: string[]
  createdAt: string
  preview?: string | null
}

export interface CitedChunk {
  chunkIndex: number
  snippet: string
}

export interface DocumentSource {
  type?: 'document' // pode faltar em dados legados
  sourceId: string
  name: string
  chunks: CitedChunk[]
}

export interface WebSource {
  type: 'web'
  url: string
  title: string
  snippet: string
}

export type CitedSource = DocumentSource | WebSource

export type ToolCallStatus = 'start' | 'end' | 'error'

export interface ToolCall {
  id: string
  name: string
  label?: string
  summary?: string // frase pronta para o usuário final
  status: ToolCallStatus
  input?: string
  result?: string
  durationMs?: number
  at?: number // client-only: ms desde o início do stream, quando o start chegou
}

export interface ConversationMessage {
  id: string
  role: MessageRole
  content: string
  sources?: CitedSource[]
  createdAt: string
}

export interface ApiErrorBody {
  error: string
  message: string
}

export type QuizStatus = 'PENDING' | 'PROCESSING' | 'COMPLETED' | 'FAILED'

export interface QuizQuestion {
  question: string
  options: string[]
  correctIndex: number
  explanation: string
}

export interface QuizCreated {
  quizId: string
  status: QuizStatus
}

export interface Quiz {
  quizId: string
  status: QuizStatus
  questions?: QuizQuestion[]
  errorMessage?: string
}
