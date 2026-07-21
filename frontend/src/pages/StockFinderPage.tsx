import { ArrowUpDown, BriefcaseBusiness } from 'lucide-react';
import { useEffect, useMemo, useRef, useState } from 'react';
import { api } from '../api';
import { ScanUniverseControls } from '../components/ScanUniverseControls';
import type { OpenPositionRequest, ScanUniverseFilters, ScreenerJobStatus, ScreenerResult, ScreenerRow } from '../types';

function formatMoney(value: number) {
  return `Rs ${value.toFixed(2)}`;
}

function formatPercent(value: number) {
  return `${value >= 0 ? '+' : ''}${value.toFixed(2)}%`;
}

const STOCK_FINDER_RESULT_KEY = 'stock-finder-latest-result';
const STOCK_FINDER_FILTERS_KEY = 'stock-finder-latest-filters';
const STOCK_FINDER_JOB_KEY = 'stock-finder-active-job';
const OI_ANALYSIS_CACHE_KEY = 'ai-ceo-ism-oi-analysis-cache';
type StockFinderTab = 'BUY' | 'SELL' | 'RSI' | 'REL_VOL' | 'VWAP_GAP';
type PriceBucket = 'PREV_GE_CURRENT' | 'CURRENT_GT_PREV';
type VwapGapSide = 'SELL' | 'BUY';
type SortDirection = 'asc' | 'desc';
type SortKey = 'symbol' | 'currentPrice' | 'dayChange' | 'open' | 'vwap' | 'vwapGap' | 'ema9' | 'ema20' | 'ema9Gap' | 'ema20Gap' | 'rsi' | 'volume' | 'relativeVolume';

const defaultFilters: ScanUniverseFilters = {
  universeLimit: 500,
  topLimit: 50,
  customSymbols: '',
  includeNifty: true,
  includeBulkDeals: true,
  includeBlockDeals: true,
  includeFnoStocks: false,
  includeTopGainers: false,
  includeTopLosers: false,
  includeVolumeShockers: false,
  includeTopVolume: false,
  includeOiStocks: false,
};

function todayKey() {
  const now = new Date();
  const month = String(now.getMonth() + 1).padStart(2, '0');
  const day = String(now.getDate()).padStart(2, '0');
  return `${now.getFullYear()}-${month}-${day}`;
}

function readOiSymbols() {
  for (const storage of [window.localStorage, window.sessionStorage]) {
    try {
      const raw = storage.getItem(OI_ANALYSIS_CACHE_KEY);
      if (!raw) {
        continue;
      }
      const cache = JSON.parse(raw) as { savedForDate?: string; rows?: Array<{ symbol?: string }> };
      if (cache.savedForDate !== todayKey()) {
        storage.removeItem(OI_ANALYSIS_CACHE_KEY);
        continue;
      }
      return (cache.rows ?? [])
        .map((row) => row.symbol?.trim().toUpperCase())
        .filter((symbol): symbol is string => Boolean(symbol))
        .join(',');
    } catch {
      storage.removeItem(OI_ANALYSIS_CACHE_KEY);
    }
  }
  return '';
}

function loadStoredResult() {
  try {
    const raw = localStorage.getItem(STOCK_FINDER_RESULT_KEY);
    return raw ? JSON.parse(raw) as ScreenerResult : null;
  } catch {
    return null;
  }
}

function loadStoredFilters() {
  try {
    const raw = localStorage.getItem(STOCK_FINDER_FILTERS_KEY);
    return raw ? { ...defaultFilters, ...JSON.parse(raw) as Partial<ScanUniverseFilters> } : defaultFilters;
  } catch {
    return defaultFilters;
  }
}

function loadStoredJob() {
  try {
    const raw = localStorage.getItem(STOCK_FINDER_JOB_KEY);
    return raw ? JSON.parse(raw) as ScreenerJobStatus : null;
  } catch {
    localStorage.removeItem(STOCK_FINDER_JOB_KEY);
    return null;
  }
}

function storeJob(job: ScreenerJobStatus | null) {
  if (!job || job.status === 'completed' || job.status === 'failed') {
    localStorage.removeItem(STOCK_FINDER_JOB_KEY);
    return;
  }
  localStorage.setItem(STOCK_FINDER_JOB_KEY, JSON.stringify(job));
}

function isActiveJob(job: ScreenerJobStatus | null): job is ScreenerJobStatus {
  return job?.status === 'queued' || job?.status === 'running';
}

