import { Database, ExternalLink, KeyRound, LogOut, RefreshCw, UserPlus, Users } from 'lucide-react';
import { useEffect, useState } from 'react';
import { api } from '../api';
import { useAuth } from '../auth/AuthContext';
import { StatusPill } from '../components/StatusPill';
import { sourceLabel, sourceTone } from '../sourceLabels';
import type { MarketDataProviderStatus, StockCandlesResponse, UserProfile, ZerodhaQuoteResponse } from '../types';

const emptyForm = {
  name: '',
  email: '',
  mobile: '',
  role: 'VIEWER' as 'ADMIN' | 'VIEWER',
  passkey: '',
};

function formatDateTime(value?: string | null) {
  if (!value) {
    return 'No health check yet';
  }
  return new Intl.DateTimeFormat('en-IN', {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(new Date(value));
}

export function SettingsPage() {
  const { user } = useAuth();
  const [providerStatus, setProviderStatus] = useState<MarketDataProviderStatus | null>(null);
  const [users, setUsers] = useState<UserProfile[]>([]);
  const [form, setForm] = useState(emptyForm);
  const [resetPasskeys, setResetPasskeys] = useState<Record<string, string>>({});
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [loadingZerodha, setLoadingZerodha] = useState(false);
  const [testingQuote, setTestingQuote] = useState(false);
  const [testingCandles, setTestingCandles] = useState(false);
  const [clearingSession, setClearingSession] = useState(false);
  const [quoteResult, setQuoteResult] = useState<ZerodhaQuoteResponse | null>(null);
  const [candleResult, setCandleResult] = useState<StockCandlesResponse | null>(null);
  const [message, setMessage] = useState('');
  const [error, setError] = useState('');
  const isAdmin = user?.role === 'ADMIN';

  useEffect(() => {
    loadProviderStatus();
    if (isAdmin) {
      loadUsers();
    }
  }, [isAdmin]);

  async function loadProviderStatus() {
    setError('');
    try {
      setProviderStatus(await api.marketDataProviderStatus());
    } catch {
      setError('Unable to load market data provider status.');
    }
  }

  async function loadUsers() {
    setLoading(true);
    setError('');
    try {
      setUsers(await api.listUsers());
    } catch {
      setError('Unable to load users.');
    } finally {
      setLoading(false);
    }
  }

  async function startZerodhaLogin() {
    setLoadingZerodha(true);
    setError('');
    setMessage('');
    try {
      const response = await api.zerodhaLogin();
      if (!response.configured || !response.loginUrl) {
        setError(response.message);
        return;
      }
      window.open(response.loginUrl, '_blank', 'noopener,noreferrer');
      setMessage(response.message);
      await loadProviderStatus();
    } catch {
      setError('Unable to start Zerodha login.');
    } finally {
      setLoadingZerodha(false);
    }
  }

  async function testZerodhaQuote() {
    setTestingQuote(true);
    setError('');
    setMessage('');
    try {
      const quote = await api.zerodhaQuote('RELIANCE', 'NSE');
      setQuoteResult(quote);
      if (quote.status === 'success') {
        setMessage(`Live quote fetched for ${quote.instrumentKey}.`);
      } else {
        setError(quote.message);
      }
      await loadProviderStatus();
    } catch {
      setError('Unable to fetch Zerodha quote.');
    } finally {
      setTestingQuote(false);
    }
  }

  async function testZerodhaCandles() {
    setTestingCandles(true);
    setError('');
    setMessage('');
    try {
      const candles = await api.zerodhaCandles('RELIANCE', 'NSE', '5m');
      setCandleResult(candles);
      if (candles.sourceStatus === 'live' && candles.candles.length > 0) {
        setMessage(`Live candles fetched for ${candles.symbol}.`);
      } else {
        setError('No live Zerodha candles returned. Please check session validity and market data access.');
      }
      await loadProviderStatus();
    } catch {
      setError('Unable to fetch Zerodha candles.');
    } finally {
      setTestingCandles(false);
    }
  }

  async function clearZerodhaSession() {
    setClearingSession(true);
    setError('');
    setMessage('');
    try {
      const status = await api.clearZerodhaSession();
      setProviderStatus(status);
      setQuoteResult(null);
      setCandleResult(null);
      setMessage('Zerodha session cleared. Use Zerodha Login again before live scans.');
    } catch {
      setError('Unable to clear Zerodha session.');
    } finally {
      setClearingSession(false);
    }
  }

  async function createUser(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSaving(true);
    setError('');
    setMessage('');
    try {
      await api.createUser(form);
      setForm(emptyForm);
      setMessage('User created successfully.');
      await loadUsers();
    } catch {
      setError('Unable to create user. Check duplicate email/mobile or passkey format.');
    } finally {
      setSaving(false);
    }
  }

  async function toggleStatus(item: UserProfile) {
    setError('');
    setMessage('');
    try {
      await api.updateUserStatus(item.id, item.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE');
      setMessage('User status updated.');
      await loadUsers();
    } catch {
      setError('Unable to update user status.');
    }
  }

  async function resetPasskey(item: UserProfile) {
    const passkey = resetPasskeys[item.id] ?? '';
    if (!/^\d{6}$/.test(passkey)) {
      setError('Reset passkey must be exactly 6 digits.');
      return;
    }
    setError('');
    setMessage('');
    try {
      await api.resetUserPasskey(item.id, passkey);
      setResetPasskeys((current) => ({ ...current, [item.id]: '' }));
      setMessage(`Passkey reset for ${item.email}.`);
    } catch {
      setError('Unable to reset passkey.');
    }
  }

  return (
    <section className="page">
      <div className="page-header">
        <div>
          <p className="eyebrow">Configuration</p>
          <h1>Settings</h1>
          <p className="page-subtitle">Manage live market-data access and admin-created login users.</p>
        </div>
      </div>

      {error ? <div className="inline-error">{error}</div> : null}
      {message ? <div className="inline-success">{message}</div> : null}

      <div className="settings-list">
        <article className="settings-item">
          <Database size={22} />
          <div>
            <h2>Market data provider</h2>
            <p>{providerStatus?.message ?? 'Checking provider status...'}</p>
            {providerStatus ? (
              <>
                <div className="provider-status-grid">
                  <span>Active: {providerStatus.activeProvider}</span>
                  <span>Status: {providerStatus.activeStatus}</span>
                  <span>Zerodha: {providerStatus.zerodhaStatus}</span>
                  <span>Login: {providerStatus.zerodhaLoginReady ? 'ready' : 'not ready'}</span>
                  <span>Session: {providerStatus.zerodhaSessionActive ? 'connected' : 'not connected'}</span>
                  <span>Generated fallback: {providerStatus.generatedFallbackEnabled ? 'enabled for tests' : 'disabled'}</span>
                  <span>Production: {providerStatus.productionReady ? 'ready' : 'needs review'}</span>
                  <span>Redirect: {providerStatus.zerodhaRedirectUrl}</span>
                  <span>Last check: {formatDateTime(providerStatus.lastHealthCheck)}</span>
                </div>
                {providerStatus.productionWarnings.length ? (
                  <div className="settings-warning-list">
                    {providerStatus.productionWarnings.map((warning) => (
                      <span key={warning}>{warning}</span>
                    ))}
                  </div>
                ) : null}
              </>
            ) : null}
          </div>
          <div className="settings-actions">
            <StatusPill label={providerStatus?.activeProvider ?? 'unavailable'} tone="neutral" />
            <button className="secondary-button" onClick={startZerodhaLogin} disabled={loadingZerodha}>
              <ExternalLink size={16} />
              {loadingZerodha ? 'Opening' : 'Zerodha Login'}
            </button>
            <button className="secondary-button" onClick={testZerodhaQuote} disabled={testingQuote || !providerStatus?.zerodhaSessionActive}>
              <RefreshCw size={16} />
              {testingQuote ? 'Testing' : 'Test Quote'}
            </button>
            <button className="secondary-button" onClick={testZerodhaCandles} disabled={testingCandles || !providerStatus?.zerodhaSessionActive}>
              <RefreshCw size={16} />
              {testingCandles ? 'Testing' : 'Test Candles'}
            </button>
            {isAdmin ? (
              <button className="secondary-button" onClick={clearZerodhaSession} disabled={clearingSession || !providerStatus?.zerodhaSessionActive}>
                <LogOut size={16} />
                {clearingSession ? 'Clearing' : 'Clear Session'}
              </button>
            ) : null}
            <button className="icon-action" onClick={loadProviderStatus} aria-label="Refresh provider status">
              <RefreshCw size={16} />
            </button>
          </div>
        </article>

        {quoteResult ? (
          <article className="settings-item">
            <Database size={22} />
            <div>
              <h2>Zerodha quote test</h2>
              <p>{quoteResult.message}</p>
              <div className="provider-status-grid">
                <span>{quoteResult.instrumentKey}</span>
                <span>Status: {quoteResult.status}</span>
                <span>Source: {sourceLabel(quoteResult.sourceStatus)}</span>
                <span>Token: {quoteResult.instrumentToken ?? '-'}</span>
                <span>LTP: {quoteResult.lastPrice ?? '-'}</span>
                <span>Open: {quoteResult.open ?? '-'}</span>
                <span>High: {quoteResult.high ?? '-'}</span>
                <span>Low: {quoteResult.low ?? '-'}</span>
                <span>Close: {quoteResult.close ?? '-'}</span>
                <span>Volume: {quoteResult.volume ?? '-'}</span>
                <span>Time: {formatDateTime(quoteResult.timestamp)}</span>
              </div>
            </div>
            <StatusPill label={sourceLabel(quoteResult.sourceStatus)} tone={sourceTone(quoteResult.sourceStatus)} />
          </article>
        ) : null}

        {candleResult ? (
          <article className="settings-item">
            <Database size={22} />
            <div>
              <h2>Zerodha candle test</h2>
              <p>{candleResult.sourceStatus === 'live' ? 'Live historical candles fetched from Zerodha.' : 'No live historical candles were returned.'}</p>
              <div className="provider-status-grid">
                <span>{candleResult.symbol}</span>
                <span>Interval: {candleResult.interval}</span>
                <span>Source: {sourceLabel(candleResult.sourceStatus)}</span>
                <span>Candles: {candleResult.candles.length}</span>
                <span>Last check: {formatDateTime(candleResult.lastUpdated)}</span>
              </div>
            </div>
            <StatusPill label={sourceLabel(candleResult.sourceStatus)} tone={sourceTone(candleResult.sourceStatus)} />
          </article>
        ) : null}
      </div>

      <section className="admin-users-section">
        <div className="section-title">
          <h2>User management</h2>
          <span>{isAdmin ? `${users.length} users` : 'Admin only'}</span>
        </div>

        {!isAdmin ? (
          <div className="empty-state">
            <h2>Admin access required</h2>
            <p>Only ADMIN users can create login IDs, reset passkeys, or deactivate users.</p>
          </div>
        ) : (
          <>
            <form className="user-create-form" onSubmit={createUser}>
              <div className="form-title">
                <UserPlus size={20} />
                <h3>Create user</h3>
              </div>
              <input value={form.name} onChange={(event) => setForm({ ...form, name: event.target.value })} placeholder="Name" required />
              <input value={form.email} onChange={(event) => setForm({ ...form, email: event.target.value })} placeholder="Email" type="email" required />
              <input value={form.mobile} onChange={(event) => setForm({ ...form, mobile: event.target.value.replace(/\D/g, '') })} placeholder="Mobile" required />
              <select value={form.role} onChange={(event) => setForm({ ...form, role: event.target.value as 'ADMIN' | 'VIEWER' })}>
                <option value="VIEWER">VIEWER</option>
                <option value="ADMIN">ADMIN</option>
              </select>
              <input
                value={form.passkey}
                onChange={(event) => setForm({ ...form, passkey: event.target.value.replace(/\D/g, '').slice(0, 6) })}
                placeholder="6-digit passkey"
                inputMode="numeric"
                maxLength={6}
                type="password"
                required
              />
              <button className="primary-button" type="submit" disabled={saving}>
                <UserPlus size={18} />
                {saving ? 'Creating' : 'Create'}
              </button>
            </form>

            <div className="user-table">
              <div className="user-table-heading">
                <Users size={20} />
                <strong>{loading ? 'Loading users' : 'Login users'}</strong>
              </div>
              {users.map((item) => (
                <article className="user-row" key={item.id}>
                  <div>
                    <strong>{item.name}</strong>
                    <span>{item.email} / {item.mobile}</span>
                  </div>
                  <StatusPill label={item.role} tone="neutral" />
                  <StatusPill label={item.status} tone={item.status === 'ACTIVE' ? 'buy' : 'avoid'} />
                  <button className="secondary-button" onClick={() => toggleStatus(item)}>
                    {item.status === 'ACTIVE' ? 'Deactivate' : 'Activate'}
                  </button>
                  <div className="reset-passkey">
                    <KeyRound size={16} />
                    <input
                      value={resetPasskeys[item.id] ?? ''}
                      onChange={(event) => setResetPasskeys({ ...resetPasskeys, [item.id]: event.target.value.replace(/\D/g, '').slice(0, 6) })}
                      placeholder="New passkey"
                      inputMode="numeric"
                      maxLength={6}
                      type="password"
                    />
                    <button className="secondary-button" onClick={() => resetPasskey(item)}>Reset</button>
                  </div>
                </article>
              ))}
            </div>
          </>
        )}
      </section>
    </section>
  );
}
