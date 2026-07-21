import { KeyRound, LogIn } from 'lucide-react';
import { useState } from 'react';
import { Navigate, useNavigate } from 'react-router-dom';
import { useAuth } from '../auth/AuthContext';

export function LoginPage() {
  const navigate = useNavigate();
  const { loading: sessionLoading, login, token, user } = useAuth();
  const [identity, setIdentity] = useState('');
  const [passkey, setPasskey] = useState('');
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);

  async function submit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError('');
    setLoading(true);
    try {
      await login(identity, passkey);
      navigate('/opportunities');
    } catch {
      setError('Invalid mobile/email or 6-digit passkey.');
    } finally {
      setLoading(false);
    }
  }

  if (sessionLoading) {
    return <main className="page">Checking session...</main>;
  }

  if (token && user) {
    return <Navigate to="/opportunities" replace />;
  }

  return (
    <main className="login-page">
      <form className="login-panel" onSubmit={submit}>
        <div className="brand-mark large">
          <KeyRound size={28} />
        </div>
        <h1>AI CEO ISM</h1>
        <p>Use the mobile number or email and 6-digit passkey created by the admin.</p>

        <label>
          Mobile number or email
          <input
            value={identity}
            onChange={(event) => setIdentity(event.target.value)}
            placeholder="admin@aiceo.local"
            autoComplete="username"
            required
          />
        </label>

        <label>
          6-digit passkey
          <input
            value={passkey}
            onChange={(event) => setPasskey(event.target.value.replace(/\D/g, '').slice(0, 6))}
            inputMode="numeric"
            maxLength={6}
            placeholder="123456"
            type="password"
            autoComplete="current-password"
            required
          />
        </label>

        {error ? <p className="form-error">{error}</p> : null}

        <button className="primary-button" type="submit" disabled={loading}>
          <LogIn size={18} />
          {loading ? 'Checking' : 'Login'}
        </button>

        <p className="login-hint">Development admin: admin@aiceo.local / 123456</p>
      </form>
    </main>
  );
}
