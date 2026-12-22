import { useCallback, useState } from 'react'
import * as directAuth from './directAuth'
import type { DirectAuthSession } from './directAuth'

const INVALID_CREDENTIALS = 'E-mail ou senha incorretos.'

// conta inexistente e senha errada dão a mesma mensagem, para não revelar quem tem conta
const COGNITO_ERRORS: Record<string, string> = {
  NotAuthorizedException: INVALID_CREDENTIALS,
  UserNotFoundException: INVALID_CREDENTIALS,
  UsernameExistsException: 'Já existe uma conta com este e-mail.',
  InvalidPasswordException: 'Essa senha não atende aos requisitos. Tente uma mais forte.',
}

function friendlyAuthError(err: unknown, fallback: string): string {
  return (err instanceof Error && COGNITO_ERRORS[err.name]) || fallback
}

export function useDirectAuth() {
  const [session, setSession] = useState<DirectAuthSession | null>(() => directAuth.getStoredSession())
  const [error, setError] = useState<string | null>(null)
  const [isLoading, setIsLoading] = useState(false)

  const signIn = useCallback(async (email: string, password: string) => {
    setIsLoading(true)
    setError(null)
    try {
      const newSession = await directAuth.signIn(email, password)
      setSession(newSession)
    } catch (err) {
      setError(friendlyAuthError(err, 'Não foi possível entrar. Tente de novo.'))
      throw err
    } finally {
      setIsLoading(false)
    }
  }, [])

  const signUp = useCallback(async (email: string, password: string) => {
    setIsLoading(true)
    setError(null)
    try {
      await directAuth.signUp(email, password)
      const newSession = await directAuth.signIn(email, password)
      setSession(newSession)
    } catch (err) {
      setError(friendlyAuthError(err, 'Não foi possível criar a conta. Tente de novo.'))
      throw err
    } finally {
      setIsLoading(false)
    }
  }, [])

  const signOut = useCallback(() => {
    directAuth.signOut()
    setSession(null)
  }, [])

  return {
    session,
    isAuthenticated: session !== null,
    isLoading,
    error,
    signIn,
    signUp,
    signOut,
  }
}
