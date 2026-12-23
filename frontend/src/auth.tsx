import { createContext, useContext } from 'react'
import { ROLES, type Me, type Role } from './api'

export interface Auth {
  user: Me
  /** True when the signed-in role is at least `role` (ADMIN > APPROVER > OFFICER > VIEWER). */
  can: (role: Role) => boolean
  logout: () => void
}

export const AuthContext = createContext<Auth | null>(null)

export function useAuth(): Auth {
  const auth = useContext(AuthContext)
  if (!auth) throw new Error('useAuth must be used inside <AuthContext.Provider>')
  return auth
}

export const atLeast = (have: Role, need: Role) => ROLES.indexOf(have) >= ROLES.indexOf(need)

export const ROLE_LABEL: Record<Role, string> = {
  VIEWER: 'Viewer',
  OFFICER: 'Officer',
  APPROVER: 'Approver',
  ADMIN: 'Administrator',
}
