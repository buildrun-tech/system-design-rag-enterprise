import { useTheme } from '../theme/useTheme'
import { IconSun, IconMoon } from './icons'

export default function ThemeToggle({ className = 'menu-item' }: { className?: string }) {
  const { theme, toggleTheme } = useTheme()

  return (
    <button type="button" className={className} onClick={toggleTheme}>
      {theme === 'dark' ? <IconSun size={16} /> : <IconMoon size={16} />}
      {theme === 'dark' ? 'Modo claro' : 'Modo escuro'}
    </button>
  )
}
