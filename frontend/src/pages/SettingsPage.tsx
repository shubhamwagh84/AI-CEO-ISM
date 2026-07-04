import { Bot, Database, ExternalLink, KeyRound, LogOut, RefreshCw, Rss, ShieldAlert, SlidersHorizontal, UserPlus, Users } from 'lucide-react';
import { useEffect, useState } from 'react';
import { api } from '../api';
import { useAuth } from '../auth/AuthContext';
import { StatusPill } from '../components/StatusPill';
import { sourceLabel, sourceTone } from '../sourceLabels';
import type { AiAgentRun, AiProviderStatus, AppSetting, LiveScanTestResponse, MarketDataProviderStatus, OfficialAnnouncement, OfficialAnnouncementIngestionStatus, ProductionReadinessStatus, ScanModesResponse, SignalSourceConfiguration, StockCandlesResponse, UserProfile, ZerodhaInstrumentSyncResponse, ZerodhaQuoteResponse } from '../types';

const emptyForm = {
  name: '',
  email: '',
  mobile: '',
  role: 'VIEWER' as 'ADMIN' | 'VIEWER',
  passkey: '',
};

const emptyAnnouncementForm = {
  symbol: '',
  title: '',
  sourceName: 'Manual Official Announcement',
  sourceUrl: '',
  category: 'Announcement',
  summary: '',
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
  const [aiStatus, setAiStatus] = useState<AiProviderStatus | null>(null);
  const [aiRuns, setAiRuns] = useState<AiAgentRun[]>([]);
  const [providerStatus, setProviderStatus] = useState<MarketDataProviderStatus | null>(null);
  const [readinessStatus, setReadinessStatus] = useState<ProductionReadinessStatus | null>(null);
  const [scanModes, setScanModes] = useState<ScanModesResponse | null>(null);
  const [liveScanTest, setLiveScanTest] = useState<LiveScanTestResponse | null>(null);
  const [users, setUsers] = useState<UserProfile[]>([]);
  const [form, setForm] = useState(emptyForm);
  const [resetPasskeys, setResetPasskeys] = useState<Record<string, string>>({});
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [loadingZerodha, setLoadingZerodha] = useState(false);
  const [testingQuote, setTestingQuote] = useState(false);
  const [testingCandles, setTestingCandles] = useState(false);
  const [syncingInstruments, setSyncingInstruments] = useState(false);
  const [clearingSession, setClearingSession] = useState(false);
  const [runningLiveTest, setRunningLiveTest] = useState(false);
  const [quoteResult, setQuoteResult] = useState<ZerodhaQuoteResponse | null>(null);
  const [candleResult, setCandleResult] = useState<StockCandlesResponse | null>(null);
  const [instrumentStatus, setInstrumentStatus] = useState<ZerodhaInstrumentSyncResponse | null>(null);
  const [ingestionStatus, setIngestionStatus] = useState<OfficialAnnouncementIngestionStatus | null>(null);
  const [sourceConfiguration, setSourceConfiguration] = useState<SignalSourceConfiguration | null>(null);
  const [appSettings, setAppSettings] = useState<AppSetting[]>([]);
  const [settingDrafts, setSettingDrafts] = useState<Record<string, string>>({});
  const [settingsFilter, setSettingsFilter] = useState('');
  const [liveTestLimits, setLiveTestLimits] = useState('5');
  const [savingSettingKey, setSavingSettingKey] = useState('');
  const [announcementForm, setAnnouncementForm] = useState(emptyAnnouncementForm);
  const [recentAnnouncements, setRecentAnnouncements] = useState<OfficialAnnouncement[]>([]);
  const [runningIngestion, setRunningIngestion] = useState(false);
  const [savingAnnouncement, setSavingAnnouncement] = useState(false);
  const [loadingAnnouncements, setLoadingAnnouncements] = useState(false);
  const [message, setMessage] = useState('');
  const [error, setError] = useState('');
  const isAdmin = user?.role === 'ADMIN';

  useEffect(() => {
    loadAiStatus();
    loadProviderStatus();
    loadReadinessStatus();
    loadScanModes();
    if (!isAdmin) {
      return;
    }
    loadUsers();
    loadAppSettings();
    loadIngestionStatus();
    loadSourceConfiguration();
  }, [isAdmin]);

  async function loadProviderStatus() {
    setError('');
    try {
      setProviderStatus(await api.marketDataProviderStatus());
      setInstrumentStatus(await api.zerodhaInstrumentStatus('NSE'));
    } catch {
      setError('Unable to load market data provider status.');
    }
  }

  async function loadReadinessStatus() {
    try {
      setReadinessStatus(await api.productionReadiness());
    } catch {
    }
  }

  async function loadScanModes() {
    try {
      setScanModes(await api.scanModes());
    } catch {
    }
  }

  async function loadAiStatus() {
    setError('');
    try {
      setAiStatus(await api.aiProviderStatus());
      if (isAdmin) {
        setAiRuns(await api.recentAiRuns(10));
      }
    } catch {
      setError('Unable to load AI provider status.');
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

  async function loadIngestionStatus() {
    if (!isAdmin) {
      return;
    }
    setError('');
    try {
      setIngestionStatus(await api.announcementIngestionStatus());
    } catch {
      setError('Unable to load official announcement ingestion status.');
    }
  }

  async function loadSourceConfiguration() {
    if (!isAdmin) {
      return;
    }
    setError('');
    try {
      setSourceConfiguration(await api.signalSourceConfiguration());
    } catch {
      setError('Unable to load source configuration status.');
    }
  }

  async function loadAppSettings() {
    if (!isAdmin) {
      return;
    }
    setError('');
    try {
      const settings = await api.listSettings();
      setAppSettings(settings);
      setSettingDrafts(Object.fromEntries(settings.map((item) => [item.key, item.value])));
    } catch {
      setError('Unable to load editable app settings.');
    }
  }

  async function saveAppSetting(item: AppSetting) {
    const value = settingDrafts[item.key] ?? item.value;
    setSavingSettingKey(item.key);
    setError('');
    setMessage('');
    try {
      const updated = await api.updateSetting(item.key, value);
      setAppSettings((current) => current.map((setting) => (setting.key === updated.key ? updated : setting)));
      setSettingDrafts((current) => ({ ...current, [updated.key]: updated.value }));
      setMessage(`${updated.label} saved.`);
    } catch {
      setError('Unable to save setting. Check the allowed value range.');
    } finally {
      setSavingSettingKey('');
    }
  }

  function settingGroup(item: AppSetting) {
    if (item.key.startsWith('signals.options.')) {
      return 'Options Intelligence';
    }
    if (item.key.startsWith('signals.institutional.')) {
      return 'Institutional Flow';
    }
    if (item.key.startsWith('signals.announcements')) {
      return 'Official Announcements';
    }
    if (item.key.startsWith('signals.')) {
      return 'Public Signals';
    }
    if (item.key.startsWith('zerodha.')) {
      return 'Zerodha';
    }
    if (item.key.startsWith('ai.')) {
      return 'AI Controls';
    }
    if (item.key.startsWith('market.')) {
      return 'Market Context';
    }
    return 'Scanner';
  }

  function groupedAppSettings() {
    const normalizedFilter = settingsFilter.trim().toLowerCase();
    const filtered = appSettings.filter((item) => {
      if (!normalizedFilter) {
        return true;
      }
      return [item.key, item.label, item.description, settingGroup(item)]
        .join(' ')
        .toLowerCase()
        .includes(normalizedFilter);
    });
    return filtered.reduce<Record<string, AppSetting[]>>((groups, item) => {
      const group = settingGroup(item);
      return { ...groups, [group]: [...(groups[group] ?? []), item] };
    }, {});
  }

  async function runAnnouncementIngestion() {
    setRunningIngestion(true);
    setError('');
    setMessage('');
    try {
      const run = await api.runAnnouncementIngestion();
      setMessage(run.message);
      await loadIngestionStatus();
    } catch {
      setError('Unable to run official announcement ingestion.');
    } finally {
      setRunningIngestion(false);
    }
  }

  async function loadRecentAnnouncements(symbol = announcementForm.symbol) {
    const normalizedSymbol = symbol.trim().toUpperCase();
    if (!normalizedSymbol) {
      setError('Enter a symbol before loading announcements.');
      return;
    }
    setLoadingAnnouncements(true);
    setError('');
    try {
      setRecentAnnouncements(await api.recentAnnouncements(normalizedSymbol));
      setAnnouncementForm((current) => ({ ...current, symbol: normalizedSymbol }));
    } catch {
      setError('Unable to load recent official announcements.');
    } finally {
      setLoadingAnnouncements(false);
    }
  }

  async function ingestManualAnnouncement(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const normalizedSymbol = announcementForm.symbol.trim().toUpperCase();
    if (!normalizedSymbol || !announcementForm.title.trim()) {
      setError('Symbol and title are required.');
      return;
    }
    setSavingAnnouncement(true);
    setError('');
    setMessage('');
    try {
      await api.ingestManualAnnouncement({
        ...announcementForm,
        symbol: normalizedSymbol,
        sourceStatus: 'official-ingested',
      });
      setMessage(`Official announcement saved for ${normalizedSymbol}.`);
      setAnnouncementForm({ ...emptyAnnouncementForm, symbol: normalizedSymbol });
      await loadRecentAnnouncements(normalizedSymbol);
    } catch {
      setError('Unable to save official announcement.');
    } finally {
      setSavingAnnouncement(false);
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

  async function syncZerodhaInstruments() {
    setSyncingInstruments(true);
    setError('');
    setMessage('');
    try {
      const nse = await api.syncZerodhaInstruments('NSE');
      const nfo = await api.syncZerodhaInstruments('NFO');
      setInstrumentStatus(nfo);
      if (nse.status === 'success' && nfo.status === 'success') {
        setMessage(`Synced ${nse.syncedCount} NSE instruments and ${nfo.syncedCount} NFO instruments.`);
      } else {
        setError(`NSE: ${nse.message} NFO: ${nfo.message}`);
      }
      await loadProviderStatus();
    } catch {
      setError('Unable to sync Zerodha instruments.');
    } finally {
      setSyncingInstruments(false);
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

  async function runLiveScanTest() {
    const limits = liveTestLimits
      .split(',')
      .map((item) => Number.parseInt(item.trim(), 10))
      .filter((item) => Number.isFinite(item) && item > 0);
    if (!limits.length) {
      setError('Enter at least one positive test limit, for example 5 or 5,20,50.');
      return;
    }
    setRunningLiveTest(true);
    setError('');
    setMessage('');
    try {
      const result = await api.runLiveScanTest(limits);
      setLiveScanTest(result);
      setMessage(`Live scan test ${result.status}.`);
      await loadProviderStatus();
    } catch (testError) {
      setError(testError instanceof Error ? testError.message : 'Unable to run live scan test.');
    } finally {
      setRunningLiveTest(false);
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
          <p className="page-subtitle">Manage scanner configuration and admin-created login users.</p>
        </div>
      </div>

      {error ? <div className="inline-error">{error}</div> : null}
      {message ? <div className="inline-success">{message}</div> : null}

      <div className="settings-list">
        <article className="settings-item">
          <Bot size={22} />
          <div>
            <h2>AI provider</h2>
            <p>{aiStatus?.message ?? 'Checking AI provider status...'}</p>
            {aiStatus ? (
              <>
                <div className="provider-status-grid">
                  <span>Provider: {aiStatus.provider}</span>
                  <span>Model: {aiStatus.model}</span>
                  <span>Status: {aiStatus.available ? 'available' : 'deterministic mode'}</span>
                  <span>Last check: {formatDateTime(aiStatus.lastChecked)}</span>
                </div>
                <div className="source-config-symbols">
                  {aiStatus.enabledAgents.map((agent) => (
                    <span key={agent}>{agent}</span>
                  ))}
                </div>
              </>
            ) : null}
          </div>
          <div className="settings-actions">
            <StatusPill label={aiStatus?.available ? 'ai ready' : 'deterministic'} tone={aiStatus?.available ? 'buy' : 'neutral'} />
            <button className="icon-action" onClick={loadAiStatus} aria-label="Refresh AI provider status">
              <RefreshCw size={16} />
            </button>
          </div>
        </article>

        {isAdmin && aiRuns.length ? (
          <article className="settings-item ingestion-card">
            <Bot size={22} />
            <div>
              <h2>Recent AI runs</h2>
              <p>Latest AI calls by agent. Prompts and API keys are not exposed here.</p>
              <div className="ai-run-list">
                {aiRuns.map((run) => (
                  <div className="ai-run-row" key={run.id}>
                    <div>
                      <strong>{run.agentName}</strong>
                      <span>{run.symbol ?? 'CEO'} / {run.promptVersion} / {formatDateTime(run.createdAt)}</span>
                    </div>
                    <StatusPill label={run.status} tone={run.status === 'success' ? 'buy' : run.status.includes('failed') ? 'avoid' : 'watch'} />
                    <span>{run.provider} / {run.model}</span>
                    <p>{run.outputSummary || run.errorMessage || run.inputSummary}</p>
                  </div>
                ))}
              </div>
            </div>
            <div className="settings-actions">
              <button className="icon-action" onClick={loadAiStatus} aria-label="Refresh AI runs">
                <RefreshCw size={16} />
              </button>
            </div>
          </article>
        ) : null}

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
            <button className="secondary-button" onClick={syncZerodhaInstruments} disabled={syncingInstruments || !providerStatus?.zerodhaSessionActive}>
              <RefreshCw size={16} />
              {syncingInstruments ? 'Syncing' : 'Sync Instruments'}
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

        {readinessStatus ? (
          <article className="settings-item ingestion-card">
            <ShieldAlert size={22} />
            <div>
              <h2>Production readiness</h2>
              <p>{readinessStatus.status === 'ready' ? 'Core production checks are clean.' : 'Review these items before production use.'}</p>
              <div className="provider-status-grid">
                <span>Mode: {readinessStatus.productionMode ? 'production' : 'local MVP'}</span>
                <span>Market: {readinessStatus.marketDataProvider}</span>
                <span>AI: {readinessStatus.aiProvider}</span>
                <span>Local properties: {readinessStatus.localPropertySecretsAllowed ? 'allowed' : 'disabled'}</span>
                <span>Checked: {formatDateTime(readinessStatus.checkedAt)}</span>
              </div>
              {readinessStatus.warnings.length ? (
                <div className="settings-warning-list">
                  {readinessStatus.warnings.map((warning) => (
                    <span key={warning}>{warning}</span>
                  ))}
                </div>
              ) : null}
            </div>
            <div className="settings-actions">
              <StatusPill label={readinessStatus.status} tone={readinessStatus.status === 'ready' ? 'buy' : 'watch'} />
              <button className="icon-action" onClick={loadReadinessStatus} aria-label="Refresh production readiness">
                <RefreshCw size={16} />
              </button>
            </div>
          </article>
        ) : null}

        {scanModes ? (
          <article className="settings-item ingestion-card">
            <SlidersHorizontal size={22} />
            <div>
              <h2>Scan modes</h2>
              <p>Intraday is active now. Long-term and future-trend modes remain reserved so future expansion does not disturb the live intraday MVP.</p>
              <div className="scan-mode-list">
                {scanModes.modes.map((mode) => (
                  <div className="scan-mode-row" key={mode.code}>
                    <div>
                      <strong>{mode.label}</strong>
                      <span>{mode.description}</span>
                    </div>
                    <StatusPill label={mode.status} tone={mode.status === 'active' ? 'buy' : 'neutral'} />
                  </div>
                ))}
              </div>
            </div>
            <div className="settings-actions">
              <button className="icon-action" onClick={loadScanModes} aria-label="Refresh scan modes">
                <RefreshCw size={16} />
              </button>
            </div>
          </article>
        ) : null}

        {isAdmin ? (
          <article className="settings-item ingestion-card">
            <RefreshCw size={22} />
            <div>
              <h2>Live scan test suite</h2>
              <p>Run controlled top-N live scans to measure Zerodha speed, result count, and API stability.</p>
              <div className="live-test-form">
                <input
                  value={liveTestLimits}
                  onChange={(event) => setLiveTestLimits(event.target.value.replace(/[^0-9,]/g, ''))}
                  placeholder="5,20,50"
                  inputMode="numeric"
                />
                <button className="secondary-button" onClick={runLiveScanTest} disabled={runningLiveTest || !providerStatus?.zerodhaSessionActive}>
                  <RefreshCw size={16} />
                  {runningLiveTest ? 'Running' : 'Run Test'}
                </button>
              </div>
              {liveScanTest ? (
                <div className="live-test-results">
                  {liveScanTest.runs.map((run) => (
                    <div className="live-test-row" key={`${run.limit}-${run.scanId ?? run.status}`}>
                      <StatusPill label={run.status} tone={run.status === 'completed' ? 'buy' : 'avoid'} />
                      <span>Top {run.limit}</span>
                      <span>{run.resultCount} results</span>
                      <span>{run.stocksScanned} scanned</span>
                      <span>{Math.round(run.durationMs / 1000)} sec</span>
                      <span>{run.error ?? run.scanId ?? '-'}</span>
                    </div>
                  ))}
                </div>
              ) : null}
            </div>
          </article>
        ) : null}

        {instrumentStatus ? (
          <article className="settings-item">
            <Database size={22} />
            <div>
              <h2>Zerodha instrument master</h2>
              <p>{instrumentStatus.message}</p>
              <div className="provider-status-grid">
                <span>Exchange: {instrumentStatus.exchange}</span>
                <span>Status: {instrumentStatus.status}</span>
                <span>Rows: {instrumentStatus.syncedCount}</span>
                <span>Synced: {formatDateTime(instrumentStatus.syncedAt)}</span>
              </div>
            </div>
            <StatusPill label={instrumentStatus.status} tone={instrumentStatus.status === 'ready' || instrumentStatus.status === 'success' ? 'buy' : 'neutral'} />
          </article>
        ) : null}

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

        <article className="settings-item">
          <SlidersHorizontal size={22} />
          <div>
            <h2>Scan universe</h2>
            <p>Current Zerodha universe and scan pacing are controlled by live provider settings and editable guardrails.</p>
          </div>
          <strong>NSE liquid</strong>
        </article>

        <article className="settings-item">
          <ShieldAlert size={22} />
          <div>
            <h2>Risk disclaimer</h2>
            <p>Recommendations are educational analysis only and do not place trades.</p>
          </div>
          <strong>enabled</strong>
        </article>

        {isAdmin ? (
          <article className="settings-item ingestion-card">
            <SlidersHorizontal size={22} />
            <div>
              <h2>Editable app settings</h2>
              <p>Safe non-secret values are stored in the database so admins can tune them without exposing API keys or broker secrets.</p>
              <div className="settings-filter-row">
                <input
                  value={settingsFilter}
                  onChange={(event) => setSettingsFilter(event.target.value)}
                  placeholder="Filter settings by institutional, Zerodha, AI, source..."
                />
                <span>{appSettings.length} settings</span>
              </div>
              <div className="editable-settings-list">
                {Object.entries(groupedAppSettings()).map(([group, settings]) => (
                  <div className="editable-settings-group" key={group}>
                    <div className="editable-settings-group-title">
                      <strong>{group}</strong>
                      <span>{settings.length}</span>
                    </div>
                    {settings.map((item) => (
                      <div className="editable-setting-row" key={item.key}>
                        <div>
                          <strong>{item.label}</strong>
                          <span>{item.description}</span>
                          <small>{item.key}</small>
                        </div>
                        <input
                          className={item.valueType === 'text' ? 'wide-setting-input' : undefined}
                          value={settingDrafts[item.key] ?? item.value}
                          inputMode={item.valueType === 'integer' ? 'numeric' : 'text'}
                          onChange={(event) => setSettingDrafts({ ...settingDrafts, [item.key]: event.target.value })}
                          disabled={!item.editable || savingSettingKey === item.key}
                        />
                        <button className="secondary-button" onClick={() => saveAppSetting(item)} disabled={!item.editable || savingSettingKey === item.key}>
                          {savingSettingKey === item.key ? 'Saving' : 'Save'}
                        </button>
                      </div>
                    ))}
                  </div>
                ))}
                {!Object.keys(groupedAppSettings()).length ? (
                  <div className="editable-setting-empty">No settings match this filter.</div>
                ) : null}
              </div>
            </div>
            <div className="settings-actions">
              <button className="icon-action" onClick={loadAppSettings} aria-label="Refresh editable app settings">
                <RefreshCw size={16} />
              </button>
            </div>
          </article>
        ) : null}

        {isAdmin ? (
          <article className="settings-item ingestion-card">
            <Rss size={22} />
            <div>
              <h2>Source configuration</h2>
              <p>{sourceConfiguration?.readinessMessage ?? 'Checking source configuration readiness...'}</p>
              <div className="provider-status-grid">
                <span>News RSS: {sourceConfiguration?.newsRssConfigured ? 'configured' : 'not configured'}</span>
                <span>Research RSS: {sourceConfiguration?.researchRssConfigured ? 'configured' : 'not configured'}</span>
                <span>Social RSS: {sourceConfiguration?.socialRssConfigured ? 'configured' : 'not configured'}</span>
                <span>Announcement RSS: {sourceConfiguration?.announcementRssConfigured ? 'configured' : 'not configured'}</span>
                <span>Freshness: {sourceConfiguration?.announcementFreshnessHours ?? 72} hrs</span>
                <span>Ingestion: {sourceConfiguration?.announcementIngestionEnabled ? 'enabled' : 'disabled'}</span>
                <span>Delay: {sourceConfiguration?.announcementIngestionDelayMinutes ?? 30} min</span>
                <span>Symbols: {sourceConfiguration?.announcementIngestionSymbols.length ?? 0}</span>
                <span>News cap: {sourceConfiguration?.newsMaxSourceChecks ?? 0}</span>
                <span>Research cap: {sourceConfiguration?.researchMaxSourceChecks ?? 0}</span>
                <span>Social cap: {sourceConfiguration?.socialMaxSourceChecks ?? 0}</span>
              </div>
              {sourceConfiguration?.announcementIngestionSymbols.length ? (
                <div className="source-config-symbols">
                  {sourceConfiguration.announcementIngestionSymbols.map((item) => (
                    <span key={item}>{item}</span>
                  ))}
                </div>
              ) : null}
            </div>
            <div className="settings-actions">
              <StatusPill
                label={sourceConfiguration?.announcementRssConfigured && sourceConfiguration.announcementIngestionSymbols.length ? 'source ready' : 'needs config'}
                tone={sourceConfiguration?.announcementRssConfigured && sourceConfiguration.announcementIngestionSymbols.length ? 'buy' : 'watch'}
              />
              <button className="icon-action" onClick={loadSourceConfiguration} aria-label="Refresh source configuration">
                <RefreshCw size={16} />
              </button>
            </div>
          </article>
        ) : null}

        {isAdmin ? (
          <article className="settings-item ingestion-card">
            <Rss size={22} />
            <div>
              <h2>Official announcement ingestion</h2>
              <p>{ingestionStatus?.latestRun?.message ?? 'Scheduled collection is ready, but no run has been recorded yet.'}</p>
              <div className="provider-status-grid">
                <span>Schedule: {ingestionStatus?.enabled ? 'enabled' : 'disabled'}</span>
                <span>Delay: {ingestionStatus?.fixedDelayMinutes ?? 30} min</span>
                <span>Symbols: {ingestionStatus?.configuredSymbols.length ?? 0}</span>
                <span>Running: {ingestionStatus?.running ? 'yes' : 'no'}</span>
                <span>Latest: {ingestionStatus?.latestRun?.status ?? 'none'}</span>
                <span>Checked: {ingestionStatus?.latestRun?.symbolsChecked ?? 0}</span>
                <span>Ingested: {ingestionStatus?.latestRun?.announcementsIngested ?? 0}</span>
                <span>Last run: {formatDateTime(ingestionStatus?.latestRun?.startedAt)}</span>
              </div>

              {ingestionStatus?.recentRuns.length ? (
                <div className="ingestion-runs">
                  {ingestionStatus.recentRuns.slice(0, 5).map((run) => (
                    <div className="ingestion-run" key={run.runId}>
                      <StatusPill
                        label={run.status}
                        tone={run.status === 'success' ? 'buy' : run.status === 'failed' ? 'avoid' : 'neutral'}
                      />
                      <span>{run.triggerType}</span>
                      <span>{formatDateTime(run.startedAt)}</span>
                      <span>{run.symbolsChecked} checked</span>
                      <span>{run.announcementsIngested} ingested</span>
                    </div>
                  ))}
                </div>
              ) : null}
            </div>
            <div className="settings-actions">
              <StatusPill label={ingestionStatus?.enabled ? 'scheduled' : 'manual'} tone={ingestionStatus?.enabled ? 'buy' : 'neutral'} />
              <button className="secondary-button" onClick={runAnnouncementIngestion} disabled={runningIngestion || ingestionStatus?.running}>
                <RefreshCw size={16} />
                {runningIngestion ? 'Running' : 'Run Now'}
              </button>
              <button className="icon-action" onClick={loadIngestionStatus} aria-label="Refresh ingestion status">
                <RefreshCw size={16} />
              </button>
            </div>
          </article>
        ) : null}

        {isAdmin ? (
          <article className="settings-item ingestion-card">
            <Rss size={22} />
            <div>
              <h2>Manual official announcement</h2>
              <p>Official announcements are retained as future scope; the active intraday Catalyst uses news only for speed.</p>

              <form className="announcement-form" onSubmit={ingestManualAnnouncement}>
                <input
                  value={announcementForm.symbol}
                  onChange={(event) => setAnnouncementForm({ ...announcementForm, symbol: event.target.value.toUpperCase().replace(/[^A-Z0-9]/g, '') })}
                  placeholder="Symbol"
                  required
                />
                <input
                  value={announcementForm.title}
                  onChange={(event) => setAnnouncementForm({ ...announcementForm, title: event.target.value })}
                  placeholder="Announcement title"
                  required
                />
                <input
                  value={announcementForm.sourceName}
                  onChange={(event) => setAnnouncementForm({ ...announcementForm, sourceName: event.target.value })}
                  placeholder="Source name"
                />
                <input
                  value={announcementForm.sourceUrl}
                  onChange={(event) => setAnnouncementForm({ ...announcementForm, sourceUrl: event.target.value })}
                  placeholder="Source URL"
                />
                <input
                  value={announcementForm.category}
                  onChange={(event) => setAnnouncementForm({ ...announcementForm, category: event.target.value })}
                  placeholder="Category"
                />
                <textarea
                  value={announcementForm.summary}
                  onChange={(event) => setAnnouncementForm({ ...announcementForm, summary: event.target.value })}
                  placeholder="Short summary"
                  rows={3}
                />
                <div className="announcement-form-actions">
                  <button className="primary-button" type="submit" disabled={savingAnnouncement}>
                    {savingAnnouncement ? 'Saving' : 'Save Announcement'}
                  </button>
                  <button className="secondary-button" type="button" onClick={() => loadRecentAnnouncements()} disabled={loadingAnnouncements}>
                    <RefreshCw size={16} />
                    {loadingAnnouncements ? 'Loading' : 'Load Recent'}
                  </button>
                </div>
              </form>

              {recentAnnouncements.length ? (
                <div className="announcement-list">
                  {recentAnnouncements.slice(0, 5).map((announcement) => (
                    <article className="announcement-row" key={announcement.id}>
                      <div>
                        <strong>{announcement.symbol} / {announcement.title}</strong>
                        <span>{announcement.sourceName} / {formatDateTime(announcement.publishedAt)}</span>
                        <p>{announcement.summary}</p>
                      </div>
                      <StatusPill label={sourceLabel(announcement.sourceStatus)} tone={sourceTone(announcement.sourceStatus)} />
                    </article>
                  ))}
                </div>
              ) : null}
            </div>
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
                    <span>{item.email} · {item.mobile}</span>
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
