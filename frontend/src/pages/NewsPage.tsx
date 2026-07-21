import { ExternalLink, Eye, RefreshCw, Search, X } from 'lucide-react';
import { useEffect, useMemo, useRef, useState } from 'react';
import { api } from '../api';
import { StatusPill } from '../components/StatusPill';
import { sourceLabel } from '../sourceLabels';
import type { NewsDashboardResponse, NewsDashboardRow, PillTone, StockNewsAiBrief, TrendingNewsDashboardResponse } from '../types';

const AUTO_REFRESH_MS = 15 * 60 * 1000;
const LEGACY_NEWS_DASHBOARD_CACHE_KEY = 'ai-ceo-ism-news-dashboard-cache';
const NEWS_DASHBOARD_CACHE_KEY = 'ai-ceo-ism-news-dashboard-cache-v2';
const OI_ANALYSIS_CACHE_KEY = 'ai-ceo-ism-oi-analysis-cache';
const NEWS_SOURCE_FILTERS = [
  { code: 'bulk-deals', label: 'Bulk deal' },
  { code: 'block-deals', label: 'Block deal' },
  { code: 'oi', label: 'OI data' },
  { code: 'top-gainers', label: 'Top gainer' },
  { code: 'top-losers', label: 'Top loser' },
  { code: 'volume-shockers', label: 'Volume shocker' },
  { code: 'top-volume', label: 'Top by volume' },
];

