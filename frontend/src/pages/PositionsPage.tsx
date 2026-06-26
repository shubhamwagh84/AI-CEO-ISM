import { Eye, RefreshCw, X } from 'lucide-react';
import { useEffect, useMemo, useState } from 'react';
import { api } from '../api';
import { StatusPill } from '../components/StatusPill';
import type { OpenPositionItem } from '../types';

type StatusFilter = 'OPEN' | 'ALL' | 'CLOSED';

function formatDateTime(value?: string | null) {
  if (!value) {
    return '-';
  }
  return new Intl.DateTimeFormat('en-IN', {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(new Date(value));
}

function formatMoney(value?: number | null) {
  if (value == null || Number.isNaN(value)) {
    return '-';
  }
  return `Rs ${value.toFixed(2)}`;
}

function formatPercent(value?: number | null) {
  if (value == null || Number.isNaN(value)) {
    return '-';
  }
  const sign = value > 0 ? '+' : '';
  return `${sign}${value.toFixed(2)}%`;
}

function suggestionTone(value: string) {
  const normalized = value.toUpperCase();
  if (normalized.includes('BOOK') || normalized.includes('TRAIL') || normalized === 'HOLD') {
    return 'buy';
  }
  if (normalized.includes('CUT') || normalized.includes('EXIT')) {
    return 'sell';
  }
  return 'watch';
}

function labelText(value: string) {
  return value.split('_').join(' ');
}

export function PositionsPage() {
  const [positions, setPositions] = useState<OpenPositionItem[]>([]);
  const [filter, setFilter] = useState<StatusFilter>('OPEN');
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [checkingNow, setCheckingNow] = useState(false);
  const [error, setError] = useState('');
  const [selectedPosition, setSelectedPosition] = useState<OpenPositionItem | null>(null);
  const [closingId, setClosingId] = useState<number | null>(null);

  useEffect(() => {
    let cancelled = false;

    async function load() {
      try {
        const nextPositions = await api.positions(filter);
        if (!cancelled) {
          setPositions(nextPositions);
        }
      } catch (loadError) {
        if (!cancelled) {
          setError(loadError instanceof Error ? loadError.message : 'Unable to load open positions.');
        }
      } finally {
        if (!cancelled) {
          setLoading(false);
          setRefreshing(false);
        }
      }
    }

    load();
    const timer = window.setInterval(() => {
      setRefreshing(true);
      load();
    }, 30000);

    return () => {
      cancelled = true;
      window.clearInterval(timer);
    };
  }, [filter]);

  useEffect(() => {
    if (!selectedPosition) {
      return;
    }
    const latest = positions.find((position) => position.id === selectedPosition.id);
    if (latest) {
      setSelectedPosition(latest);
    }
  }, [positions, selectedPosition]);

  const filtered = useMemo(() => positions, [positions]);

  async function refresh() {
    setRefreshing(true);
    setError('');
    try {
      setPositions(await api.positions(filter));
    } catch (refreshError) {
      setError(refreshError instanceof Error ? refreshError.message : 'Unable to refresh positions.');
    } finally {
      setRefreshing(false);
    }
  }

  async function reviewNow() {
    setCheckingNow(true);
    setError('');
    try {
      await api.reviewPositionsNow();
      setPositions(await api.positions(filter));
    } catch (reviewError) {
      setError(reviewError instanceof Error ? reviewError.message : 'Unable to run a manual review.');
    } finally {
      setCheckingNow(false);
    }
  }

  async function closePosition(position: OpenPositionItem) {
    setClosingId(position.id);
    setError('');
    try {
      const updated = await api.closePosition(position.id);
      if (selectedPosition?.id === updated.id) {
        setSelectedPosition(updated);
      }
      await refresh();
    } catch (closeError) {
      setError(closeError instanceof Error ? closeError.message : 'Unable to close the position.');
    } finally {
      setClosingId(null);
    }
  }

  return (
    <section className="page">
      <div className="page-header">
        <div>
          <p className="eyebrow">Position Management</p>
          <h1>Open positions</h1>
          <p className="page-subtitle">Refresh reloads saved position rows. Check now forces an immediate live review for all open positions and updates current price, P/L, and next action.</p>
        </div>
        <button className="secondary-button" onClick={refresh} disabled={refreshing}>
          <RefreshCw size={18} />
          {refreshing ? 'Refreshing' : 'Refresh'}
        </button>
        <button className="secondary-button" onClick={reviewNow} disabled={checkingNow}>
          <RefreshCw size={18} />
          {checkingNow ? 'Checking' : 'Check now'}
        </button>
      </div>

      {error ? <div className="inline-error"><span>{error}</span></div> : null}

      <div className="filter-bar">
        {(['OPEN', 'ALL', 'CLOSED'] as StatusFilter[]).map((item) => (
          <button key={item} className={filter === item ? 'filter active' : 'filter'} onClick={() => setFilter(item)}>
            {item}
          </button>
        ))}
      </div>

      {loading ? (
        <div className="empty-state">
          <h2>Loading positions</h2>
          <p>Checking whether any active trades are being tracked already.</p>
        </div>
      ) : filtered.length ? (
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Stock</th>
                <th>Side</th>
                <th>Entry</th>
                <th>Current</th>
                <th>P/L</th>
                <th>Next action</th>
                <th>Last review</th>
                <th>Next review</th>
                <th>Status</th>
                <th>View</th>
              </tr>
            </thead>
            <tbody>
              {filtered.map((position) => (
                <tr key={position.id}>
                  <td>
                    <strong>{position.symbol}</strong>
                    <small>{position.companyName}</small>
                  </td>
                  <td>
                    <StatusPill label={position.side} tone={position.side === 'BUY' ? 'buy' : 'sell'} />
                  </td>
                  <td>{formatMoney(position.entryPrice)}</td>
                  <td>{formatMoney(position.currentPrice)}</td>
                  <td>{formatPercent(position.pnlPercent)}</td>
                  <td>
                    <StatusPill label={labelText(position.suggestionAction)} tone={suggestionTone(position.suggestionAction)} />
                    <small>{position.suggestionStrength}</small>
                  </td>
                  <td>{formatDateTime(position.lastReviewedAt)}</td>
                  <td>{formatDateTime(position.nextReviewAt)}</td>
                  <td>
                    <StatusPill label={position.status} tone={position.status === 'OPEN' ? 'buy' : 'neutral'} />
                  </td>
                  <td className="position-action-cell">
                    <button className="icon-action" aria-label={`View ${position.symbol}`} onClick={() => setSelectedPosition(position)}>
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
          <h2>No positions yet</h2>
          <p>Open a trade from the Opportunities page and it will appear here for live monitoring.</p>
        </div>
      )}

      {selectedPosition ? (
        <PositionDetailModal
          position={selectedPosition}
          onClose={() => setSelectedPosition(null)}
          onClosePosition={() => closePosition(selectedPosition)}
          closing={closingId === selectedPosition.id}
        />
      ) : null}
    </section>
  );
}

function PositionDetailModal({
  position,
  onClose,
  onClosePosition,
  closing,
}: {
  position: OpenPositionItem;
  onClose: () => void;
  onClosePosition: () => void;
  closing: boolean;
}) {
  return (
    <div className="modal-backdrop" role="presentation" onMouseDown={onClose}>
      <div className="detail-modal position-modal" role="dialog" aria-modal="true" onMouseDown={(event) => event.stopPropagation()}>
        <div className="modal-header">
          <div>
            <p className="eyebrow">Position #{position.id}</p>
            <h2>{position.symbol} · {position.companyName}</h2>
            <p>{position.sector} · Opened {formatDateTime(position.openedAt)}</p>
          </div>
          <button className="icon-action" aria-label="Close dialog" onClick={onClose}>
            <X size={18} />
          </button>
        </div>

        <div className="modal-status-row">
          <StatusPill label={position.side} tone={position.side === 'BUY' ? 'buy' : 'sell'} />
          <StatusPill label={labelText(position.suggestionAction)} tone={suggestionTone(position.suggestionAction)} />
          <strong>{formatPercent(position.pnlPercent)}</strong>
          <span>{position.suggestionStrength}</span>
          <StatusPill label={position.status} tone={position.status === 'OPEN' ? 'buy' : 'neutral'} />
        </div>

        <div className="detail-grid">
          <DetailMetric label="Entry" value={formatMoney(position.entryPrice)} />
          <DetailMetric label="Current" value={formatMoney(position.currentPrice)} />
          <DetailMetric label="Target 1" value={formatMoney(position.target1)} />
          <DetailMetric label="Target 2" value={formatMoney(position.target2)} />
          <DetailMetric label="Stop-loss" value={formatMoney(position.stopLoss)} />
          <DetailMetric label="Review count" value={String(position.reviewCount)} />
        </div>

        <section className="modal-section">
          <h3>Latest advice</h3>
          <p>{position.suggestionSummary}</p>
        </section>

        <section className="modal-section">
          <h3>Evidence</h3>
          <ul>
            {position.reviewEvidence.map((item, index) => <li key={`${index}-${item}`}>{item}</li>)}
          </ul>
        </section>

        <section className="modal-section">
          <h3>Warnings</h3>
          <ul>
            {position.reviewWarnings.map((item, index) => <li key={`${index}-${item}`}>{item}</li>)}
          </ul>
        </section>

        {position.lastError ? (
          <section className="modal-section">
            <h3>Last error</h3>
            <p>{position.lastError}</p>
          </section>
        ) : null}

        <div className="modal-footer">
          {position.status === 'OPEN' ? (
            <button className="primary-button" onClick={onClosePosition} disabled={closing}>
              {closing ? 'Closing' : 'Close position'}
            </button>
          ) : null}
          <button className="secondary-button" onClick={onClose}>Done</button>
        </div>
      </div>
    </div>
  );
}

function DetailMetric({ label, value }: { label: string; value: string }) {
  return (
    <div className="detail-metric">
      <span>{label}</span>
      <strong>{value}</strong>
    </div>
  );
}
