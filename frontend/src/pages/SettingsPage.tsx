import { Database, ExternalLink, LogOut, RefreshCw, Trash2 } from 'lucide-react';
import { useEffect, useState } from 'react';
import { api } from '../api';
import { useAuth } from '../auth/AuthContext';
import { StatusPill } from '../components/StatusPill';
import { sourceLabel, sourceTone } from '../sourceLabels';
import type { MarketDataProviderStatus, StockCandlesResponse, ZerodhaQuoteResponse } from '../types';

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
  const [loadingZerodha, setLoadingZerodha] = useState(false);
  const [testingQuote, setTestingQuote] = useState(false);
  const [testingCandles, setTestingCandles] = useState(false);
  const [clearingSession, setClearingSession] = useState(false);
  const [resettingLocalData, setResettingLocalData] = useState(false);
  const [quoteResult, setQuoteResult] = useState<ZerodhaQuoteResponse | null>(null);
  const [candleResult, setCandleResult] = useState<StockCandlesResponse | null>(null);
  const [message, setMessage] = useState('');
  const [error, setError] = useState('');
  const isAdmin = user?.role === 'ADMIN';

  useEffect(() => {
    loadProviderStatus();
  }, []);

  async function loadProviderStatus() {
    setError('');
    try {
      setProviderStatus(await api.marketDataProviderStatus());
    } catch {
      setError('Unable to load market data provider status.');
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

  async function resetLocalData() {
    const confirmed = window.confirm('Reset local data stored in this browser? This will clear localStorage, sessionStorage, browser caches, and local IndexedDB data for this app.');
    if (!confirmed) {
      return;
    }

    setResettingLocalData(true);
    setError('');
    setMessage('');
    try {
      window.localStorage.clear();
      window.sessionStorage.clear();

      if ('caches' in window) {
        const cacheNames = await window.caches.keys();
        await Promise.all(cacheNames.map((cacheName) => window.caches.delete(cacheName)));
      }

      const browserIndexedDb = window.indexedDB as IDBFactory & {
        databases?: () => Promise<Array<{ name?: string }>>;
      };
      if (browserIndexedDb?.databases) {
        const databases = await browserIndexedDb.databases();
        await Promise.all(
          databases
            .map((database) => database.name)
            .filter((name): name is string => Boolean(name))
            .map(
              (name) =>
                new Promise<void>((resolve) => {
                  const request = window.indexedDB.deleteDatabase(name);
                  request.onsuccess = () => resolve();
                  request.onerror = () => resolve();
                  request.onblocked = () => resolve();
                }),
            ),
        );
      }

      setQuoteResult(null);
      setCandleResult(null);
      setMessage('Local browser data reset successfully.');
    } catch {
      setError('Unable to reset all local browser data.');
    } finally {
      setResettingLocalData(false);
    }
  }

  return (
    <section className="page">
      <div className="page-header">
        <div>
          <p className="eyebrow">Configuration</p>
          <h1>Settings</h1>
          <p className="page-subtitle">Manage live market-data access and local browser data.</p>
        </div>
      </div>

      {error ? <div className="inline-error">{error}</div> : null}
      {message ? <div className="inline-success">{message}</div> : null}

      <div className="settings-list">
        <article className="settings-item">
          <Trash2 size={22} />
          <div>
            <h2>Reset local data</h2>
            <p>Clear this browser&apos;s saved app data, temporary caches, and local database storage.</p>
          </div>
          <div className="settings-actions">
            <button className="danger-button" onClick={resetLocalData} disabled={resettingLocalData}>
              <Trash2 size={16} />
              {resettingLocalData ? 'Resetting' : 'Reset Data'}
            </button>
          </div>
        </article>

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

    </section>
  );
}
