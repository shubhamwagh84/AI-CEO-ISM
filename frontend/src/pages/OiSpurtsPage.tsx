import { ExternalLink, Pause, Play, RefreshCw, X } from 'lucide-react';
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api';
import { StatusPill } from '../components/StatusPill';
import type { OiSpurtItem, OiSpurtRankHistoryResponse, OiSpurtsResponse, PillTone } from '../types';

const AUTO_REFRESH_INTERVAL_MS = 2 * 60 * 1000;
const MARKET_OPEN_MINUTE = 9 * 60;
const MARKET_CLOSE_MINUTE = 15 * 60 + 30;

function formatDateTime(value?: string | null) {
  if (!value) {
    return 'No fetch yet';
  }
  return new Intl.DateTimeFormat('en-IN', {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(new Date(value));
}

function formatNumber(value?: number | null, fractionDigits = 0) {
  if (value === null || value === undefined || Number.isNaN(value)) {
    return '-';
  }
  return new Intl.NumberFormat('en-IN', {
    maximumFractionDigits: fractionDigits,
    minimumFractionDigits: fractionDigits,
  }).format(value);
}

function formatPercent(value?: number | null) {
  if (value === null || value === undefined || Number.isNaN(value)) {
    return '-';
  }
  return `${formatNumber(value, 2)}%`;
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

function rankHistoryLabel(item: OiSpurtItem) {
  return (item.rankHistory?.length ? item.rankHistory : [item.rank]).join(' -> ');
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

function autoRefreshStatus(enabled: boolean, marketWindowOpen: boolean) {
  if (!enabled) {
    return 'Stopped';
  }
  return marketWindowOpen ? 'Running' : 'Waiting for 9:00 AM';
}

function movementLabel(item: OiSpurtItem) {
  const improvement = item.rankImprovement ?? 0;
  if (improvement > 0) {
    return `+${improvement} ranks`;
  }
  if (improvement < 0) {
    return `${improvement} ranks`;
  }
  return 'Flat';
}

function movementTone(item: OiSpurtItem): PillTone {
  const improvement = item.rankImprovement ?? 0;
  if (improvement > 0) {
    return 'buy';
  }
  if (improvement < 0) {
    return 'sell';
  }
  return 'neutral';
}

export function OiSpurtsPage() {
  const [response, setResponse] = useState<OiSpurtsResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState('');
  const [autoRefreshEnabled, setAutoRefreshEnabled] = useState(false);
  const [marketWindowOpen, setMarketWindowOpen] = useState(() => isMarketRefreshWindow());
  const [historySelection, setHistorySelection] = useState<OiSpurtItem | null>(null);
  const refreshInFlightRef = useRef(false);

  const load = useCallback(async (isRefresh = false) => {
    if (refreshInFlightRef.current) {
      return;
    }
    refreshInFlightRef.current = true;
    isRefresh ? setRefreshing(true) : setLoading(true);
    setError('');
    try {
      setResponse(await api.oiSpurts(isRefresh));
    } catch (loadError) {
      setError(loadError instanceof Error ? loadError.message : 'Unable to load NSE OI Spurts.');
    } finally {
      refreshInFlightRef.current = false;
      setLoading(false);
      setRefreshing(false);
    }
  }, []);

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
    if (!autoRefreshEnabled) {
      return undefined;
    }
    const interval = window.setInterval(() => {
      if (isMarketRefreshWindow()) {
        setMarketWindowOpen(true);
        void load(true);
      } else {
        setMarketWindowOpen(false);
      }
    }, AUTO_REFRESH_INTERVAL_MS);
    return () => window.clearInterval(interval);
  }, [autoRefreshEnabled, load]);

  const rows = useMemo(() => response?.items ?? [], [response?.items]);

  const toggleAutoRefresh = useCallback(() => {
    setAutoRefreshEnabled((enabled) => {
      const nextEnabled = !enabled;
      if (nextEnabled && isMarketRefreshWindow()) {
        void load(true);
      }
      return nextEnabled;
    });
  }, [load]);

  return (
    <section className="page">
      <div className="page-header">
        <div>
          <p className="eyebrow">NSE Source Agent</p>
          <h1>OI spurts</h1>
          <p className="page-subtitle">Change in open interest collected from NSE India.</p>
          <p className="page-subtitle">Auto refresh runs every 2 minutes from 9:00 AM to 3:30 PM after you start it. Rows are sorted by position movement from market start.</p>
          <p className="page-subtitle">Last fetched: {formatDateTime(response?.fetchedAt)}</p>
        </div>
        <div className="market-refresh-actions">
          <div className="market-auto-chip" data-running={autoRefreshEnabled && marketWindowOpen}>
            <span />
            {autoRefreshStatus(autoRefreshEnabled, marketWindowOpen)}
          </div>
          <button className="secondary-button" onClick={toggleAutoRefresh}>
            {autoRefreshEnabled ? <Pause size={18} /> : <Play size={18} />}
            {autoRefreshEnabled ? 'Stop' : 'Start'}
          </button>
          <button className="secondary-button" onClick={() => load(true)} disabled={refreshing}>
            <RefreshCw size={18} />
            {refreshing ? 'Refreshing' : 'Refresh'}
          </button>
        </div>
      </div>

      {error ? <div className="inline-error">{error}</div> : null}

      {loading ? (
        <div className="empty-state">
          <h2>Loading OI spurts</h2>
          <p>Fetching the latest OI spurt table from NSE India.</p>
        </div>
      ) : response && rows.length ? (
        <>
          <div className="market-manual-sources">
            <div className="section-title">
              <div>
                <h2>Change in Open Interest</h2>
                <span>{response.message}</span>
              </div>
              <a className="secondary-button compact-button" href={response.sourceUrl} target="_blank" rel="noreferrer">
                <ExternalLink size={16} />
                NSE
              </a>
            </div>
          </div>

          <OiSpurtsTable
            items={rows}
            latestOiDate={response.latestOiDate}
            previousOiDate={response.previousOiDate}
            onViewHistory={setHistorySelection}
          />

          {historySelection ? (
            <RankHistoryModal item={historySelection} onClose={() => setHistorySelection(null)} />
          ) : null}
        </>
      ) : (
        <div className="empty-state">
          <h2>No OI spurts</h2>
          <p>{response?.message ?? 'NSE OI spurt data is unavailable right now.'}</p>
        </div>
      )}
    </section>
  );
}

function OiSpurtsTable({
  items,
  latestOiDate,
  previousOiDate,
  onViewHistory,
}: {
  items: OiSpurtItem[];
  latestOiDate: string;
  previousOiDate: string;
  onViewHistory: (item: OiSpurtItem) => void;
}) {
  return (
    <div className="table-wrap market-mover-table-wrap">
      <table className="market-mover-table oi-spurts-table">
        <thead>
          <tr>
            <th>Rank</th>
            <th>Sorted Position</th>
            <th>Last 5 Positions</th>
            <th>Symbol</th>
            <th>Open Interest{latestOiDate ? ` (${latestOiDate})` : ''}</th>
            <th>Open Interest{previousOiDate ? ` (${previousOiDate})` : ''}</th>
            <th>Chng in OI</th>
            <th>% Chng in OI</th>
            <th>Underlying value</th>
          </tr>
        </thead>
        <tbody>
          {items.map((item) => (
            <tr key={`${item.rank}-${item.symbol}`}>
              <td>{item.rank}</td>
              <td>
                <StatusPill label={movementLabel(item)} tone={movementTone(item)} />
                <small>{item.upwardMoves ?? 0} upward move(s)</small>
              </td>
              <td className="rank-path-cell">
                <span>{rankHistoryLabel(item)}</span>
                <button className="link-button" onClick={() => onViewHistory(item)}>
                  View more
                </button>
              </td>
              <td className="market-mover-company-cell">
                <strong>{item.symbol}</strong>
                <Link className="market-mover-source-link" to={`/stocks/${item.symbol}`}>
                  Stock detail
                </Link>
              </td>
              <td>{formatNumber(item.latestOi)}</td>
              <td>{formatNumber(item.previousOi)}</td>
              <td>
                <StatusPill label={formatNumber(item.changeInOi)} tone={changeTone(item.changeInOi)} />
              </td>
              <td>
                <StatusPill label={formatPercent(item.changePercent)} tone={changeTone(item.changePercent)} />
              </td>
              <td>{formatNumber(item.underlyingValue, 2)}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

function RankHistoryModal({ item, onClose }: { item: OiSpurtItem; onClose: () => void }) {
  const [history, setHistory] = useState<OiSpurtRankHistoryResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const positionPath = history?.items.map((entry) => entry.position).join(' -> ') ?? '';

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError('');
    api.oiSpurtRankHistory(item.symbol)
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
  }, [item.symbol]);

  return (
    <div className="modal-backdrop" role="presentation" onMouseDown={onClose}>
      <div className="detail-modal rank-history-modal" role="dialog" aria-modal="true" aria-labelledby="oi-rank-history-title" onMouseDown={(event) => event.stopPropagation()}>
        <div className="modal-header">
          <div>
            <p className="eyebrow">OI Spurt History</p>
            <h2 id="oi-rank-history-title">{item.symbol}</h2>
            <p>Position changes captured today.</p>
          </div>
          <button className="icon-action" onClick={onClose} aria-label="Close OI spurt history">
            <X size={18} />
          </button>
        </div>

        {error ? <div className="inline-error">{error}</div> : null}

        {loading ? (
          <div className="empty-state compact-empty">
            <h2>Loading history</h2>
            <p>Fetching today&apos;s saved OI spurt positions.</p>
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
            <p>History will build while auto refresh runs during market hours.</p>
          </div>
        )}

        <div className="modal-footer">
          <button className="secondary-button" onClick={onClose}>Close</button>
        </div>
      </div>
    </div>
  );
}