function formatDateTime(value?: string | null) {
  if (!value) {
    return '-';
  }
  return new Intl.DateTimeFormat('en-IN', {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(new Date(value));
}

function formatTime(value?: string | null) {
  if (!value) {
    return '-';
  }
  return new Intl.DateTimeFormat('en-IN', {
    hour: '2-digit',
    minute: '2-digit',
  }).format(new Date(value));
}

function publishedAtMs(row: NewsDashboardRow) {
  const time = new Date(row.publishedAt).getTime();
  return Number.isFinite(time) ? time : 0;
}

function compareRecentNews(first: NewsDashboardRow, second: NewsDashboardRow) {
  const dateDifference = publishedAtMs(second) - publishedAtMs(first);
  if (dateDifference !== 0) {
    return dateDifference;
  }
  return second.confidence - first.confidence;
}

function briefPublishedAtMs(brief: StockNewsAiBrief) {
  const time = new Date(brief.latestPublishedAt).getTime();
  return Number.isFinite(time) ? time : 0;
}

function compareRecentBriefs(first: StockNewsAiBrief, second: StockNewsAiBrief) {
  const dateDifference = briefPublishedAtMs(second) - briefPublishedAtMs(first);
  if (dateDifference !== 0) {
    return dateDifference;
  }
  return second.confidence - first.confidence;
}

function isCurrentNews(row: NewsDashboardRow) {
  return row.freshness.toLowerCase() !== 'stale';
}

function signalTone(signal: string): PillTone {
  const normalized = signal.toLowerCase();
  if (normalized.includes('bullish')) return 'buy';
  if (normalized.includes('bearish')) return 'sell';
  if (normalized.includes('buy')) return 'buy';
  if (normalized.includes('sell')) return 'sell';
  if (normalized.includes('avoid')) return 'avoid';
  if (normalized.includes('wait')) return 'watch';
  return 'neutral';
}

function readCachedDashboard() {
  try {
    window.localStorage.removeItem(LEGACY_NEWS_DASHBOARD_CACHE_KEY);
    const raw = window.localStorage.getItem(NEWS_DASHBOARD_CACHE_KEY);
    if (!raw) {
      return null;
    }
    const parsed = JSON.parse(raw) as TrendingNewsDashboardResponse | NewsDashboardResponse;
    if ('dashboard' in parsed) {
      return {
        ...parsed,
        aiBriefs: parsed.aiBriefs ?? [],
      };
    }
    return {
      generatedAt: parsed.generatedAt,
      sourceStatus: parsed.sourceStatus,
      summary: parsed.summary,
      uniqueSymbolCount: parsed.stocksChecked,
      symbols: parsed.stocks.map((stock) => stock.symbol),
      sourceGroups: [],
      aiBriefs: [],
      dashboard: parsed,
      recommendations: {
        generatedAt: parsed.generatedAt,
        sourceStatus: parsed.sourceStatus,
        summary: 'No cached trending recommendation is available yet.',
        newsItemsAnalyzed: parsed.totalNewsCount,
        rows: [],
      },
    } satisfies TrendingNewsDashboardResponse;
  } catch {
    window.localStorage.removeItem(NEWS_DASHBOARD_CACHE_KEY);
    return null;
  }
}

function cacheDashboard(response: TrendingNewsDashboardResponse) {
  try {
    window.localStorage.setItem(NEWS_DASHBOARD_CACHE_KEY, JSON.stringify(response));
  } catch {
    // Ignore storage quota/private-mode failures; the live dashboard still works.
  }
}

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

export function NewsPage() {
  const [dashboard, setDashboard] = useState<NewsDashboardResponse | null>(null);
  const [aiBriefs, setAiBriefs] = useState<StockNewsAiBrief[]>([]);
  const [selectedSources, setSelectedSources] = useState<string[]>(() => NEWS_SOURCE_FILTERS.map((source) => source.code));
  const [selectedSymbol, setSelectedSymbol] = useState('ALL');
  const [selectedNewsType, setSelectedNewsType] = useState('ALL');
  const [customSymbols, setCustomSymbols] = useState('');
  const [activeBrief, setActiveBrief] = useState<StockNewsAiBrief | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const autoRefreshTimerRef = useRef<number | null>(null);
  const customSymbolsRef = useRef('');
  const selectedSourcesRef = useRef(selectedSources);

  function sourceParam(nextSources = selectedSourcesRef.current) {
    return nextSources.length === NEWS_SOURCE_FILTERS.length ? 'all' : nextSources.join(',');
  }

  function oiSymbolsForSelectedSources(nextSources = selectedSourcesRef.current) {
    const includesAllSources = nextSources.length === NEWS_SOURCE_FILTERS.length;
    return includesAllSources || nextSources.includes('oi') ? readOiSymbols() : '';
  }

  async function load(symbols = customSymbols) {
    setLoading(true);
    setError('');
    try {
      const response = await api.trendingNewsDashboard(80, symbols, oiSymbolsForSelectedSources(), sourceParam());
      setDashboard(response.dashboard);
      setAiBriefs(response.aiBriefs ?? []);
      cacheDashboard(response);
      if (selectedSymbol !== 'ALL' && !response.dashboard.stocks.some((stock) => stock.symbol === selectedSymbol)) {
        setSelectedSymbol('ALL');
      }
      if (selectedNewsType !== 'ALL' && !response.dashboard.newsTypes.some((type) => type.code === selectedNewsType)) {
        setSelectedNewsType('ALL');
      }
    } catch (exception) {
      setError(exception instanceof Error ? exception.message : 'Unable to load news dashboard.');
    } finally {
      setLoading(false);
    }
  }

  function toggleSource(code: string) {
    setSelectedSources((current) => {
      const next = current.includes(code) ? current.filter((item) => item !== code) : [...current, code];
      selectedSourcesRef.current = next;
      return next;
    });
  }

  function toggleAllSources() {
    setSelectedSources((current) => {
      const next = current.length === NEWS_SOURCE_FILTERS.length ? [] : NEWS_SOURCE_FILTERS.map((source) => source.code);
      selectedSourcesRef.current = next;
      return next;
    });
  }

  useEffect(() => {
    const cached = readCachedDashboard();
    if (cached) {
      setDashboard(cached.dashboard);
      setAiBriefs(cached.aiBriefs ?? []);
    }
    function scheduleNextAutoRefresh() {
      autoRefreshTimerRef.current = window.setTimeout(async () => {
        await load(customSymbolsRef.current);
        scheduleNextAutoRefresh();
      }, AUTO_REFRESH_MS);
    }
    scheduleNextAutoRefresh();
    return () => {
      if (autoRefreshTimerRef.current !== null) {
        window.clearTimeout(autoRefreshTimerRef.current);
      }
    };
  }, []);

  const sortedRows = useMemo(() => {
    return [...(dashboard?.rows ?? [])].sort(compareRecentNews);
  }, [dashboard]);

  const currentRows = useMemo(() => {
    return sortedRows.filter(isCurrentNews);
  }, [sortedRows]);

  const filteredAiBriefs = useMemo(() => {
    return aiBriefs
      .filter((brief) => selectedSymbol === 'ALL' || brief.symbol === selectedSymbol)
      .sort(compareRecentBriefs);
  }, [aiBriefs, selectedSymbol]);

  const activeStock = dashboard?.stocks.find((stock) => stock.symbol === selectedSymbol);
  const latestOverallNews = currentRows[0] ?? null;

  return (
    <section className="page news-page">
      <div className="page-header">
        <div>
          <p className="eyebrow">Intraday News Cockpit</p>
          <h1>News Dashboard</h1>
        </div>
        <button className="primary-button" onClick={() => load(customSymbols)} disabled={loading}>
          <RefreshCw size={18} />
          {loading ? 'Refreshing' : 'Refresh'}
        </button>
      </div>

      <section className="news-source-filter-panel">
        <div className="news-search-row">
          <label className="news-search-label" htmlFor="news-symbol-search">Search news</label>
          <div className="news-symbol-search">
            <Search size={16} />
            <input
              id="news-symbol-search"
              value={customSymbols}
              onChange={(event) => {
                customSymbolsRef.current = event.target.value;
                setCustomSymbols(event.target.value);
              }}
              placeholder="RELIANCE,TCS,HDFCBANK"
            />
          </div>
          <button className="primary-button news-search-button" onClick={() => load(customSymbols)} disabled={loading}>
            <Search size={17} />
            {loading ? 'Searching' : 'Search selected sources'}
          </button>
        </div>
        <div className="news-source-row">
          <span className="news-source-label">Sources</span>
          <label className={selectedSources.length === NEWS_SOURCE_FILTERS.length ? 'news-source-check active' : 'news-source-check'}>
            <input
              type="checkbox"
              checked={selectedSources.length === NEWS_SOURCE_FILTERS.length}
              onChange={toggleAllSources}
            />
            <span>All</span>
          </label>
          {NEWS_SOURCE_FILTERS.map((source) => (
            <label className={selectedSources.includes(source.code) ? 'news-source-check active' : 'news-source-check'} key={source.code}>
              <input
                type="checkbox"
                checked={selectedSources.includes(source.code)}
                onChange={() => toggleSource(source.code)}
              />
              <span>{source.label}</span>
            </label>
          ))}
        </div>
      </section>

      {error && <div className="error-banner">{error}</div>}

      <section className="news-stock-rail">
        <button
          className={`news-stock-chip ${selectedSymbol === 'ALL' ? 'active' : ''}`}
          onClick={() => setSelectedSymbol('ALL')}
        >
          <strong>All</strong>
          <span>{dashboard?.totalNewsCount ?? 0} items</span>
        </button>
        {(dashboard?.stocks ?? []).map((stock) => (
          <button
            className={`news-stock-chip ${selectedSymbol === stock.symbol ? 'active' : ''}`}
            key={stock.symbol}
            onClick={() => setSelectedSymbol(stock.symbol)}
          >
            <strong>{stock.symbol}</strong>
            <span>{stock.newsCount} items</span>
            <small>{stock.topSignal} {stock.topConfidence ? `${stock.topConfidence}%` : ''}</small>
          </button>
        ))}
      </section>

      <section className="news-type-rail">
        <button
          className={`news-type-chip ${selectedNewsType === 'ALL' ? 'active' : ''}`}
          onClick={() => setSelectedNewsType('ALL')}
        >
          <div>
            <strong>All Factors</strong>
            <small>{latestOverallNews ? `${latestOverallNews.symbol} / ${formatTime(latestOverallNews.publishedAt)}` : 'No latest news'}</small>
            <em>{latestOverallNews?.headline ?? 'Waiting for latest stock-wise news.'}</em>
          </div>
          <span>{currentRows.length}</span>
        </button>
        {(dashboard?.newsTypes ?? []).map((type) => {
            const currentTypeRows = sortedRows.filter((row) => row.newsType === type.code && isCurrentNews(row));
            const latestTypeNews = currentTypeRows[0] ?? null;
            return (
              <button
                className={`news-type-chip ${selectedNewsType === type.code ? 'active' : ''}`}
                key={type.code}
                onClick={() => setSelectedNewsType(type.code)}
              >
                <div>
                  <strong>{type.label}</strong>
                  <small>{latestTypeNews ? `${latestTypeNews.symbol} / ${formatTime(latestTypeNews.publishedAt)}` : 'No current news'}</small>
                  <em>{latestTypeNews?.headline || 'Only older background headlines collected.'}</em>
                </div>
                <span>{currentTypeRows.length}</span>
              </button>
            );
          })}
      </section>

      {selectedSymbol !== 'ALL' && activeStock && (
        <section className="news-selected-stock">
          <div>
            <p className="eyebrow">Selected stock</p>
            <h2>{activeStock.symbol} - {activeStock.companyName}</h2>
            <span>{activeStock.latestHeadline}</span>
          </div>
          <StatusPill label={activeStock.topSignal} tone={signalTone(activeStock.topSignal)} />
        </section>
      )}

      <section className="news-ai-panel stock-news-brief-panel">
        <div className="section-title">
          <div>
            <h2>{selectedSymbol === 'ALL' ? 'Combined Stock News Briefs' : `${selectedSymbol} Combined News Brief`}</h2>
            <span>{filteredAiBriefs.length} stock brief(s) / source-counted Google RSS news</span>
          </div>
        </div>
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Stock</th>
                <th>Sources</th>
                <th>AI final summary</th>
                <th>Prediction</th>
                <th>Latest</th>
                <th>Action</th>
              </tr>
            </thead>
            <tbody>
              {filteredAiBriefs.length === 0 ? (
                <tr>
                  <td colSpan={6}>No combined stock brief is available yet. Search a symbol or wait for the next 15-minute refresh.</td>
                </tr>
              ) : filteredAiBriefs.map((brief) => (
                <tr key={brief.symbol}>
                  <td>
                    <strong>{brief.symbol}</strong>
                    <small>{brief.companyName || brief.sector}</small>
                  </td>
                  <td>
                    <strong>{brief.sourceCount}</strong>
                    <small>{brief.sourceNames.slice(0, 2).join(', ') || sourceLabel(brief.sourceStatus)}</small>
                  </td>
                  <td>{brief.finalSummary}</td>
                  <td><StatusPill label={`${brief.prediction} ${brief.confidence}%`} tone={signalTone(brief.prediction)} /></td>
                  <td>{formatTime(brief.latestPublishedAt)}</td>
                  <td>
                    <button className="secondary-button compact-button" onClick={() => setActiveBrief(brief)}>
                      <Eye size={16} />
                      View
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>

      {activeBrief && <StockNewsBriefModal brief={activeBrief} onClose={() => setActiveBrief(null)} />}
    </section>
  );
}

function StockNewsBriefModal({ brief, onClose }: { brief: StockNewsAiBrief; onClose: () => void }) {
  const positiveBullets = brief.positiveBulletSummary?.length ? brief.positiveBulletSummary : ['No clear positive news point was found in the matched RSS rows.'];
  const negativeBullets = brief.negativeBulletSummary?.length ? brief.negativeBulletSummary : ['No clear negative news point was found in the matched RSS rows.'];

  return (
    <div className="modal-backdrop">
      <article className="detail-modal news-detail-modal stock-news-brief-modal">
        <div className="modal-header">
          <div>
            <p className="eyebrow">{brief.symbol} / {brief.companyName}</p>
            <h2>{brief.shortHeadline}</h2>
            <p>{brief.sourceCount} source(s) / latest {formatDateTime(brief.latestPublishedAt)} / {sourceLabel(brief.sourceStatus)}</p>
          </div>
          <button className="secondary-button compact-button" onClick={onClose} title="Close">
            <X size={18} />
          </button>
        </div>

        <div className="modal-status-row">
          <StatusPill label={brief.prediction} tone={signalTone(brief.prediction)} />
          <StatusPill label={`${brief.confidence}% confidence`} tone={signalTone(brief.prediction)} />
          <StatusPill label={`${brief.sourceCount} source(s)`} tone="neutral" />
        </div>

        <section className="modal-section">
          <h3>Bullet News Summary</h3>
          <div className="stock-brief-bullet-grid">
            <div>
              <h4>Positive</h4>
              <ul>
                {positiveBullets.map((point) => <li key={`positive-${point}`}>{point}</li>)}
              </ul>
            </div>
            <div>
              <h4>Negative</h4>
              <ul>
                {negativeBullets.map((point) => <li key={`negative-${point}`}>{point}</li>)}
              </ul>
            </div>
          </div>
        </section>

        <div className="stock-brief-question-grid">
          <section className="modal-section">
            <h3>Why Price Can Fall Today</h3>
            <p>{brief.whyPriceCanFallToday}</p>
          </section>

          <section className="modal-section">
            <h3>Why Price Can Gain Today</h3>
            <p>{brief.whyPriceCanGainToday}</p>
          </section>

          <section className="modal-section">
            <h3>Previous Trading Day</h3>
            <p><strong>{brief.previousTradingDayMove}</strong></p>
            <p>{brief.previousTradingDayReason}</p>
          </section>

          <section className="modal-section">
            <h3>Final Prediction</h3>
            <p><strong>{brief.prediction}</strong></p>
            <p>{brief.finalSummary}</p>
          </section>
        </div>

        <section className="modal-section">
          <h3>Sources Used</h3>
          <p>{brief.sourceNames.length ? brief.sourceNames.join(', ') : 'Source names were not available in RSS rows.'}</p>
          {brief.sourceUrls.length > 0 && (
            <div className="stock-brief-source-links">
              {brief.sourceUrls.slice(0, 5).map((url, index) => (
                <a href={url} target="_blank" rel="noreferrer" key={url}>
                  <ExternalLink size={14} />
                  Source {index + 1}
                </a>
              ))}
            </div>
          )}
        </section>
      </article>
    </div>
  );
}
