import { useCallback, useEffect, useMemo, useState } from 'react'
import { createApiClient, type AuthResponse } from './api'
import { AuthScreen } from './AuthScreen'
import { Dashboard } from './Dashboard'
import './App.css'

function App() {
  const [session, setSession] = useState<AuthResponse | null>(null)
  const [authNotice, setAuthNotice] = useState('')
  const [isDarkMode, setIsDarkMode] = useState(
    () => window.localStorage.getItem('fairsplit-color-mode') !== 'light',
  )
  const accessToken = session?.accessToken

  useEffect(() => {
    const theme = isDarkMode ? 'dark' : 'light'
    document.documentElement.dataset.theme = theme
    window.localStorage.setItem('fairsplit-color-mode', theme)
  }, [isDarkMode])

  const clearExpiredSession = useCallback(() => {
    setSession(null)
    setAuthNotice('Your session expired. Sign in again to continue.')
  }, [])
  const ignoreUnauthorized = useCallback(() => {}, [])
  const api = useMemo(
    () =>
      createApiClient(
        accessToken ?? '',
        accessToken ? clearExpiredSession : ignoreUnauthorized,
      ),
    [accessToken, clearExpiredSession, ignoreUnauthorized],
  )

  if (session) {
    return (
      <Dashboard
        api={api}
        isDarkMode={isDarkMode}
        onToggleTheme={() => setIsDarkMode((current) => !current)}
        key={session.accessToken}
        onSignOut={() => {
          setSession(null)
          setAuthNotice('')
        }}
        user={session.user}
      />
    )
  }

  return (
    <AuthScreen
      api={api}
      notice={authNotice}
      onAuthenticated={(authenticatedSession) => {
        setAuthNotice('')
        setSession(authenticatedSession)
      }}
    />
  )
}

export default App
