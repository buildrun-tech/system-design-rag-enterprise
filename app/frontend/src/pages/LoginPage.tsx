import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { useAuth } from 'react-oidc-context'
import { useDirectAuth } from '../auth/useDirectAuth'
import Button from '../components/ui/Button'
import Card from '../components/ui/Card'
import Input from '../components/ui/Input'
import PageSkeleton from '../components/PageSkeleton'
import ThemeToggle from '../components/ThemeToggle'
import { IconBook, IconGithub, IconGoogle } from '../components/icons'

const DIRECT_SIGNUP_ENABLED = import.meta.env.VITE_ENABLE_DIRECT_SIGNUP === 'true'

export default function LoginPage() {
  const auth = useAuth()
  const direct = useDirectAuth()
  const navigate = useNavigate()

  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')

  useEffect(() => {
    if (auth.isAuthenticated || direct.isAuthenticated) {
      navigate('/notebooks', { replace: true })
    }
  }, [auth.isAuthenticated, direct.isAuthenticated, navigate])

  if (auth.isLoading) {
    return <PageSkeleton />
  }

  async function handleDirectLogin(event: React.FormEvent) {
    event.preventDefault()
    await direct.signIn(email, password).catch(() => {})
  }

  async function handleDirectSignUp(event: React.MouseEvent<HTMLButtonElement>) {
    if (!event.currentTarget.form?.reportValidity()) return
    await direct.signUp(email, password).catch(() => {})
  }

  return (
    <main className="login-page">
      <ThemeToggle className="ui-button ui-button--secondary login-theme" />
      <Card className="login-card">
        <span className="logo">
          <IconBook />
        </span>
        <h1>NotebookLM</h1>
        <p className="text-muted">Reúna seus documentos e converse com eles.</p>
        <Button
          variant="secondary"
          className="full-width"
          onClick={() => auth.signinRedirect({ extraQueryParams: { identity_provider: 'Google' } })}
        >
          <IconGoogle />
          Continuar com Google
        </Button>
        <Button
          variant="secondary"
          className="full-width"
          onClick={() => auth.signinRedirect({ extraQueryParams: { identity_provider: 'GitHub' } })}
        >
          <IconGithub />
          Continuar com GitHub
        </Button>
        {auth.error && <p role="alert" className="error-text">Não foi possível entrar. Tente de novo.</p>}

        {DIRECT_SIGNUP_ENABLED && (
          <>
            <div className="divider">ou use seu e-mail e senha</div>
            <form onSubmit={handleDirectLogin} className="stack full-width">
              <label htmlFor="login-email">E-mail</label>
              <Input
                id="login-email"
                type="email"
                autoComplete="email"
                value={email}
                onChange={(event) => setEmail(event.target.value)}
                required
              />
              <label htmlFor="login-password">Senha</label>
              <Input
                id="login-password"
                type="password"
                autoComplete="current-password"
                value={password}
                onChange={(event) => setPassword(event.target.value)}
                required
              />
              {direct.error && <p role="alert" className="error-text">{direct.error}</p>}
              <div className="modal-actions modal-actions--split">
                <Button type="button" variant="secondary" disabled={direct.isLoading} onClick={handleDirectSignUp}>
                  Criar conta
                </Button>
                <Button type="submit" disabled={direct.isLoading}>
                  Entrar
                </Button>
              </div>
            </form>
          </>
        )}
      </Card>
    </main>
  )
}
