import { ExternalLink, RefreshCw, TrendingDown, TrendingUp, X } from 'lucide-react';
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { api } from '../api';
import { StatusPill } from '../components/StatusPill';
import type { MarketMoverCategoryCode, MarketMoverCategoryResult, MarketMoverItem, MarketMoverRankHistoryResponse, MarketMoversResponse, PersistentMoverCategoryResult, PersistentMoverItem, PersistentMoversResponse, PillTone } from '../types';

const tabs: Array<{ code: MarketMoverCategoryCode; label: string }> = [
  { code: 'top-gainers', label: 'Top Gainers' },
  { code: 'top-losers', label: 'Top Losers' },
];

const AUTO_REFRESH_INTERVAL_MS = 60 * 1000;
const MARKET_OPEN_MINUTE = 9 * 60 + 15;
const MARKET_CLOSE_MINUTE = 15 * 60 + 30;
const persistentWindowOptions: Array<{ label: string; value: number | null }> = [
  { label: 'Full day', value: null },
  { label: '5 min', value: 5 },
  { label: '10 min', value: 10 },
  { label: '15 min', value: 15 },
  { label: '30 min', value: 30 },
];

function formatDateTime(value?: string | null) {
  if (!value) {
    return 'No fetch yet';
  }
  return new Intl.DateTimeFormat('en-IN', {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(new Date(value));
}

function changeTone(value: number | null): PillTone {
  if (value === null) {
    return 'neutral';
  }
  if (value > 0) {
    return 'buy';
  }
  if (value < 0) {
    return 'sell';
  }
  return 'watch';
}

function rankHistoryLabel(item: MarketMoverItem) {
  return (item.rankHistory?.length ? item.rankHistory : [item.rank]).join(' -> ');
}

function rankSymbol(item: MarketMoverItem) {
  return item.matchedSymbol?.trim().toUpperCase() || '';
}

function indiaClockParts() {
  const parts = new Intl.DateTimeFormat('en-IN', {
    timeZone: 'Asia/Kolkata',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  }).formatToParts(new Date());
  const hour = Number(parts.find((part) => part.type === 'hour')?.value ?? '0');
  const minute = Number(parts.find((part) => part.type === 'minute')?.value ?? '0');
  return { hour, minute, totalMinutes: hour * 60 + minute };
}

function isMarketRefreshWindow() {
  const { totalMinutes } = indiaClockParts();
  return totalMinutes >= MARKET_OPEN_MINUTE && totalMinutes <= MARKET_CLOSE_MINUTE;
}

function movementLabel(item: MarketMoverItem) {
  const improvement = item.rankImprovement ?? 0;
  if (improvement > 0) {
    return `+${improvement} ranks`;
  }
  if (improvement < 0) {
    return `${improvement} ranks`;
  }
  return 'Flat';
}

function movementTone(item: MarketMoverItem): PillTone {
  const improvement = item.rankImprovement ?? 0;
  if (improvement > 0) {
    return 'buy';
  }
  if (improvement < 0) {
    return 'sell';
  }
  return 'neutral';
}

export function MarketMoversPage() {
  const [response, setResponse] = useState<MarketMoversResponse | null>(null);
  const [persistentResponse, setPersistentResponse] = useState<PersistentMoversResponse | null>(null);
  const [activeTab, setActiveTab] = useState<MarketMoverCategoryCode>('top-gainers');
  const [persistentWindowMinutes, setPersistentWindowMinutes] = useState<number | null>(5);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState('');
  const [marketWindowOpen, setMarketWindowOpen] = useState(() => isMarketRefreshWindow());
  const [historySelection, setHistorySelection] = useState<{ category: MarketMoverCategoryResult; item: MarketMoverItem } | null>(null);
  const refreshInFlightRef = useRef(false);

  const load = useCallback(async (isRefresh = false) => {
    if (refreshInFlightRef.current) {
      return;
    }
    refreshInFlightRef.current = true;
    isRefresh ? setRefreshing(true) : setLoading(true);
    setError('');
    try {
      const nextResponse = await api.marketMovers(isRefresh);
      setResponse({
        ...nextResponse,
        categories: nextResponse.categories.filter((category) => tabs.some((tab) => tab.code === category.category)),
      });
      setPersistentResponse(await api.persistentMarketMovers(persistentWindowMinutes));
    } catch (loadError) {
      setError(loadError instanceof Error ? loadError.message : 'Unable to load Groww market movers.');
    } finally {
      refreshInFlightRef.current = false;
      setLoading(false);
      setRefreshing(false);
    }
  }, [persistentWindowMinutes]);

  useEffect(() => {
    void load();
  }, [load]);

  useEffect(() => {
    const clock = window.setInterval(() => {
      setMarketWindowOpen(isMarketRefreshWindow());
    }, 30 * 1000);
    return () => window.clearInterval(clock);
  }, []);

  useEffect(() => {
    const interval = window.setInterval(() => {
      setMarketWindowOpen(isMarketRefreshWindow());
      void load(false);
    }, AUTO_REFRESH_INTERVAL_MS);
    return () => window.clearInterval(interval);
  }, [load]);

  const activeCategory = useMemo(() => {
    return response?.categories.find((category) => category.category === activeTab) ?? null;
  }, [activeTab, response?.categories]);
  const activePersistentCategory = useMemo(() => {
    return persistentResponse?.categories.find((category) => category.category === activeTab) ?? null;
  }, [activeTab, persistentResponse?.categories]);

  return (
    <section className="page">
      <div className="page-header">
        <div>
          <p className="eyebrow">Groww Source Agent</p>
          <h1>Market movers</h1>
          <p className="page-subtitle">Top gainers and top losers collected from Groww.</p>
          <p className="page-subtitle">The backend records price and rank every minute from 9:15 AM to 3:30 PM. Persistent movers are scored from today&apos;s complete price path.</p>
          <p className="page-subtitle">Last fetched: {formatDateTime(response?.fetchedAt)}</p>
        </div>
        <div className="market-refresh-actions">
          {activeCategory?.sourceUrl ? (
            <a className="secondary-button" href={activeCategory.sourceUrl} target="_blank" rel="noreferrer">
              <ExternalLink size={18} />
              Groww
            </a>
          ) : null}
          <div className="market-auto-chip" data-running={persistentResponse?.collectionStatus === 'COLLECTING'}>
            <span />
            {persistentResponse?.collectionStatus === 'COLLECTING'
              ? 'Backend collecting'
              : marketWindowOpen ? 'Collection unavailable' : 'Outside market hours'}
          </div>
          <button className="secondary-button" onClick={() => load(true)} disabled={refreshing}>
            <RefreshCw size={18} />
            {refreshing ? 'Refreshing' : 'Refresh'}
          </button>
        </div>
      </div>

      {error ? <div className="inline-error">{error}</div> : null}

      {loading ? (
        <div className="empty-state">
          <h2>Loading market movers</h2>
          <p>Fetching the latest market mover tables from Groww.</p>
        </div>
      ) : response && activeCategory ? (
        <>
          <div className="market-mover-tabs">
            {tabs.map((tab) => {
              const category = response.categories.find((item) => item.category === tab.code);
              return (
                <button
                  key={tab.code}
                  className={activeTab === tab.code ? 'filter active' : 'filter'}
                  onClick={() => setActiveTab(tab.code)}
                >
                  {iconForTab(tab.code)}
                  <span>{tab.label}</span>
                  <small>{category?.items.length ?? 0}</small>
                </button>
              );
            })}
          </div>

          {activePersistentCategory ? (
            <PersistentMoverTable
              category={activePersistentCategory}
              response={persistentResponse}
              activeWindowMinutes={persistentWindowMinutes}
              onWindowChange={setPersistentWindowMinutes}
            />
          ) : null}

          <MarketMoverTable category={activeCategory} onViewHistory={(item) => setHistorySelection({ category: activeCategory, item })} />

          {historySelection ? (
            <RankHistoryModal
              category={historySelection.category}
              item={historySelection.item}
              onClose={() => setHistorySelection(null)}
            />
          ) : null}
        </>
      ) : (
        <div className="empty-state">
          <h2>No market movers</h2>
          <p>Groww market mover data is unavailable right now.</p>
        </div>
      )}
    </section>
  );
}

function RankHistoryModal({
  category,
  item,
  onClose,
}: {
  category: MarketMoverCategoryResult;
  item: MarketMoverItem;
  onClose: () => void;
}) {
  const symbol = rankSymbol(item);
  const [history, setHistory] = useState<MarketMoverRankHistoryResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const positionPath = history?.items.map((entry) => entry.position).join(' -> ') ?? '';

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError('');
    api.marketMoverRankHistory(category.category, symbol)
      .then((nextHistory) => {
        if (!cancelled) {
          setHistory(nextHistory);
        }
      })
      .catch((historyError) => {
        if (!cancelled) {
          setError(historyError instanceof Error ? historyError.message : 'Unable to load rank history.');
        }
      })
      .finally(() => {
        if (!cancelled) {
          setLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [category.category, symbol]);

  return (
    <div className="modal-backdrop" role="presentation" onMouseDown={onClose}>
      <div className="detail-modal rank-history-modal" role="dialog" aria-modal="true" aria-labelledby="rank-history-title" onMouseDown={(event) => event.stopPropagation()}>
        <div className="modal-header">
          <div>
            <p className="eyebrow">{category.label} History</p>
            <h2 id="rank-history-title">{symbol || item.companyName}</h2>
            <p>{history?.companyName || item.companyName}</p>
          </div>
          <button className="icon-action" onClick={onClose} aria-label="Close rank history">
            <X size={18} />
          </button>
        </div>

        {error ? <div className="inline-error">{error}</div> : null}

        {loading ? (
          <div className="empty-state compact-empty">
            <h2>Loading history</h2>
            <p>Fetching today&apos;s saved position changes.</p>
          </div>
        ) : history?.items.length ? (
          <>
            <div className="manual-source-summary-row">
              <StatusPill label={`${history.totalObservations} observations`} tone="neutral" />
              <StatusPill label={history.tradingDay} tone="neutral" />
            </div>
            <div className="rank-history-path">
              {positionPath}
            </div>
          </>
        ) : (
          <div className="empty-state compact-empty">
            <h2>No full history yet</h2>
            <p>History will build automatically while the backend runs during market hours.</p>
          </div>
        )}

        <div className="modal-footer">
          <button className="secondary-button" onClick={onClose}>Close</button>
        </div>
      </div>
    </div>
  );
}

function formatPrice(value: number) {
  return new Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR', maximumFractionDigits: 2 }).format(value);
}

function formatPercent(value: number) {
  return `${value > 0 ? '+' : ''}${value.toFixed(2)}%`;
}

function formatTime(value: string) {
  return new Intl.DateTimeFormat('en-IN', { hour: '2-digit', minute: '2-digit' }).format(new Date(value));
}

function persistentStatusLabel(item: PersistentMoverItem) {
  return item.status.toLowerCase().split('_').map((part) => part[0].toUpperCase() + part.slice(1)).join(' ');
}

function persistentStatusTone(item: PersistentMoverItem): PillTone {
  if (item.qualified) {
    return item.category === 'top-gainers' ? 'buy' : 'sell';
  }
  if (item.status === 'REVERSING') {
    return 'avoid';
  }
  return 'watch';
}

function persistentWindowLabel(minutes: number | null) {
  return minutes ? `Last ${minutes} min` : 'Full day';
}

function PersistentMoverTable({
  category,
  response,
  activeWindowMinutes,
  onWindowChange,
}: {
  category: PersistentMoverCategoryResult;
  response: PersistentMoversResponse | null;
  activeWindowMinutes: number | null;
  onWindowChange: (minutes: number | null) => void;
}) {
  const minimumObservations = response?.minimumObservations ?? 4;
  return (
    <section className="persistent-movers-section">
      <div className="persistent-movers-heading">
        <div>
          <p className="eyebrow">Price-path analysis</p>
          <h2>{category.label} - {persistentWindowLabel(response?.windowMinutes ?? activeWindowMinutes)}</h2>
        </div>
        <div className="persistent-movers-tools">
          <div className="persistent-window-tabs" aria-label="Persistent mover time window">
            {persistentWindowOptions.map((option) => (
              <button
                key={option.label}
                className={activeWindowMinutes === option.value ? 'filter active' : 'filter'}
                onClick={() => onWindowChange(option.value)}
              >
                {option.label}
              </button>
            ))}
          </div>
          <StatusPill label={`${category.qualifiedCount} qualified / ${category.totalTracked} tracked`} tone="neutral" />
        </div>
      </div>
      {category.items.length ? (
        <div className="table-wrap persistent-mover-table-wrap">
          <table className="persistent-mover-table">
            <thead>
              <tr>
                <th>Stock</th>
                <th>Status</th>
                <th>First seen</th>
                <th>Start price</th>
                <th>Current price</th>
                <th>Move</th>
                <th>Presence</th>
                <th>Direction</th>
                <th>Observations</th>
                <th>Score</th>
              </tr>
            </thead>
            <tbody>
              {category.items.slice(0, 20).map((item) => (
                <tr key={`${item.category}-${item.symbol}`}>
                  <td><strong>{item.symbol}</strong><small>{item.companyName}</small></td>
                  <td><StatusPill label={persistentStatusLabel(item)} tone={persistentStatusTone(item)} /></td>
                  <td>{formatTime(item.firstSeenAt)}</td>
                  <td>{formatPrice(item.firstPrice)}</td>
                  <td>{formatPrice(item.currentPrice)}</td>
                  <td><StatusPill label={formatPercent(item.movePercent)} tone={changeTone(item.movePercent)} /></td>
                  <td>{item.presenceRate.toFixed(0)}%</td>
                  <td>{item.directionRate.toFixed(0)}%</td>
                  <td>{item.observations}/{item.possibleObservations}</td>
                  <td><strong>{item.consistencyScore.toFixed(0)}</strong></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ) : (
        <div className="empty-state compact-empty">
          <h2>Waiting for today&apos;s observations</h2>
          <p>Classification begins after the first capture and needs at least {minimumObservations} observations for qualification.</p>
        </div>
      )}
    </section>
  );
}

function MarketMoverTable({ category, onViewHistory }: { category: MarketMoverCategoryResult; onViewHistory: (item: MarketMoverItem) => void }) {
  if (!category.items.length) {
    return (
      <div className="empty-state">
        <h2>{category.label} unavailable</h2>
        <p>{category.message}</p>
      </div>
    );
  }

  return (
    <div className="table-wrap market-mover-table-wrap">
      <table className="market-mover-table">
        <thead>
          <tr>
            <th>Rank</th>
            <th>Sorted Position</th>
            <th>Last 5 Positions</th>
            <th>Company</th>
            <th>Market Price</th>
            <th>1D Change</th>
            <th>Volume</th>
          </tr>
        </thead>
        <tbody>
          {category.items.map((item) => {
            return (
              <tr key={`${category.category}-${item.rank}-${item.companyName}`}>
                <td>{item.rank}</td>
                <td>
                  <StatusPill label={movementLabel(item)} tone={movementTone(item)} />
                  <small>{item.upwardMoves ?? 0} upward move(s)</small>
                </td>
                <td className="rank-path-cell">
                  <span>{rankHistoryLabel(item)}</span>
                  <button className="link-button" onClick={() => onViewHistory(item)} disabled={!rankSymbol(item)}>
                    View more
                  </button>
                </td>
                <td className="market-mover-company-cell">
                  <strong>{item.companyName}</strong>
                  {item.stockUrl ? (
                    <a className="market-mover-source-link" href={item.stockUrl} target="_blank" rel="noreferrer">
                      {item.matchedSymbol ?? 'Groww'} <ExternalLink size={13} />
                    </a>
                  ) : null}
                </td>
                <td>{item.marketPrice || '-'}</td>
                <td>
                  {item.changeText ? (
                    <StatusPill label={item.changeText} tone={changeTone(item.changePercent)} />
                  ) : (
                    <StatusPill label="No change text" tone="neutral" />
                  )}
                </td>
                <td>{item.volume || '-'}</td>
              </tr>
            );
          })}
        </tbody>
      </table>
    </div>
  );
}

function iconForTab(code: MarketMoverCategoryCode) {
  if (code === 'top-gainers') {
    return <TrendingUp size={16} />;
  }
  return <TrendingDown size={16} />;
}
