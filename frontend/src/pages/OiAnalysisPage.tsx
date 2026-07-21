import { BarChart3, Bot, Clipboard, Eye, ListFilter, Save, X } from 'lucide-react';
import { useEffect, useMemo, useState } from 'react';
import { api } from '../api';
import type { OiTrendAiResponse } from '../types';

type SortMode = 'percent' | 'position';
const OI_ANALYSIS_CACHE_KEY = 'ai-ceo-ism-oi-analysis-cache';

type OiRow = {
  symbol: string;
  latestOi: number;
  previousOi: number;
  changeInOi: number;
  changePercent: number;
  volume: number | null;
  futuresValue: number | null;
  optionsValue: number | null;
  premiumValue: number | null;
  totalValue: number | null;
  underlyingValue: number | null;
};

type OiAnalysisCache = {
  savedForDate: string;
  savedAt: string;
  rawJson?: string;
  rows: OiRow[];
  snapshots?: OiAnalysisSnapshot[];
  sortMode: SortMode;
};

type OiAnalysisSnapshot = {
  savedAt: string;
  rows: OiRow[];
};

type RankedOiRow = OiRow & {
  rank: number;
  rankPath: number[];
  previousReportChangePercent: number | null;
  reportChangePercentDelta: number | null;
};

function todayKey() {
  const now = new Date();
  const month = String(now.getMonth() + 1).padStart(2, '0');
  const day = String(now.getDate()).padStart(2, '0');
  return `${now.getFullYear()}-${month}-${day}`;
}

