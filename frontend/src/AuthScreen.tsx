import { useState, type FormEvent } from 'react'
import type { AuthResponse, ApiClient } from './api'

type AuthScreenProps = {
  api: ApiClient
  onAuthenticated: (session: AuthResponse) => void
  notice?: string
}

type AuthMode = 'login' | 'register'

export function AuthScreen({ api, notice, onAuthenticated }: AuthScreenProps) {
  const [mode, setMode] = useState<AuthMode>('login')
  const [email, setEmail] = useState('')
  const [displayName, setDisplayName] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState('')
  const [isSubmitting, setIsSubmitting] = useState(false)

  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    setError('')
    setIsSubmitting(true)
    try {
      const session =
        mode === 'login'
          ? await api.login(email, password)
          : await api.register(email, displayName, password)
      onAuthenticated(session)
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Unable to sign in right now.')
    } finally {
      setIsSubmitting(false)
    }
  }

  return (
    <main className="auth-page">
      <section className="auth-story" aria-label="About FairSplit">
        <a className="brand brand-light" href="/" aria-label="FairSplit home">
          <span className="brand-mark">f</span>
          <span>FairSplit</span>
        </a>
        <div className="story-copy">
          <span className="eyebrow eyebrow-light">LESS SETTLING UP. MORE LIVING.</span>
          <h1>Good times shouldn’t come with awkward math.</h1>
          <p>Keep shared expenses clear, fair, and easy for everyone in your group.</p>
        </div>
        <div className="story-foot">
          <span className="story-orbit orbit-one" />
          <span className="story-orbit orbit-two" />
          <span className="story-orbit orbit-three" />
          <p>Every shared moment, accounted for.</p>
        </div>
      </section>

      <section className="auth-panel">
        <div className="auth-form-wrap">
          <div className="mobile-brand">
            <span className="brand-mark">f</span>
            <span>FairSplit</span>
          </div>
          <div className="auth-heading">
            <span className="eyebrow">YOUR GROUP, IN BALANCE</span>
            <h2>{mode === 'login' ? 'Welcome back' : 'Create your account'}</h2>
            <p>
              {mode === 'login'
                ? 'Sign in to pick up where your group left off.'
                : 'Start splitting expenses with the people you share life with.'}
            </p>
          </div>

          <div className="auth-switch" role="tablist" aria-label="Account action">
            <button
              type="button"
              role="tab"
              aria-selected={mode === 'login'}
              className={mode === 'login' ? 'selected' : ''}
              onClick={() => {
                setMode('login')
                setError('')
              }}
            >
              Sign in
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={mode === 'register'}
              className={mode === 'register' ? 'selected' : ''}
              onClick={() => {
                setMode('register')
                setError('')
              }}
            >
              Create account
            </button>
          </div>

          {notice && <div className="notice notice-success auth-notice">{notice}</div>}

          <form className="auth-form" onSubmit={submit}>
            {mode === 'register' && (
              <label>
                <span>Your name</span>
                <input
                  autoComplete="name"
                  maxLength={100}
                  onChange={(event) => setDisplayName(event.target.value)}
                  placeholder="Alex Morgan"
                  required
                  value={displayName}
                />
              </label>
            )}
            <label>
              <span>Email address</span>
              <input
                autoComplete="email"
                onChange={(event) => setEmail(event.target.value)}
                placeholder="you@example.com"
                required
                type="email"
                value={email}
              />
            </label>
            <label>
              <span>Password</span>
              <input
                autoComplete={mode === 'login' ? 'current-password' : 'new-password'}
                minLength={mode === 'register' ? 12 : undefined}
                onChange={(event) => setPassword(event.target.value)}
                placeholder={mode === 'register' ? 'At least 12 characters' : 'Your password'}
                required
                type="password"
                value={password}
              />
            </label>
            {error && (
              <div className="form-error" role="alert">
                {error}
              </div>
            )}
            <button className="button button-primary auth-submit" disabled={isSubmitting}>
              {isSubmitting
                ? 'Please wait…'
                : mode === 'login'
                  ? 'Sign in'
                  : 'Create account'}
              {!isSubmitting && <span aria-hidden="true">→</span>}
            </button>
          </form>

          <p className="auth-footnote">
            Your access token stays in memory and is cleared when you refresh or close this tab.
          </p>
        </div>
      </section>
    </main>
  )
}
