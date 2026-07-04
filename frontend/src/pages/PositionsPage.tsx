import { Eye, Plus, RefreshCw, Search, X, XCircle } from 'lucide-react';
import { useEffect, useMemo, useState } from 'react';
import { api } from '../api';
import { StatusPill } from '../components/StatusPill';
import type { OpenPositionItem, OpenPositionRequest, StockSearchItem } from '../types';

type StatusFilter = 'OPEN' | 'ALL' | 'CLOSED';

const POSITIONS_AUTO_REFRESH_MS = 10000;

function formatDateTime(value?: string | null) {
  if (!value) {
    return '-';
  }
  return new Intl.DateTimeFormat('en-IN', {
    dateStyle: 'medium',
    timeStyle: 'medium',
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

function positiveNumber(value: string) {
  const number = Number(value);
  return Number.isFinite(number) && number > 0 ? number : null;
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
  const [addModalOpen, setAddModalOpen] = useState(false);

  useEffect(() => {
    let cancelled = false;
    let timer: number | undefined;

    async function load(scheduleNext = false) {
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
          if (scheduleNext) {
            timer = window.setTimeout(() => {
              setRefreshing(true);
              load(true);
            }, POSITIONS_AUTO_REFRESH_MS);
          }
        }
      }
    }

    load(true);

    return () => {
      cancelled = true;
      if (timer) {
        window.clearTimeout(timer);
      }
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
        <button className="primary-button" onClick={() => setAddModalOpen(true)}>
          <Plus size={18} />
          Add Position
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
                <th>Actions</th>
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
                    {position.status === 'OPEN' ? (
                      <button
                        className="icon-action danger-action"
                        aria-label={`Close ${position.symbol}`}
                        title="Close position"
                        onClick={() => closePosition(position)}
                        disabled={closingId === position.id}
                      >
                        <XCircle size={17} />
                      </button>
                    ) : null}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ) : (
        <div className="empty-state">
          <h2>No positions yet</h2>
          <p>Open a trade from Opportunities or add a stock manually to start live monitoring.</p>
        </div>
      )}

      {addModalOpen ? (
        <AddPositionModal
          onClose={() => setAddModalOpen(false)}
          onCreated={async (position) => {
            setAddModalOpen(false);
            setSelectedPosition(position);
            await refresh();
          }}
        />
      ) : null}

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

function AddPositionModal({
  onClose,
  onCreated,
}: {
  onClose: () => void;
  onCreated: (position: OpenPositionItem) => void | Promise<void>;
}) {
  const [query, setQuery] = useState('');
  const [results, setResults] = useState<StockSearchItem[]>([]);
  const [selectedStock, setSelectedStock] = useState<StockSearchItem | null>(null);
  const [side, setSide] = useState<'BUY' | 'SELL'>('BUY');
  const [entryPrice, setEntryPrice] = useState('');
  const [quantity, setQuantity] = useState('1');
  const [searching, setSearching] = useState(false);
  const [loadingQuote, setLoadingQuote] = useState(false);
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState('');
  const [quoteWarning, setQuoteWarning] = useState('');
  const [liveQuotePrice, setLiveQuotePrice] = useState<number | null>(null);

  async function searchStocks() {
    const normalized = query.trim();
    if (normalized.length < 2) {
      setMessage('Enter at least 2 characters to search.');
      return;
    }
    setSearching(true);
    setMessage('');
    setSelectedStock(null);
    setQuoteWarning('');
    setLiveQuotePrice(null);
    try {
      const matches = await api.searchStocks(normalized, 15);
      setResults(matches);
      if (!matches.length) {
        setMessage('No Zerodha instrument matched this company or symbol.');
      }
    } catch (searchError) {
      setMessage(searchError instanceof Error ? searchError.message : 'Unable to search stocks.');
    } finally {
      setSearching(false);
    }
  }

  async function selectStock(stock: StockSearchItem) {
    setSelectedStock(stock);
    setMessage('');
    setQuoteWarning('');
    setLiveQuotePrice(null);
    setLoadingQuote(true);
    try {
      const quote = await api.zerodhaQuote(stock.symbol, stock.exchange);
      if (quote.lastPrice && quote.lastPrice > 0) {
        setLiveQuotePrice(quote.lastPrice);
        setEntryPrice(String(quote.lastPrice));
      } else {
        setQuoteWarning(quote.message || 'Live quote was unavailable, so enter the entry price manually.');
      }
    } catch (quoteError) {
      setQuoteWarning(quoteError instanceof Error ? quoteError.message : 'Live quote was unavailable, so enter the entry price manually.');
    } finally {
      setLoadingQuote(false);
    }
  }

  async function createPosition() {
    const price = positiveNumber(entryPrice);
    let stockToOpen = selectedStock;
    if (!stockToOpen && results.length) {
      stockToOpen = results[0];
      setSelectedStock(stockToOpen);
    }
    if (!stockToOpen) {
      const normalized = query.trim();
      if (normalized.length < 2) {
        setMessage('Enter a company name or symbol first.');
        return;
      }
      setSaving(true);
      setMessage('');
      try {
        const matches = await api.searchStocks(normalized, 1);
        if (!matches.length) {
          setMessage('No Zerodha instrument matched this company or symbol.');
          return;
        }
        stockToOpen = matches[0];
        setResults(matches);
        setSelectedStock(stockToOpen);
      } catch (searchError) {
        setMessage(searchError instanceof Error ? searchError.message : 'Unable to search stocks.');
        return;
      } finally {
        setSaving(false);
      }
    }
    if (!stockToOpen) {
      setMessage('Select a stock from the search result first.');
      return;
    }
    if (price && liveQuotePrice && liveQuotePrice > 0) {
      const driftPercent = Math.abs(price - liveQuotePrice) / liveQuotePrice * 100;
      if (driftPercent > 2) {
        setMessage(`Entry price is too far from live price. Live price is Rs ${liveQuotePrice.toFixed(2)} and max allowed drift is 2%.`);
        return;
      }
    }

    const payload: OpenPositionRequest = {
      scanId: null,
      symbol: stockToOpen.symbol,
      companyName: stockToOpen.companyName,
      sector: stockToOpen.sector,
      exchange: stockToOpen.exchange,
      side,
      entryPrice: price,
      target1: null,
      target2: null,
      stopLoss: null,
      quantity: positiveNumber(quantity) ?? 1,
      originAction: side,
      originRank: 0,
      originConfidence: 0,
    };

    setSaving(true);
    setMessage('');
    try {
      const created = await api.openPosition(payload);
      await onCreated(created);
    } catch (createError) {
      setMessage(createError instanceof Error ? createError.message : 'Unable to add position.');
    } finally {
      setSaving(false);
    }
  }

  return (
    <div className="modal-backdrop" role="presentation" onMouseDown={onClose}>
      <div className="detail-modal add-position-modal" role="dialog" aria-modal="true" onMouseDown={(event) => event.stopPropagation()}>
        <div className="modal-header">
          <div>
            <p className="eyebrow">Manual Tracking</p>
            <h2>Add position</h2>
            <p>Search Zerodha instruments, select the exact exchange symbol, then start live review.</p>
          </div>
          <button className="icon-action" aria-label="Close dialog" onClick={onClose}>
            <X size={18} />
          </button>
        </div>

        <section className="modal-section manual-position-section">
          <div className="stock-search-row">
            <input
              value={query}
              onChange={(event) => setQuery(event.target.value)}
              onKeyDown={(event) => {
                if (event.key === 'Enter') {
                  searchStocks();
                }
              }}
              placeholder="Company name or symbol"
            />
            <button className="secondary-button" onClick={searchStocks} disabled={searching}>
              <Search size={17} />
              {searching ? 'Searching' : 'Search'}
            </button>
          </div>

          {results.length ? (
            <div className="stock-search-results">
              {results.map((stock) => {
                const active = selectedStock?.symbol === stock.symbol && selectedStock.exchange === stock.exchange;
                return (
                  <button
                    key={`${stock.exchange}-${stock.symbol}`}
                    className={active ? 'stock-search-result active' : 'stock-search-result'}
                    onClick={() => selectStock(stock)}
                  >
                    <strong>{stock.symbol}</strong>
                    <span>{stock.companyName}</span>
                    <small>{stock.exchange} / {stock.sector}</small>
                  </button>
                );
              })}
            </div>
          ) : null}
        </section>

        <section className="modal-section position-entry-panel">
          <div className="position-side-toggle">
            <button className={side === 'BUY' ? 'filter active' : 'filter'} onClick={() => setSide('BUY')}>BUY</button>
            <button className={side === 'SELL' ? 'filter active' : 'filter'} onClick={() => setSide('SELL')}>SELL</button>
          </div>
          <div className="position-entry-grid">
            <label>
              <span>Entry price</span>
              <input type="number" min="0" step="0.05" value={entryPrice} onChange={(event) => setEntryPrice(event.target.value)} placeholder="Use live price" />
            </label>
            <label>
              <span>Quantity</span>
              <input type="number" min="1" step="1" value={quantity} onChange={(event) => setQuantity(event.target.value)} />
            </label>
          </div>
          {selectedStock ? (
            <p className="position-entry-message">
              Selected {selectedStock.exchange}:{selectedStock.symbol}. {loadingQuote ? 'Loading live quote...' : liveQuotePrice ? `Live price Rs ${liveQuotePrice.toFixed(2)} loaded. Leave entry blank to use live price.` : 'Leave entry blank to use live price when available.'}
            </p>
          ) : null}
          {quoteWarning ? <p className="position-entry-message warning-message">{quoteWarning}</p> : null}
          {message ? <p className="position-entry-message">{message}</p> : null}
        </section>

        <div className="modal-footer">
          <button className="secondary-button" onClick={onClose}>Cancel</button>
          <button className="primary-button" onClick={createPosition} disabled={saving}>
            {saving ? 'Adding' : 'Add position'}
          </button>
        </div>
      </div>
    </div>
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
