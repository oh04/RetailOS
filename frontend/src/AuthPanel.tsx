import { useState } from 'react'
import { apiFetch, requireOk, errorMessage } from './api'
import type { UserResponse } from './types'

type Props = {
    onAuthenticated: (user: UserResponse) => void
}

function AuthPanel({ onAuthenticated }: Props) {
    const [mode, setMode] = useState<'login' | 'register'>('login')
    const [email,setEmail]=useState('')
    const [activationCode,setActivationCode]=useState('')
    const [password, setPassword] = useState('')
    const [showPassword, setShowPassword] = useState(false)
    const [saving, setSaving] = useState(false)
    const [error, setError] = useState('')
    const [notice, setNotice] = useState('')

    async function submit() {
        setSaving(true)
        setError('')
        setNotice('')

        try {
            if (mode === 'register') {
                const response = await apiFetch('/api/auth/activate', {
                    method: 'POST',
                    headers: {
                        'Content-Type': 'application/json',
                    },
                    body: JSON.stringify({
                        employeeId:email.trim(),
                        activationCode:activationCode.trim(),
                        password,
                    }),
                })

                if (response.status === 409) {
                    throw new Error('That email is already registered.')
                }

                await requireOk(response)

                setMode('login')
                setPassword('')
                setShowPassword(false)
                setNotice('Account activated. Sign in to finish your details and preferences.')
                return
            }

            const response = await apiFetch('/api/auth/login', {
                method: 'POST',
                body: new URLSearchParams({
                    username: email.trim(),
                    password,
                }),
            })

            if (!response.ok) {
                if (response.status === 401) throw new Error('Sign-in failed. Check your employee ID and password.')
                if (response.status === 403) throw new Error('Your sign-in session could not be verified. Refresh the page and try again.')
                if(response.status===429)throw new Error('Too many attempts. Try again in 15 minutes.')
                throw new Error('The server could not sign you in. Please try again shortly.')
            }

            const accountResponse = await apiFetch('/api/auth/me', {
                cache: 'no-store',
            })

            if (!accountResponse.ok) {
                throw new Error('Could not load your account. Please retry.')
            }

            const user: UserResponse = await accountResponse.json()
            onAuthenticated(user)
        } catch (error) {
            setError(errorMessage(error))
        } finally {
            setSaving(false)
        }
    }

    return (
        <main className="app auth-panel">
            <p className="eyebrow">YOUR STORE, ORGANIZED</p>
            <h1>RetailOS</h1>
            <p>Welcome. Let’s get your store ready for the day.</p>
            <h2>{mode === 'login' ? 'Sign in' : 'Activate account'}</h2>

            <form
                className="product-form"
                onSubmit={(event) => {
                    event.preventDefault()
                    void submit()
                }}
            >
                {mode==='register'&&<label>Activation code<input required value={activationCode} onChange={e=>setActivationCode(e.target.value)} autoComplete="off" maxLength={128} disabled={saving}/></label>}

                <label>
                    Employee ID
                    <input
                        type="text"
                        value={email}
                        onChange={(event) => setEmail(event.target.value)}
                        required
                        inputMode="numeric"
                        placeholder="0000001"
                        disabled={saving}
                        autoComplete="username"
                    />
                </label>

                <div className="password-field">
                    <label htmlFor="auth-password">Password</label>
                    <div className="password-control">
                    <input
                        id="auth-password"
                        type={showPassword ? 'text' : 'password'}
                        value={password}
                        onChange={(event) => setPassword(event.target.value)}
                        required
                        disabled={saving}
                        autoComplete={
                            mode === 'register' ? 'new-password' : 'current-password'
                        }
                    />
                    <button type="button" className="password-toggle" disabled={saving}
                        aria-label={showPassword ? 'Hide password' : 'Show password'}
                        title={showPassword ? 'Hide password' : 'Show password'}
                        aria-pressed={showPassword} onClick={() => setShowPassword(value => !value)}>
                        <svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                            <path d="M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7S2 12 2 12Z" />
                            <circle cx="12" cy="12" r="3" />
                            {showPassword && <path d="m3 3 18 18" />}
                        </svg>
                    </button>
                    </div>
                </div>

                <button type="submit" disabled={saving}>
                    {saving
                        ? 'Please wait…'
                        : mode === 'login'
                            ? 'Sign in'
                            : 'Activate account'}
                </button>
            </form>

            {mode === 'register' && (
                <p>Use the ID and one-time code from your boss. Choose a password with at least 12 characters.</p>
            )}

            {error && <p role="alert">{error}</p>}
            {notice && <p role="status">{notice}</p>}

            <button
                type="button"
                disabled={saving}
                onClick={() => {
                    setMode(mode === 'login' ? 'register' : 'login')
                    setShowPassword(false)
                    setError('')
                    setNotice('')
                }}
            >
                {mode === 'login' ? 'New account / activate' : 'Back to sign in'}
            </button>
        </main>
    )
}

export default AuthPanel