function formatDateTime(value?: string | null) {
  if (!value) {
    return '-';
  }
  return new Intl.DateTimeFormat('en-IN', {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(new Date(value));
}

function readCachedOiAnalysis() {
  const storages = [window.localStorage, window.sessionStorage];
  try {
    for (const storage of storages) {
      const raw = storage.getItem(OI_ANALYSIS_CACHE_KEY);
      if (!raw) {
        continue;
      }
      const cache = JSON.parse(raw) as OiAnalysisCache;
      if (cache.savedForDate !== todayKey()) {
        storage.removeItem(OI_ANALYSIS_CACHE_KEY);
        continue;
      }
      return cache;
    }
    return null;
  } catch {
    window.localStorage.removeItem(OI_ANALYSIS_CACHE_KEY);
    window.sessionStorage.removeItem(OI_ANALYSIS_CACHE_KEY);
    return null;
  }
}

function cacheOiAnalysis(cache: OiAnalysisCache, rawJson: string) {
  const compactCache: OiAnalysisCache = { ...cache, rawJson: undefined };
  const fullCache: OiAnalysisCache = { ...cache, rawJson };
  let saved = false;
  try {
    window.localStorage.setItem(OI_ANALYSIS_CACHE_KEY, JSON.stringify(fullCache));
    saved = true;
  } catch {
    try {
      window.localStorage.setItem(OI_ANALYSIS_CACHE_KEY, JSON.stringify(compactCache));
      saved = true;
    } catch {
      window.localStorage.removeItem(OI_ANALYSIS_CACHE_KEY);
    }
  }
  try {
    window.sessionStorage.setItem(OI_ANALYSIS_CACHE_KEY, JSON.stringify(saved ? fullCache : compactCache));
  } catch {
    try {
      window.sessionStorage.setItem(OI_ANALYSIS_CACHE_KEY, JSON.stringify(compactCache));
    } catch {
      window.sessionStorage.removeItem(OI_ANALYSIS_CACHE_KEY);
    }
  }
}

function clearExpiredOiAnalysis() {
  void readCachedOiAnalysis();
}

function formatNumber(value?: number | null) {
  if (value == null || Number.isNaN(value)) {
    return '-';
  }
  return value.toLocaleString('en-IN', { maximumFractionDigits: 2 });
}

function formatPercent(value?: number | null) {
  if (value == null || Number.isNaN(value)) {
    return '-';
  }
  const sign = value > 0 ? '+' : '';
  return `${sign}${value.toFixed(2)}%`;
}

function rankRows(rows: OiRow[], sortMode: SortMode) {
  const sorted = [...rows].sort((left, right) => {
    if (sortMode === 'percent') {
      return Math.abs(right.changePercent) - Math.abs(left.changePercent) || left.symbol.localeCompare(right.symbol);
    }
    return Math.abs(right.changeInOi) - Math.abs(left.changeInOi) || left.symbol.localeCompare(right.symbol);
  });
  return new Map(sorted.map((row, index) => [row.symbol, index + 1]));
}

function sortRows(rows: OiRow[], sortMode: SortMode) {
  return [...rows].sort((left, right) => {
    if (sortMode === 'percent') {
      return Math.abs(right.changePercent) - Math.abs(left.changePercent) || left.symbol.localeCompare(right.symbol);
    }
    return Math.abs(right.changeInOi) - Math.abs(left.changeInOi) || left.symbol.localeCompare(right.symbol);
  });
}

function buildRankedRows(rows: OiRow[], snapshots: OiAnalysisSnapshot[], sortMode: SortMode): RankedOiRow[] {
  const currentRanks = rankRows(rows, sortMode);
  const snapshotRanks = snapshots.map((snapshot) => rankRows(snapshot.rows, sortMode));
  const previousSnapshot = snapshots.length > 1 ? snapshots[snapshots.length - 2] : null;
  const previousRows = new Map((previousSnapshot?.rows ?? []).map((row) => [row.symbol, row]));
  return sortRows(rows, sortMode).map((row) => {
    const previousRow = previousRows.get(row.symbol);
    return {
      ...row,
      rank: currentRanks.get(row.symbol) ?? 0,
      rankPath: snapshotRanks.map((ranks) => ranks.get(row.symbol)).filter((rank): rank is number => rank != null),
      previousReportChangePercent: previousRow?.changePercent ?? null,
      reportChangePercentDelta: previousRow ? row.changePercent - previousRow.changePercent : null,
    };
  });
}

function formatRankPath(path: number[]) {
  return path.length ? path.join(' -> ') : '-';
}

function numberValue(value: unknown) {
  if (typeof value === 'number' && Number.isFinite(value)) {
    return value;
  }
  if (typeof value === 'string') {
    const parsed = Number(value.replace(/,/g, '').trim());
    return Number.isFinite(parsed) ? parsed : null;
  }
  return null;
}

function stringValue(value: unknown) {
  return typeof value === 'string' ? value.trim().toUpperCase().replace(/^NSE:/, '').replace(/-EQ$/, '') : '';
}

function objectValue(value: unknown): Record<string, unknown> | null {
  return value && typeof value === 'object' && !Array.isArray(value) ? value as Record<string, unknown> : null;
}

function findRows(value: unknown): Record<string, unknown>[] {
  if (Array.isArray(value)) {
    return value.flatMap(findRows);
  }
  const object = objectValue(value);
  if (!object) {
    return [];
  }
  const hasSymbol = ['symbol', 'tradingSymbol', 'underlyingSymbol', 'underlying'].some((key) => stringValue(object[key]));
  const hasOi = ['latestOI', 'latestOi', 'latest_oi', 'oi', 'openInterest'].some((key) => numberValue(object[key]) != null);
  const direct = hasSymbol && hasOi ? [object] : [];
  const nested = Object.values(object).flatMap(findRows);
  return [...direct, ...nested];
}

function toOiRow(row: Record<string, unknown>): OiRow | null {
  const symbol = stringValue(row.symbol) || stringValue(row.tradingSymbol) || stringValue(row.underlyingSymbol) || stringValue(row.underlying);
  const latestOi = numberValue(row.latestOI) ?? numberValue(row.latestOi) ?? numberValue(row.latest_oi) ?? numberValue(row.oi) ?? numberValue(row.openInterest);
  const previousOi = numberValue(row.prevOI) ?? numberValue(row.previousOI) ?? numberValue(row.prevOi) ?? numberValue(row.previousOi);
  const changeInOi = numberValue(row.changeInOI) ?? numberValue(row.changeInOi) ?? numberValue(row.oiChange);
  if (!symbol || latestOi == null) {
    return null;
  }
  const resolvedPrevious = previousOi ?? (changeInOi == null ? 0 : latestOi - changeInOi);
  const resolvedChange = changeInOi ?? latestOi - resolvedPrevious;
  const computedPercent = resolvedPrevious > 0 ? (resolvedChange / resolvedPrevious) * 100 : 0;
  const changePercent = numberValue(row.avgInOI) ?? numberValue(row.changePercent) ?? numberValue(row.oiChangePercent) ?? computedPercent;
  return {
    symbol,
    latestOi,
    previousOi: resolvedPrevious,
    changeInOi: resolvedChange,
    changePercent,
    volume: numberValue(row.volume),
    futuresValue: numberValue(row.futValue) ?? numberValue(row.futureValue),
    optionsValue: numberValue(row.optValue) ?? numberValue(row.optionValue),
    premiumValue: numberValue(row.premValue) ?? numberValue(row.premiumValue),
    totalValue: numberValue(row.total) ?? numberValue(row.totalValue),
    underlyingValue: numberValue(row.underlyingValue),
  };
}

function analyze(rawJson: string) {
  const parsed = JSON.parse(rawJson);
  const unique = new Map<string, OiRow>();
  for (const candidate of findRows(parsed)) {
    const row = toOiRow(candidate);
    if (row && !unique.has(row.symbol)) {
      unique.set(row.symbol, row);
    }
  }
  return Array.from(unique.values());
}

function buildupLabel(row: OiRow) {
  if (row.changeInOi > 0) return 'OI buildup';
  if (row.changeInOi < 0) return 'OI unwinding';
  return 'Flat OI';
}

function valueMix(row: OiRow) {
  const parts = [
    row.futuresValue != null ? `Fut ${formatNumber(row.futuresValue)}` : '',
    row.optionsValue != null ? `Opt ${formatNumber(row.optionsValue)}` : '',
    row.premiumValue != null ? `Prem ${formatNumber(row.premiumValue)}` : '',
    row.totalValue != null ? `Total ${formatNumber(row.totalValue)}` : '',
  ].filter(Boolean);
  return parts.length ? parts.join(' | ') : '-';
}

export function OiAnalysisPage() {
  const [rawJson, setRawJson] = useState('');
  const [rows, setRows] = useState<OiRow[]>([]);
  const [snapshots, setSnapshots] = useState<OiAnalysisSnapshot[]>([]);
  const [sortMode, setSortMode] = useState<SortMode>('percent');
  const [error, setError] = useState('');
  const [savedAt, setSavedAt] = useState('');
  const [activeRow, setActiveRow] = useState<RankedOiRow | null>(null);
  const [aiLoadingSymbol, setAiLoadingSymbol] = useState('');
  const [aiError, setAiError] = useState('');
  const [activeAi, setActiveAi] = useState<OiTrendAiResponse | null>(null);

  useEffect(() => {
    const cache = readCachedOiAnalysis();
    if (cache) {
      const restoredSnapshots = cache.snapshots?.length ? cache.snapshots : [{ savedAt: cache.savedAt, rows: cache.rows }];
      setRawJson(cache.rawJson ?? '');
      setRows(cache.rows);
      setSnapshots(restoredSnapshots);
      setSortMode(cache.sortMode);
      setSavedAt(cache.savedAt);
    } else {
      api.latestOiAnalysis().then((snapshot) => {
        if (!snapshot.rows.length || !snapshot.savedAt) {
          return;
        }
        setRows(snapshot.rows);
        setSnapshots([{ savedAt: snapshot.savedAt, rows: snapshot.rows }]);
        setSavedAt(snapshot.savedAt);
      }).catch(() => {
        // Browser cache remains the primary UX restore path; backend restore is best-effort.
      });
    }
    const interval = window.setInterval(clearExpiredOiAnalysis, 60 * 1000);
    return () => window.clearInterval(interval);
  }, []);

  const rankedRows = useMemo(() => buildRankedRows(rows, snapshots, sortMode), [rows, snapshots, sortMode]);
  const sortedRows = rankedRows;

  const topPercent = useMemo(() => [...rows].sort((left, right) => Math.abs(right.changePercent) - Math.abs(left.changePercent)).slice(0, 5), [rows]);
  const topPosition = useMemo(() => [...rows].sort((left, right) => Math.abs(right.changeInOi) - Math.abs(left.changeInOi)).slice(0, 5), [rows]);

  async function handleAnalyze() {
    setError('');
    try {
      const nextRows = analyze(rawJson);
      if (!nextRows.length) {
        setRows([]);
        setSnapshots([]);
        setSavedAt('');
        window.localStorage.removeItem(OI_ANALYSIS_CACHE_KEY);
        window.sessionStorage.removeItem(OI_ANALYSIS_CACHE_KEY);
        setError('No OI rows found. JSON should include symbol and latestOI/openInterest fields.');
        return;
      }
      setRows(nextRows);
      const nextSavedAt = new Date().toISOString();
      const existingCache = readCachedOiAnalysis();
      const previousSnapshots = existingCache?.snapshots?.length
        ? existingCache.snapshots
        : rows.length && savedAt
          ? [{ savedAt, rows }]
          : [];
      const nextSnapshots = [...previousSnapshots, { savedAt: nextSavedAt, rows: nextRows }].slice(-20);
      setSnapshots(nextSnapshots);
      setSavedAt(nextSavedAt);
      cacheOiAnalysis({
        savedForDate: todayKey(),
        savedAt: nextSavedAt,
        rows: nextRows,
        snapshots: nextSnapshots,
        sortMode,
      }, rawJson);
      try {
        await api.saveOiAnalysis({ rawJson, rows: nextRows });
      } catch (saveError) {
        setError(saveError instanceof Error ? `OI analyzed locally, but backend save failed: ${saveError.message}` : 'OI analyzed locally, but backend save failed.');
      }
    } catch (parseError) {
      setRows([]);
      setSnapshots([]);
      setSavedAt('');
      setError(parseError instanceof Error ? parseError.message : 'Invalid JSON.');
    }
  }

  function handleSortModeChange(nextSortMode: SortMode) {
    setSortMode(nextSortMode);
    const cache = readCachedOiAnalysis();
    if (cache) {
      cacheOiAnalysis({ ...cache, sortMode: nextSortMode }, cache.rawJson ?? rawJson);
    }
  }

  async function copySymbols() {
    await navigator.clipboard.writeText(sortedRows.map((row) => row.symbol).join(','));
  }

  async function analyzeRowWithAi(row: RankedOiRow) {
    setAiLoadingSymbol(row.symbol);
    setAiError('');
    try {
      const response = await api.analyzeOiTrend({
        symbol: row.symbol,
        currentPrice: row.underlyingValue,
        latestOi: Math.round(row.latestOi),
        previousOi: Math.round(row.previousOi),
        changeInOi: Math.round(row.changeInOi),
        changePercent: row.changePercent,
        volume: row.volume == null ? null : Math.round(row.volume),
        futuresValue: row.futuresValue,
        optionsValue: row.optionsValue,
        premiumValue: row.premiumValue,
        totalValue: row.totalValue,
        underlyingValue: row.underlyingValue,
        rank: row.rank,
        rankPath: formatRankPath(row.rankPath),
        previousReportChangePercent: row.previousReportChangePercent,
        reportChangePercentDelta: row.reportChangePercentDelta,
      });
      setActiveAi(response);
    } catch (exception) {
      setAiError(exception instanceof Error ? exception.message : 'Unable to analyze OI with AI.');
    } finally {
      setAiLoadingSymbol('');
    }
  }

  return (
    <section className="page">
      <div className="page-header">
        <div>
          <p className="eyebrow">OI Intelligence</p>
          <h1>Open interest trend analysis</h1>
          <p className="page-subtitle">Paste OI JSON to rank stocks by OI percentage change and absolute position change.</p>
          <p className="oi-note">This page saves today&apos;s latest analyzed OI snapshot in this browser and automatically clears it after the day changes.</p>
        </div>
      </div>

      {error ? <div className="inline-error"><span>{error}</span></div> : null}
      {aiError ? <div className="inline-error"><span>{aiError}</span></div> : null}

      <section className="oi-input-panel">
        <label className="deal-json-field">
          <span>Paste OI JSON</span>
          <textarea
            value={rawJson}
            onChange={(event) => setRawJson(event.target.value)}
            placeholder='{"data":[{"symbol":"RELIANCE","latestOI":100000,"prevOI":80000,"changeInOI":20000,"avgInOI":25,"volume":1000000}]}'
          />
        </label>
        <div className="oi-action-row">
          <button className="primary-button" onClick={handleAnalyze} disabled={!rawJson.trim()}>
            <Save size={18} />
            Analyze OI
          </button>
          <button className="secondary-button" onClick={copySymbols} disabled={!sortedRows.length}>
            <Clipboard size={18} />
            Copy symbols
          </button>
        </div>
        {savedAt ? <p className="oi-cache-note">Saved latest analysis at {formatDateTime(savedAt)}. It will auto-delete after today ends.</p> : null}
      </section>

      <div className="metrics-grid">
        <article className="metric-card">
          <span>Unique symbols</span>
          <strong>{rows.length}</strong>
          <small>All analyzed rows shown below</small>
        </article>
        <article className="metric-card">
          <span>Top OI %</span>
          <strong>{topPercent[0]?.symbol ?? '-'}</strong>
          <small>{formatPercent(topPercent[0]?.changePercent)}</small>
        </article>
        <article className="metric-card">
          <span>Saved reports today</span>
          <strong>{snapshots.length}</strong>
          <small>Rank path compares each saved analysis</small>
        </article>
      </div>

      <section className="oi-top-grid">
        <TopList title="Top 5 OI Percentage" rows={topPercent} mode="percent" />
        <TopList title="Top 5 Position Change" rows={topPosition} mode="position" />
      </section>

      <section className="oi-results-panel">
        <div className="section-title">
          <div>
            <h2>Ranked OI stocks</h2>
            <span>{sortMode === 'percent' ? 'All stocks sorted by absolute OI % change' : 'All stocks sorted by absolute OI position change'}</span>
          </div>
          <div className="position-side-toggle">
            <button className={sortMode === 'percent' ? 'filter active' : 'filter'} onClick={() => handleSortModeChange('percent')}>
              <ListFilter size={16} />
              Sort by OI %
            </button>
            <button className={sortMode === 'position' ? 'filter active' : 'filter'} onClick={() => handleSortModeChange('position')}>
              <BarChart3 size={16} />
              Sort by position
            </button>
          </div>
        </div>

        {sortedRows.length ? (
          <div className="table-wrap oi-table-wrap">
            <table className="oi-table">
              <thead>
                <tr>
                  <th>Stock</th>
                  <th>Rank</th>
                  <th>Current price</th>
                  <th>OI %</th>
                  <th>Vs prev report</th>
                  <th>Rank path</th>
                  <th>Volume</th>
                  <th>Value mix</th>
                  <th>Signal</th>
                  <th>AI</th>
                  <th>View</th>
                </tr>
              </thead>
              <tbody>
                {sortedRows.map((row) => (
                  <tr key={row.symbol}>
                    <td><strong>{row.symbol}</strong></td>
                    <td>#{row.rank}</td>
                    <td>{formatNumber(row.underlyingValue)}</td>
                    <td className={row.changePercent >= 0 ? 'positive-text' : 'negative-text'}>{formatPercent(row.changePercent)}</td>
                    <td className={(row.reportChangePercentDelta ?? 0) >= 0 ? 'positive-text' : 'negative-text'}>
                      {row.reportChangePercentDelta == null ? '-' : formatPercent(row.reportChangePercentDelta)}
                    </td>
                    <td className="oi-rank-path">{formatRankPath(row.rankPath)}</td>
                    <td>{formatNumber(row.volume)}</td>
                    <td className="oi-value-mix">{valueMix(row)}</td>
                    <td>{buildupLabel(row)}</td>
                    <td>
                      <button
                        className="secondary-button compact-button"
                        onClick={() => analyzeRowWithAi(row)}
                        disabled={aiLoadingSymbol === row.symbol}
                      >
                        <Bot size={16} />
                        {aiLoadingSymbol === row.symbol ? 'Asking' : 'Ask AI'}
                      </button>
                    </td>
                    <td>
                      <button className="icon-action" onClick={() => setActiveRow(row)} aria-label={`View ${row.symbol} OI details`}>
                        <Eye size={17} />
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : (
          <div className="empty-state">
            <h2>No OI data yet</h2>
            <p>Paste JSON and click Analyze OI to see top changing positions.</p>
          </div>
        )}
      </section>
      {activeRow ? <OiDetailModal row={activeRow} onClose={() => setActiveRow(null)} /> : null}
      {activeAi ? <OiAiModal analysis={activeAi} onClose={() => setActiveAi(null)} /> : null}
    </section>
  );
}

function TopList({ title, rows, mode }: { title: string; rows: OiRow[]; mode: SortMode }) {
  return (
    <article className="oi-top-card">
      <h2>{title}</h2>
      {rows.length ? rows.map((row, index) => (
        <div className="oi-top-row" key={`${title}-${row.symbol}`}>
          <span>{index + 1}</span>
          <strong>{row.symbol}</strong>
          <small>{mode === 'percent' ? formatPercent(row.changePercent) : formatNumber(row.changeInOi)}</small>
        </div>
      )) : <p>No rows analyzed yet.</p>}
    </article>
  );
}

function OiAiModal({ analysis, onClose }: { analysis: OiTrendAiResponse; onClose: () => void }) {
  return (
    <div className="modal-backdrop" role="presentation" onMouseDown={onClose}>
      <article className="detail-modal oi-detail-modal" role="dialog" aria-modal="true" onMouseDown={(event) => event.stopPropagation()}>
        <div className="modal-header">
          <div>
            <p className="eyebrow">OI AI Review</p>
            <h2>{analysis.symbol}</h2>
            <p>{analysis.verdict} / {analysis.opportunity} / confidence {analysis.confidence}%</p>
          </div>
          <button className="icon-action" onClick={onClose} aria-label="Close OI AI review">
            <X size={18} />
          </button>
        </div>

        <section className="modal-section">
          <h3>AI Summary</h3>
          <p>{analysis.summary}</p>
        </section>

        <section className="modal-section">
          <h3>Why Trending In OI</h3>
          <ul>
            {analysis.reasons.map((reason) => <li key={reason}>{reason}</li>)}
          </ul>
        </section>

        <section className="modal-section">
          <h3>Risk / Confirmation Needed</h3>
          <ul>
            {analysis.risks.map((risk) => <li key={risk}>{risk}</li>)}
          </ul>
        </section>
      </article>
    </div>
  );
}

function OiDetailModal({ row, onClose }: { row: RankedOiRow; onClose: () => void }) {
  return (
    <div className="modal-backdrop" role="presentation" onMouseDown={onClose}>
      <article className="detail-modal oi-detail-modal" role="dialog" aria-modal="true" onMouseDown={(event) => event.stopPropagation()}>
        <div className="modal-header">
          <div>
            <p className="eyebrow">OI Details</p>
            <h2>{row.symbol}</h2>
            <p>Rank #{row.rank} / {buildupLabel(row)}</p>
          </div>
          <button className="icon-action" onClick={onClose} aria-label="Close OI details">
            <X size={18} />
          </button>
        </div>

        <section className="modal-section">
          <h3>Open Interest</h3>
          <div className="detail-grid">
            <div className="detail-metric">
              <span>Latest OI</span>
              <strong>{formatNumber(row.latestOi)}</strong>
            </div>
            <div className="detail-metric">
              <span>Prev OI</span>
              <strong>{formatNumber(row.previousOi)}</strong>
            </div>
            <div className="detail-metric">
              <span>OI Change</span>
              <strong className={row.changeInOi >= 0 ? 'positive-text' : 'negative-text'}>{formatNumber(row.changeInOi)}</strong>
            </div>
            <div className="detail-metric">
              <span>OI %</span>
              <strong className={row.changePercent >= 0 ? 'positive-text' : 'negative-text'}>{formatPercent(row.changePercent)}</strong>
            </div>
          </div>
        </section>

        <section className="modal-section">
          <h3>Report Movement</h3>
          <div className="detail-grid">
            <div className="detail-metric">
              <span>Rank path</span>
              <strong>{formatRankPath(row.rankPath)}</strong>
            </div>
            <div className="detail-metric">
              <span>Previous report OI %</span>
              <strong>{formatPercent(row.previousReportChangePercent)}</strong>
            </div>
            <div className="detail-metric">
              <span>OI % delta</span>
              <strong className={(row.reportChangePercentDelta ?? 0) >= 0 ? 'positive-text' : 'negative-text'}>
                {row.reportChangePercentDelta == null ? '-' : formatPercent(row.reportChangePercentDelta)}
              </strong>
            </div>
          </div>
        </section>

        <section className="modal-section">
          <h3>Market Context</h3>
          <div className="detail-grid">
            <div className="detail-metric">
              <span>Current price</span>
              <strong>{formatNumber(row.underlyingValue)}</strong>
            </div>
            <div className="detail-metric">
              <span>Volume</span>
              <strong>{formatNumber(row.volume)}</strong>
            </div>
            <div className="detail-metric">
              <span>Value mix</span>
              <strong>{valueMix(row)}</strong>
            </div>
          </div>
        </section>
      </article>
    </div>
  );
}