function ema9Gap(row: ScreenerRow) {
  return row.ema9Gap ?? Number((row.currentPrice - row.ema9).toFixed(2));
}

function vwapGap(row: ScreenerRow) {
  return Number((row.currentPrice - row.vwap).toFixed(2));
}

function vwapGapPercent(row: ScreenerRow) {
  return row.vwap <= 0 ? 0 : ((row.currentPrice - row.vwap) / row.vwap) * 100;
}

function ema9GapPercent(row: ScreenerRow) {
  return row.ema9GapPercent ?? (row.ema9 <= 0 ? 0 : ((row.currentPrice - row.ema9) / row.ema9) * 100);
}

function ema20Gap(row: ScreenerRow) {
  return row.ema20Gap ?? Number((row.currentPrice - row.ema20).toFixed(2));
}

function ema20GapPercent(row: ScreenerRow) {
  return row.ema20GapPercent ?? (row.ema20 <= 0 ? 0 : ((row.currentPrice - row.ema20) / row.ema20) * 100);
}

function dayChange(row: ScreenerRow) {
  return Number((row.currentPrice - row.previousClose).toFixed(2));
}

function dayChangePercent(row: ScreenerRow) {
  return row.previousClose <= 0 ? 0 : ((row.currentPrice - row.previousClose) / row.previousClose) * 100;
}

function isBuyOpportunity(row: ScreenerRow) {
  return row.currentPrice > row.ema9 || row.currentPrice > row.ema20;
}

function isSellOpportunity(row: ScreenerRow) {
  return row.currentPrice < row.ema9 || row.currentPrice < row.ema20;
}

function opportunityLabel(row: ScreenerRow) {
  if (row.currentPrice > row.ema9 && row.currentPrice > row.ema20) return 'Buy momentum';
  if (row.currentPrice < row.ema9 && row.currentPrice < row.ema20) return 'Sell pressure';
  if (row.currentPrice > row.ema9 || row.currentPrice > row.ema20) return 'Buy watch';
  return 'Sell watch';
}

function defaultSide(row: ScreenerRow): 'BUY' | 'SELL' {
  return row.currentPrice < row.ema9 && row.currentPrice < row.ema20 ? 'SELL' : 'BUY';
}

function baseRowsForTab(rows: ScreenerRow[], tab: StockFinderTab) {
  return rows.filter((row) => {
    if (tab === 'BUY') return isBuyOpportunity(row);
    if (tab === 'SELL') return isSellOpportunity(row);
    return true;
  });
}

function priceBucketRows(rows: ScreenerRow[], bucket: PriceBucket) {
  return rows.filter((row) => (
    bucket === 'PREV_GE_CURRENT'
      ? row.previousClose >= row.currentPrice
      : row.previousClose < row.currentPrice
  ));
}

function vwapGapRows(rows: ScreenerRow[], side: VwapGapSide) {
  return rows
    .filter((row) => side === 'SELL' ? vwapGap(row) > 0 : vwapGap(row) < 0)
    .sort((left, right) => side === 'SELL'
      ? vwapGap(right) - vwapGap(left) || left.symbol.localeCompare(right.symbol)
      : vwapGap(left) - vwapGap(right) || left.symbol.localeCompare(right.symbol));
}

function defaultRowsForTab(rows: ScreenerRow[], tab: StockFinderTab, bucket: PriceBucket, vwapSide: VwapGapSide) {
  if (tab === 'VWAP_GAP') {
    return vwapGapRows(rows, vwapSide);
  }
  const filtered = priceBucketRows(baseRowsForTab(rows, tab), bucket);
  return filtered.sort((left, right) => {
    if (tab === 'SELL') {
      return Math.abs(Math.min(ema9Gap(right), ema20Gap(right), 0)) - Math.abs(Math.min(ema9Gap(left), ema20Gap(left), 0))
        || left.symbol.localeCompare(right.symbol);
    }
    if (tab === 'RSI') {
      return right.rsi - left.rsi || left.symbol.localeCompare(right.symbol);
    }
    if (tab === 'REL_VOL') {
      return right.relativeVolume - left.relativeVolume || left.symbol.localeCompare(right.symbol);
    }
    if (bucket === 'PREV_GE_CURRENT') {
      return Math.abs(Math.min(dayChange(right), 0)) - Math.abs(Math.min(dayChange(left), 0))
        || left.symbol.localeCompare(right.symbol);
    }
    return Math.max(ema9Gap(right), ema20Gap(right)) - Math.max(ema9Gap(left), ema20Gap(left))
      || left.symbol.localeCompare(right.symbol);
  });
}

