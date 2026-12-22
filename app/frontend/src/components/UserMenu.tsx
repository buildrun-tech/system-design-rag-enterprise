import { useNavigate } from 'react-router-dom'
import { useActiveAuth } from '../auth/useActiveAuth'
import { IconLogout } from './icons'
import Menu from './Menu'

export default function UserMenu() {
  const auth = useActiveAuth()
  const navigate = useNavigate()

  async function handleLogout() {
    await auth.signOut()
    navigate('/', { replace: true })
  }

  return (
    <Menu label="Perfil" className="profile-avatar" icon="U">
      <button type="button" className="menu-item" onClick={handleLogout}>
        <IconLogout size={16} />
        Sair
      </button>
    </Menu>
  )
}
