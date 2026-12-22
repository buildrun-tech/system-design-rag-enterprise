import type { ReactNode, RefObject } from 'react'
import { useEffect, useRef, useState, useSyncExternalStore } from 'react'
import { flushSync } from 'react-dom'
import { Link } from 'react-router-dom'
import { IconBook, IconClose, IconPanel, IconSettings } from './icons'
import Menu from './Menu'
import ThemeToggle from './ThemeToggle'
import UserMenu from './UserMenu'
import './ui/ui.css'

const APP_NAME = 'NotebookLM'

export interface PanelConfig {
  label: string
  title?: ReactNode
  // closeDrawer só age quando o painel está como gaveta
  render: (closeDrawer: () => void) => ReactNode
}

interface AppShellProps {
  notebookName?: string // ausente na lista; vazio enquanto o nome carrega
  actions?: ReactNode
  settings?: ReactNode
  left?: PanelConfig
  right?: PanelConfig
  children: ReactNode
}

function useMediaQuery(query: string): boolean {
  return useSyncExternalStore(
    (onChange) => {
      const media = window.matchMedia(query)
      media.addEventListener('change', onChange)
      return () => media.removeEventListener('change', onChange)
    },
    () => window.matchMedia(query).matches,
  )
}

// Coluna quando cabe, gaveta quando não. A escolha do usuário vale só para o modo em que foi feita:
// ao cruzar o breakpoint, volta ao padrão (coluna aberta, gaveta fechada).
function usePanel(columnQuery: string) {
  const column = useMediaQuery(columnQuery)
  const [choice, setChoice] = useState<{ column: boolean; open: boolean } | null>(null)
  const openerRef = useRef<HTMLButtonElement>(null)
  const closerRef = useRef<HTMLButtonElement>(null)
  const open = choice?.column === column ? choice.open : column

  function toggle(next: boolean) {
    // flushSync: o botão de destino do foco só existe depois do render
    flushSync(() => setChoice({ column, open: next }))
    ;(next ? closerRef : openerRef).current?.focus()
  }

  return { open, drawer: !column, toggle, openerRef, closerRef }
}

type PanelControl = ReturnType<typeof usePanel>

function SidePanel({ config, control, side, inert }: { config: PanelConfig; control: PanelControl; side: 'left' | 'right'; inert: boolean }) {
  return (
    <aside
      className={`panel panel--${side}${control.drawer ? ' panel--drawer' : ''}`}
      aria-label={config.label}
      hidden={!control.open}
      inert={inert}
    >
      <div className="panel-header">
        <h2>{config.title ?? config.label}</h2>
        <button
          ref={control.closerRef}
          type="button"
          className="icon-button"
          title={`Recolher ${config.label}`}
          aria-label={`Recolher ${config.label}`}
          onClick={() => control.toggle(false)}
        >
          {control.drawer ? <IconClose /> : <IconPanel />}
        </button>
      </div>
      {config.render(() => {
        if (control.drawer) control.toggle(false)
      })}
    </aside>
  )
}

function PanelOpener({ config, control }: { config: PanelConfig; control: PanelControl }) {
  if (control.open && !control.drawer) return null
  return (
    <button
      ref={control.openerRef as RefObject<HTMLButtonElement>}
      type="button"
      className="ui-button ui-button--secondary"
      aria-expanded={control.open}
      onClick={() => control.toggle(true)}
    >
      <IconPanel size={16} />
      {config.label}
    </button>
  )
}

export default function AppShell({ notebookName, actions, settings, left, right, children }: AppShellProps) {
  const leftPanel = usePanel('(min-width: 768px)')
  const rightPanel = usePanel('(min-width: 1200px)')
  const leftDrawerOpen = !!left && leftPanel.drawer && leftPanel.open
  const rightDrawerOpen = !!right && rightPanel.drawer && rightPanel.open
  const drawer = leftDrawerOpen ? leftPanel : rightDrawerOpen ? rightPanel : null

  useEffect(() => {
    document.title = notebookName ? `${notebookName} · ${APP_NAME}` : APP_NAME
    return () => {
      document.title = APP_NAME
    }
  }, [notebookName])

  useEffect(() => {
    if (!drawer) return
    function handleKeyDown(event: KeyboardEvent) {
      // com modal aberto por cima, Esc fecha só o modal
      if (event.key === 'Escape' && !document.querySelector('dialog[open]')) drawer?.toggle(false)
    }
    document.addEventListener('keydown', handleKeyDown)
    return () => document.removeEventListener('keydown', handleKeyDown)
  })

  return (
    <div className="shell">
      <header className="topbar" inert={!!drawer}>
        <Link to="/notebooks" className="logo" title="Ir para seus notebooks" aria-label="Ir para seus notebooks">
          <IconBook />
        </Link>
        <nav aria-label="Você está em" className="breadcrumb">
          <ol>
            {notebookName === undefined ? (
              <li aria-current="page">Notebooks</li>
            ) : (
              <>
                <li className="breadcrumb-parent">
                  <Link to="/notebooks">Notebooks</Link>
                </li>
                <li aria-current="page" title={notebookName}>
                  {notebookName || '…'}
                </li>
              </>
            )}
          </ol>
        </nav>
        <div className="topbar-actions">
          {actions}
          <Menu label="Configurações" className="icon-button" icon={<IconSettings />}>
            <ThemeToggle />
            {settings}
          </Menu>
          <UserMenu />
        </div>
      </header>

      <div className="shell-body">
        {left && <SidePanel config={left} control={leftPanel} side="left" inert={!!drawer && drawer !== leftPanel} />}
        <main className="shell-main" inert={!!drawer}>
          {(left || right) && (
            <div className="panel-openers">
              {left && <PanelOpener config={left} control={leftPanel} />}
              {right && (
                <span className="push-right">
                  <PanelOpener config={right} control={rightPanel} />
                </span>
              )}
            </div>
          )}
          {children}
        </main>
        {drawer && <div className="drawer-backdrop" onClick={() => drawer.toggle(false)} />}
        {right && <SidePanel config={right} control={rightPanel} side="right" inert={!!drawer && drawer !== rightPanel} />}
      </div>
    </div>
  )
}