function sortValue(row: ScreenerRow, key: SortKey) {
  if (key === 'symbol') return row.symbol;
  if (key === 'ema9Gap') return ema9Gap(row);
  if (key === 'ema20Gap') return ema20Gap(row);
  if (key === 'vwapGap') return vwapGap(row);
  if (key === 'dayChange') return dayChange(row);
  return row[key];
}

export function StockFinderPage() {
  const [filters, setFilters] = useState<ScanUniverseFilters>(() => loadStoredFilters());
  const [result, setResult] = useState<ScreenerResult | null>(() => loadStoredResult());
  const [loading, setLoading] = useState(() => isActiveJob(loadStoredJob()));
  const [error, setError] = useState('');
  const [screenerJob, setScreenerJob] = useState<ScreenerJobStatus | null>(() => loadStoredJob());
  const [sideBySymbol, setSideBySymbol] = useState<Record<string, 'BUY' | 'SELL'>>({});
  const [quantityBySymbol, setQuantityBySymbol] = useState<Record<string, string>>({});
  const [openingSymbol, setOpeningSymbol] = useState('');
  const [positionMessageBySymbol, setPositionMessageBySymbol] = useState<Record<string, string>>({});
  const [activeTab, setActiveTab] = useState<StockFinderTab>('BUY');
  const [priceBucket, setPriceBucket] = useState<PriceBucket>('CURRENT_GT_PREV');
  const [vwapGapSide, setVwapGapSide] = useState<VwapGapSide>('SELL');
  const [sortConfig, setSortConfig] = useState<{ key: SortKey; direction: SortDirection } | null>(null);
  const activePollRef = useRef('');
  const allRows = result?.rows ?? [];
  const buyCount = useMemo(() => allRows.filter(isBuyOpportunity).length, [allRows]);
  const sellCount = useMemo(() => allRows.filter(isSellOpportunity).length, [allRows]);
  const activeBaseRows = useMemo(() => baseRowsForTab(allRows, activeTab), [activeTab, allRows]);
  const belowPrevCount = useMemo(() => priceBucketRows(activeBaseRows, 'PREV_GE_CURRENT').length, [activeBaseRows]);
  const abovePrevCount = useMemo(() => priceBucketRows(activeBaseRows, 'CURRENT_GT_PREV').length, [activeBaseRows]);
  const vwapSellCount = useMemo(() => vwapGapRows(allRows, 'SELL').length, [allRows]);
  const vwapBuyCount = useMemo(() => vwapGapRows(allRows, 'BUY').length, [allRows]);
  const visibleRows = useMemo(() => {
    const rows = defaultRowsForTab([...allRows], activeTab, priceBucket, vwapGapSide);
    if (!sortConfig) {
      return rows;
    }
    return rows.sort((left, right) => {
      const leftValue = sortValue(left, sortConfig.key);
      const rightValue = sortValue(right, sortConfig.key);
      const direction = sortConfig.direction === 'asc' ? 1 : -1;
      if (typeof leftValue === 'string' || typeof rightValue === 'string') {
        return String(leftValue).localeCompare(String(rightValue)) * direction;
      }
      return (Number(leftValue) - Number(rightValue)) * direction;
    });
  }, [activeTab, allRows, priceBucket, sortConfig, vwapGapSide]);

  useEffect(() => {
    void restoreActiveJob();
    return () => {
      activePollRef.current = '';
    };
  }, []);

  async function restoreActiveJob() {
    const storedJob = loadStoredJob();
    if (isActiveJob(storedJob)) {
      setScreenerJob(storedJob);
      void pollScreenerJob(storedJob.jobId);
      return;
    }
    try {
      const activeJob = await api.activeScreenerJob();
      if (isActiveJob(activeJob)) {
        setScreenerJob(activeJob);
        storeJob(activeJob);
        void pollScreenerJob(activeJob.jobId);
      }
    } catch {
      storeJob(null);
    }
  }

  async function pollScreenerJob(jobId: string) {
    activePollRef.current = jobId;
    setLoading(true);
    setError('');
    try {
      for (;;) {
        const status = await api.screenerJobStatus(jobId);
        if (activePollRef.current !== jobId) {
          return;
        }
        setScreenerJob(status);
        storeJob(status);
        if (status.status === 'completed') {
          if (status.result) {
            setResult(status.result);
            localStorage.setItem(STOCK_FINDER_RESULT_KEY, JSON.stringify(status.result));
          }
          setScreenerJob(null);
          storeJob(null);
          return;
        }
        if (status.status === 'failed') {
          setError(status.error ?? 'Stock Finder job failed.');
          setScreenerJob(null);
          storeJob(null);
          return;
        }
        await new Promise((resolve) => window.setTimeout(resolve, 1000));
      }
    } catch (pollError) {
      if (activePollRef.current === jobId) {
        setError(pollError instanceof Error ? pollError.message : 'Unable to restore Stock Finder progress.');
        setScreenerJob(null);
        storeJob(null);
      }
    } finally {
      if (activePollRef.current === jobId) {
        activePollRef.current = '';
        setLoading(false);
      }
    }
  }

  async function runFind() {
    const oiSymbols = filters.includeOiStocks ? readOiSymbols() : '';
    if (filters.includeOiStocks && !oiSymbols) {
      setError('No OI stocks found for today. Analyze OI data on /oi-analysis first, then run Stock Finder again.');
      return;
    }
    const runFilters: ScanUniverseFilters = {
      ...filters,
      oiSymbols,
    };
    activePollRef.current = '';
    setLoading(true);
    setError('');
    setScreenerJob(null);
    storeJob(null);
    setResult(null);
    localStorage.removeItem(STOCK_FINDER_RESULT_KEY);
    localStorage.setItem(STOCK_FINDER_FILTERS_KEY, JSON.stringify(filters));
    try {
      const job = await api.startScreenerJob(runFilters);
      setScreenerJob(job);
      storeJob(job);
      await pollScreenerJob(job.jobId);
    } catch (findError) {
      setError(findError instanceof Error ? findError.message : 'Stock finder search failed. Please try again.');
      setLoading(false);
      setScreenerJob(null);
    }
  }

  function requestSort(key: SortKey) {
    setSortConfig((current) => {
      if (current?.key === key) {
        return { key, direction: current.direction === 'asc' ? 'desc' : 'asc' };
      }
      return { key, direction: key === 'symbol' ? 'asc' : 'desc' };
    });
  }

  function changeTab(tab: StockFinderTab) {
    setActiveTab(tab);
    setSortConfig(null);
  }

  async function takePosition(row: ScreenerRow) {
    const side = sideBySymbol[row.symbol] ?? defaultSide(row);
    const quantity = Number(quantityBySymbol[row.symbol] ?? 1);
    if (!quantity || quantity < 1) {
      setPositionMessageBySymbol((current) => ({ ...current, [row.symbol]: 'Enter a valid quantity.' }));
      return;
    }
    setOpeningSymbol(row.symbol);
    setPositionMessageBySymbol((current) => ({ ...current, [row.symbol]: '' }));
    try {
      const payload: OpenPositionRequest = {
        scanId: null,
        symbol: row.symbol,
        companyName: row.companyName,
        sector: row.sector,
        exchange: row.exchange,
        side,
        entryPrice: row.currentPrice,
        target1: null,
        target2: null,
        stopLoss: null,
        quantity,
        originAction: side,
        originRank: 0,
        originConfidence: 0,
      };
      await api.openPosition(payload);
      setPositionMessageBySymbol((current) => ({ ...current, [row.symbol]: 'Position opened. Check /positions.' }));
    } catch (openError) {
      setPositionMessageBySymbol((current) => ({
        ...current,
        [row.symbol]: openError instanceof Error ? openError.message : 'Unable to open position.',
      }));
    } finally {
      setOpeningSymbol('');
    }
  }

  return (
    <section className="page">
      <div className="page-header">
        <div>
          <p className="eyebrow">Technical Screener</p>
          <h1>Stock Finder</h1>
          <p className="page-subtitle">
            Fetches live Zerodha price/VWAP/EMA/RSI data for every selected stock, then lets you switch between EMA gap,
            RSI, and relative-volume views for quick intraday discovery.
          </p>
        </div>
      </div>

      <ScanUniverseControls
        filters={filters}
        onChange={(patch) => setFilters((prev) => ({ ...prev, ...patch }))}
        loading={loading}
        onSearch={runFind}
        searchLabel="Find stocks"
        showTopResults={false}
        showOiStocks
      />

      {loading ? (
        <div className="scan-estimate neutral">
          <strong>Analyzing live indicators</strong>
          <span>This calls Zerodha for every selected stock and updates progress as each indicator snapshot completes.</span>
        </div>
      ) : null}

      {screenerJob ? <StockFinderProgress job={screenerJob} /> : null}

      {error ? (
        <div className="inline-error">
          <span>{error}</span>
        </div>
      ) : null}

      {result ? (
        <>
          <p className="page-subtitle">{result.summary}</p>
          <div className="stock-finder-tabs">
            <button className={activeTab === 'BUY' ? 'active' : ''} onClick={() => changeTab('BUY')}>
              Buy opportunities <span>{buyCount}</span>
            </button>
            <button className={activeTab === 'SELL' ? 'active' : ''} onClick={() => changeTab('SELL')}>
              Sell opportunities <span>{sellCount}</span>
            </button>
            <button className={activeTab === 'RSI' ? 'active' : ''} onClick={() => changeTab('RSI')}>
              RSI ranking <span>{allRows.length}</span>
            </button>
            <button className={activeTab === 'REL_VOL' ? 'active' : ''} onClick={() => changeTab('REL_VOL')}>
              Rel. Vol ranking <span>{allRows.length}</span>
            </button>
            <button className={activeTab === 'VWAP_GAP' ? 'active' : ''} onClick={() => changeTab('VWAP_GAP')}>
              VWAP gap <span>{vwapSellCount + vwapBuyCount}</span>
            </button>
          </div>
          <div className="stock-finder-subtabs">
            {activeTab === 'VWAP_GAP' ? (
              <>
                <button className={vwapGapSide === 'SELL' ? 'active' : ''} onClick={() => setVwapGapSide('SELL')}>
                  Sell gap <span>{vwapSellCount}</span>
                </button>
                <button className={vwapGapSide === 'BUY' ? 'active' : ''} onClick={() => setVwapGapSide('BUY')}>
                  Buy gap <span>{vwapBuyCount}</span>
                </button>
              </>
            ) : (
              <>
                <button className={priceBucket === 'PREV_GE_CURRENT' ? 'active' : ''} onClick={() => setPriceBucket('PREV_GE_CURRENT')}>
                  Prev &gt;= Current <span>{belowPrevCount}</span>
                </button>
                <button className={priceBucket === 'CURRENT_GT_PREV' ? 'active' : ''} onClick={() => setPriceBucket('CURRENT_GT_PREV')}>
                  Current &gt; Prev <span>{abovePrevCount}</span>
                </button>
              </>
            )}
          </div>
          {visibleRows.length ? (
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <SortHeader label="Stock" sortKey="symbol" sortConfig={sortConfig} onSort={requestSort} />
                    <SortHeader label="Current" sortKey="currentPrice" sortConfig={sortConfig} onSort={requestSort} />
                    <SortHeader label="Vs Prev" sortKey="dayChange" sortConfig={sortConfig} onSort={requestSort} />
                    <SortHeader label="Open" sortKey="open" sortConfig={sortConfig} onSort={requestSort} />
                    <SortHeader label="VWAP" sortKey="vwap" sortConfig={sortConfig} onSort={requestSort} />
                    <SortHeader label="VWAP Gap" sortKey="vwapGap" sortConfig={sortConfig} onSort={requestSort} />
                    <SortHeader label="EMA9" sortKey="ema9" sortConfig={sortConfig} onSort={requestSort} />
                    <SortHeader label="EMA9 Gap" sortKey="ema9Gap" sortConfig={sortConfig} onSort={requestSort} />
                    <SortHeader label="EMA20" sortKey="ema20" sortConfig={sortConfig} onSort={requestSort} />
                    <SortHeader label="EMA20 Gap" sortKey="ema20Gap" sortConfig={sortConfig} onSort={requestSort} />
                    <SortHeader label="RSI" sortKey="rsi" sortConfig={sortConfig} onSort={requestSort} />
                    <SortHeader label="Volume" sortKey="volume" sortConfig={sortConfig} onSort={requestSort} />
                    <SortHeader label="Rel. Vol" sortKey="relativeVolume" sortConfig={sortConfig} onSort={requestSort} />
                    <th>Opportunity</th>
                    <th>Side</th>
                    <th>Qty</th>
                    <th>Take Position</th>
                  </tr>
                </thead>
                <tbody>
                  {visibleRows.map((row) => (
                    <tr key={row.symbol}>
                      <td>
                        <strong>{row.symbol}</strong>
                        <small>{row.companyName}</small>
                      </td>
                      <td>{formatMoney(row.currentPrice)}</td>
                      <td>
                        <strong>{formatMoney(dayChange(row))}</strong>
                        <small>{formatPercent(dayChangePercent(row))}</small>
                      </td>
                      <td>{formatMoney(row.open)}</td>
                      <td>{formatMoney(row.vwap)}</td>
                      <td>
                        <strong>{formatMoney(vwapGap(row))}</strong>
                        <small>{formatPercent(vwapGapPercent(row))}</small>
                      </td>
                      <td>{formatMoney(row.ema9)}</td>
                      <td>
                        <strong>{formatMoney(ema9Gap(row))}</strong>
                        <small>{formatPercent(ema9GapPercent(row))}</small>
                      </td>
                      <td>{formatMoney(row.ema20)}</td>
                      <td>
                        <strong>{formatMoney(ema20Gap(row))}</strong>
                        <small>{formatPercent(ema20GapPercent(row))}</small>
                      </td>
                      <td>{row.rsi.toFixed(1)}</td>
                      <td>{row.volume.toLocaleString('en-IN')}</td>
                      <td>{row.relativeVolume.toFixed(2)}x</td>
                      <td>{opportunityLabel(row)}</td>
                      <td>
                        <select
                          aria-label={`Side for ${row.symbol}`}
                          value={sideBySymbol[row.symbol] ?? defaultSide(row)}
                          onChange={(event) =>
                            setSideBySymbol((current) => ({ ...current, [row.symbol]: event.target.value as 'BUY' | 'SELL' }))
                          }
                        >
                          <option value="BUY">Buy</option>
                          <option value="SELL">Sell</option>
                        </select>
                      </td>
                      <td>
                        <input
                          className="table-position-input qty-input"
                          aria-label={`Quantity for ${row.symbol}`}
                          type="number"
                          min="1"
                          step="1"
                          value={quantityBySymbol[row.symbol] ?? '1'}
                          onChange={(event) => setQuantityBySymbol((current) => ({ ...current, [row.symbol]: event.target.value }))}
                        />
                      </td>
                      <td>
                        <button
                          className="secondary-button table-position-button"
                          onClick={() => takePosition(row)}
                          disabled={openingSymbol === row.symbol}
                        >
                          <BriefcaseBusiness size={16} />
                          {openingSymbol === row.symbol ? 'Opening' : 'Take Position'}
                        </button>
                        {positionMessageBySymbol[row.symbol] ? <small>{positionMessageBySymbol[row.symbol]}</small> : null}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          ) : (
            <div className="empty-state">
              <h2>No stocks matched</h2>
              <p>No stock is available in this tab. Try a wider universe or switch tabs.</p>
            </div>
          )}
        </>
      ) : !loading ? (
        <div className="empty-state">
          <h2>No search yet</h2>
          <p>Choose a universe and click Find stocks to fetch live indicators for every scanned stock.</p>
        </div>
      ) : null}
    </section>
  );
}

function SortHeader({
  label,
  sortKey,
  sortConfig,
  onSort,
}: {
  label: string;
  sortKey: SortKey;
  sortConfig: { key: SortKey; direction: SortDirection } | null;
  onSort: (key: SortKey) => void;
}) {
  const active = sortConfig?.key === sortKey;
  return (
    <th>
      <button className={`table-sort-button ${active ? 'active' : ''}`} onClick={() => onSort(sortKey)}>
        {label}
        <ArrowUpDown size={13} />
        {active ? <small>{sortConfig.direction === 'asc' ? 'Asc' : 'Desc'}</small> : null}
      </button>
    </th>
  );
}

function StockFinderProgress({ job }: { job: ScreenerJobStatus }) {
  return (
    <div className="scan-progress" role="status" aria-live="polite">
      <div className="scan-progress-row">
        <strong>{job.status === 'queued' ? 'Queued' : 'Finding stocks'}</strong>
        <span>{job.progressPercent}%</span>
      </div>
      <div className="scan-progress-bar">
        <span style={{ width: `${job.progressPercent}%` }} />
      </div>
      <p>{job.message}</p>
      <small>Fetching live indicators and preparing Buy, Sell, RSI, and Relative Volume views.</small>
    </div>
  );
}
