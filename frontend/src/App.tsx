import { useEffect, useState } from 'react'
import type { UserResponse } from './types'
import AuthPanel from './AuthPanel'
import AccountSetup from './AccountSetup'
import WorkAccess from './WorkAccess'
import RefreshButton from './RefreshButton'
import { PreferencesProvider } from './preferences'
import { usePreferences } from './PreferencesContext'
import { apiFetch, sessionChanged, SESSION_EXPIRED } from './api'

function AccountName() {
    const { settings } = usePreferences()
    return <>{settings.displayName.trim() || 'My account'}</>
}

function App() {
    const [user, setUser] = useState<UserResponse | null>(null)
    const [checking, setChecking] = useState(true)
    const [sessionError, setSessionError] = useState('')
    const [loggingOut, setLoggingOut] = useState(false)
    const [logoutError, setLogoutError] = useState('')

    useEffect(() => {
        function expired() { setUser(null); setLogoutError('Your session expired. Sign in again.') }
        window.addEventListener(SESSION_EXPIRED, expired)
        return () => window.removeEventListener(SESSION_EXPIRED, expired)
    }, [])

    useEffect(() => {
        const controller = new AbortController()

        async function checkSession() {
            try {
                const response = await apiFetch('/api/auth/me', {
                    cache: 'no-store',
                    signal: controller.signal,
                })

                if (controller.signal.aborted) {
                    return
                }

                if (response.status === 401) {
                    setUser(null)
                    return
                }

                if (!response.ok) {
                    throw new Error('Session check failed')
                }

                const account: UserResponse = await response.json()

                if (!controller.signal.aborted) {
                    sessionChanged()
                    setUser(account)
                }
            } catch {
                if (!controller.signal.aborted) {
                    setSessionError('Could not connect to RetailOS. Check the backend.')
                }
            } finally {
                if (!controller.signal.aborted) {
                    setChecking(false)
                }
            }
        }

        void checkSession()

        return () => controller.abort()
    }, [])

    if (checking) {
        return <main className="app"><p>Checking your session…</p></main>
    }

    if (sessionError) {
        return (
            <main className="app">
                <p role="alert">{sessionError}</p>
                <RefreshButton label="Retry connection" onClick={() => window.location.reload()}/>
            </main>
        )
    }

    if (user === null) {
        return <>{logoutError && <p role="status">{logoutError}</p>}<AuthPanel onAuthenticated={account => { sessionChanged(); setLogoutError(''); setUser(account) }} /></>
    }

    if(user.setupRequired)return <AccountSetup user={user} onComplete={setUser}/>

    async function logout() {
        setLoggingOut(true)
        setLogoutError('')

        try {
            const response = await apiFetch(`/api/auth/logout`, { method: 'POST' })

            if (!response.ok) {
                throw new Error('Sign out failed')
            }

            sessionChanged()
            setUser(null)
        } catch {
            setLogoutError('Could not sign out. Please retry.')
        } finally {
            setLoggingOut(false)
        }
    }

    return (
        <PreferencesProvider key={user.id}>
            <div className="session-bar">
                <span><AccountName /> <small> · ID {user.employeeId??String(user.id).padStart(7,'0')}</small> <span className="badge">{user.role === 'BOSS' ? 'Boss' : user.role === 'MANAGER' ? 'Manager' : 'Employee'}</span></span>

                <button
                    type="button"
                    onClick={() => void logout()}
                    disabled={loggingOut}
                >
                    {loggingOut ? 'Signing out…' : 'Sign out'}
                </button>
            </div>

            {logoutError && <p role="alert">{logoutError}</p>}

            <WorkAccess user={user} />
        </PreferencesProvider>
    )
}

export default App