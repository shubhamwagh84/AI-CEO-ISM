import { Eye, HelpCircle, PauseCircle, PlayCircle, Plus, RefreshCw, Search, X, XCircle } from 'lucide-react';
import { useEffect, useMemo, useState } from 'react';
import { api } from '../api';
import { BullishFormulaPanel } from '../components/BullishFormulaPanel';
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

function formatSignedMoney(value?: number | null) {
  if (value == null || Number.isNaN(value)) {
    return '-';
  }
  const sign = value > 0 ? '+' : '';
  return `${sign}Rs ${value.toFixed(2)}`;
}

function formatPercent(value?: number | null) {
  if (value == null || Number.isNaN(value)) {
    return '-';
  }
  const sign = value > 0 ? '+' : '';
  return `${sign}${value.toFixed(2)}%`;
}

function formatNumber(value?: number | null) {
  if (value == null || Number.isNaN(value)) {
    return '-';
  }
  return value.toLocaleString('en-IN');
}

function formatRatio(value?: number | null) {
  if (value == null || Number.isNaN(value)) {
    return '-';
  }
  return `${value.toFixed(2)}x`;
}

function formatRatioPercent(value?: number | null) {
  if (value == null || Number.isNaN(value)) {
    return '-';
  }
  return `${(value * 100).toFixed(0)}%`;
}

function formatOpenInterest(value?: number | null) {
  if (value == null || Number.isNaN(value) || value <= 0) {
    return 'Not applicable';
  }
  return formatNumber(value);
}

function formatSignedNumber(value?: number | null) {
  if (value == null || Number.isNaN(value)) {
    return '-';
  }
  const sign = value > 0 ? '+' : '';
  return `${sign}${formatNumber(value)}`;
}

function oiRangePosition(openInterest?: number | null, dayHigh?: number | null, dayLow?: number | null) {
  if (!openInterest || !dayHigh || !dayLow || openInterest <= 0 || dayHigh <= dayLow) {
    return null;
  }
  return Math.max(0, Math.min(100, ((openInterest - dayLow) / (dayHigh - dayLow)) * 100));
}

function oiReading(openInterest?: number | null, dayHigh?: number | null, dayLow?: number | null) {
  const position = oiRangePosition(openInterest, dayHigh, dayLow);
  if (position == null) {
    return 'Not applicable for equity';
  }
  if (position >= 75) {
    return `Near OI day high (${position.toFixed(0)}%)`;
  }
  if (position <= 25) {
    return `Near OI day low (${position.toFixed(0)}%)`;
  }
  return `Mid OI range (${position.toFixed(0)}%)`;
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

function uniqueItems(items: string[]) {
  return Array.from(new Set(items.filter((item) => item && item.trim())));
}

function rawReviewLogItems(items: string[]) {
  const dashboardPrefixes = [
    'Current price:',
    'Entry price:',
    'P/L:',
    'VWAP:',
    'EMA9:',
    'EMA20:',
    'RSI:',
    'Relative volume:',
    'Previous close:',
    'Net change:',
    'Day change:',
    'Open gap:',
    'Day range position:',
    'Exchange average price:',
    'Computed VWAP vs exchange average gap:',
    'Distance from VWAP:',
    'EMA trend:',
    'Price trend:',
    'ATR:',
    'ADX trend strength:',
    'Volume shock:',
    'Bid/ask spread:',
    'Order book:',
    'Quote freshness:',
  ];
  return uniqueItems(items).filter((item) => !dashboardPrefixes.some((prefix) => item.startsWith(prefix)));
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
  const [autoRefreshEnabled, setAutoRefreshEnabled] = useState(false);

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
          if (scheduleNext && autoRefreshEnabled) {
            timer = window.setTimeout(() => {
              setRefreshing(true);
              load(true);
            }, POSITIONS_AUTO_REFRESH_MS);
          }
        }
      }
    }

    load(autoRefreshEnabled);

    return () => {
      cancelled = true;
      if (timer) {
        window.clearTimeout(timer);
      }
    };
  }, [filter, autoRefreshEnabled]);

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
  const latestReviewedAt = useMemo(() => {
    const reviewedTimes = positions
      .map((position) => position.lastReviewedAt)
      .filter((value): value is string => Boolean(value))
      .map((value) => new Date(value).getTime())
      .filter((value) => Number.isFinite(value));
    if (!reviewedTimes.length) {
      return null;
    }
    return new Date(Math.max(...reviewedTimes)).toISOString();
  }, [positions]);
  const nextReviewAt = useMemo(() => {
    const nextTimes = positions
      .map((position) => position.nextReviewAt)
      .filter((value): value is string => Boolean(value))
      .map((value) => new Date(value).getTime())
      .filter((value) => Number.isFinite(value));
    if (!nextTimes.length) {
      return null;
    }
    return new Date(Math.min(...nextTimes)).toISOString();
  }, [positions]);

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
          <p className="page-subtitle">Track live positions, refresh saved prices, and run an immediate Zerodha review when needed.</p>
        </div>
      </div>

      <div className="positions-toolbar">
        <div className="positions-review-meta">
          <span className={autoRefreshEnabled ? 'positions-live-dot running' : 'positions-live-dot'} />
          <div>
            <strong>Auto refresh {autoRefreshEnabled ? 'started' : 'stopped'}</strong>
            <small>Last review {formatDateTime(latestReviewedAt)} / Next {formatDateTime(nextReviewAt)}</small>
          </div>
        </div>
        <div className="positions-toolbar-actions">
          <button className="secondary-button" onClick={refresh} disabled={refreshing}>
            <RefreshCw size={18} />
            {refreshing ? 'Refreshing' : 'Refresh'}
          </button>
          <button
            className={autoRefreshEnabled ? 'secondary-button auto-refresh-on' : 'secondary-button'}
            onClick={() => setAutoRefreshEnabled((enabled) => !enabled)}
            aria-pressed={autoRefreshEnabled}
          >
            {autoRefreshEnabled ? <PauseCircle size={18} /> : <PlayCircle size={18} />}
            {autoRefreshEnabled ? 'Stop auto' : 'Start auto'}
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
        <div className="table-wrap positions-table-wrap">
          <table className="positions-table">
            <thead>
              <tr>
                <th>Stock</th>
                <th>Side</th>
                <th>Entry</th>
                <th>Current</th>
                <th>P/L</th>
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
  const health = position.intradayHealth;
  const rawLogItems = rawReviewLogItems(position.reviewEvidence);
  const warningItems = uniqueItems(position.reviewWarnings);
  const dayRangePosition = health ? Math.max(0, Math.min(100, health.dayRangePositionPercent)) : 0;
  const vwapTone = health && health.distanceFromVwapPercent >= 0 ? 'positive' : 'negative';
  const trendText = health?.trendStrengthLabel?.toLowerCase() ?? '';
  const trendTone = trendText.includes('choppy') ? 'neutral' : trendText.includes('bullish') ? 'positive' : 'negative';
  const bookText = `${health?.orderBookSignal ?? ''} ${health?.orderBookConfidence ?? ''}`.toLowerCase();
  const bookTone = bookText.includes('low') || bookText.includes('seller') || bookText.includes('missing') ? 'negative' : bookText.includes('buyer') ? 'positive' : 'neutral';

  return (
    <div className="modal-backdrop" role="presentation" onMouseDown={onClose}>
      <div className="detail-modal position-modal intraday-position-modal" role="dialog" aria-modal="true" onMouseDown={(event) => event.stopPropagation()}>
        <div className="modal-header">
          <div>
            <p className="eyebrow">Position #{position.id}</p>
            <h2>{position.symbol} / {position.companyName}</h2>
            <p>{position.exchange} / {position.sector} / Opened {formatDateTime(position.openedAt)}</p>
            <div className="position-header-status">
              <div>
                <span>Next action</span>
                <strong>{labelText(position.suggestionAction)}</strong>
                <small>{position.suggestionStrength}</small>
              </div>
              <div>
                <span>Freshness</span>
                <strong>{health?.quoteFreshness ?? position.sourceStatus}</strong>
                <small>{formatDateTime(health?.lastTradeTime ?? position.lastReviewedAt)}</small>
              </div>
            </div>
          </div>
          <button className="icon-action" aria-label="Close dialog" onClick={onClose}>
            <X size={18} />
          </button>
        </div>

        <div className="position-chip-row">
          <StatusPill label={position.side} tone={position.side === 'BUY' ? 'buy' : 'sell'} />
          <StatusPill label={labelText(position.suggestionAction)} tone={suggestionTone(position.suggestionAction)} />
          <StatusPill label={position.status} tone={position.status === 'OPEN' ? 'buy' : 'neutral'} />
          <span>Review #{position.reviewCount}</span>
          <span>Next {formatDateTime(position.nextReviewAt)}</span>
        </div>

        <section className="position-advice-panel">
          <h3>Latest Advice</h3>
          <p>{position.suggestionSummary}</p>
        </section>

        {health ? (
          <section className="position-intraday-dashboard">
            <article className="position-panel span-2">
              <div className="panel-heading">
                <h3>Price, VWAP & Range</h3>
                <span className={vwapTone}>{formatPercent(health.distanceFromVwapPercent)} from VWAP</span>
              </div>
              <div className="range-meter" aria-label="Day range position">
                <div style={{ width: `${dayRangePosition}%` }} />
              </div>
              <div className="position-field-grid compact">
                <Field label="Current" value={formatMoney(health.currentPrice)} />
                <Field label="Open" value={formatMoney(health.open)} />
                <Field label="Entry price" value={formatMoney(position.entryPrice)} />
                <Field label="P/L" value={formatPercent(position.pnlPercent)} tone={(position.pnlPercent ?? 0) >= 0 ? 'positive' : 'negative'} />
                <Field label="High" value={formatMoney(health.high)} />
                <Field label="Low" value={formatMoney(health.low)} />
                <Field label="Previous close" value={formatMoney(health.previousClose)} help="Yesterday's closing price used as the reference for today's move." />
                <Field label="Quote prev close" value={formatMoney(health.quotePreviousClose)} help="Previous close as received from Zerodha quote OHLC close. It should usually match previous close." />
                <Field label="Net change" value={formatSignedMoney(health.netChange)} tone={(health.netChange ?? 0) >= 0 ? 'positive' : 'negative'} help="Current price minus previous close. Negative means the stock is below yesterday's close." />
                <Field label="Day change" value={formatPercent(health.dayChangePercent)} tone={health.dayChangePercent >= 0 ? 'positive' : 'negative'} help="Net change shown as a percentage of previous close." />
                <Field label="Open gap" value={formatPercent(health.openGapPercent)} tone={health.openGapPercent >= 0 ? 'positive' : 'negative'} />
                <Field label="Day range position" value={`${health.dayRangePositionPercent.toFixed(2)}%`} help="Where current price sits between today's low and high. 0% is day low, 100% is day high." />
              </div>
              <div className="position-compare-row">
                <Field label="VWAP" value={formatMoney(health.computedVwap)} help="Our candle-based volume weighted average price: sum(price * volume) divided by sum(volume)." />
                <Field label="Exchange avg price" value={formatMoney(health.exchangeAveragePrice)} help="Zerodha quote average_price, an exchange/session average trade price used as a cross-check." />
                <Field label="Distance from VWAP" value={formatPercent(health.distanceFromVwapPercent)} tone={vwapTone} help="Current price compared with our VWAP. Below VWAP can show intraday weakness." />
                <Field label="VWAP sanity gap" value={formatPercent(health.vwapSanityGapPercent)} tone={Math.abs(health.vwapSanityGapPercent ?? 0) > 0.75 ? 'negative' : 'neutral'} help="Difference between our computed VWAP and Zerodha exchange average price. Large gap means data/calculation should be checked." />
              </div>
            </article>

            <article className="position-panel">
              <div className="panel-heading">
                <h3>Trend Strength</h3>
                <span className={trendTone}>{health.trendStrengthLabel}</span>
              </div>
              <div className="position-field-grid">
                <Field label="EMA trend" value={health.emaTrendState} />
                <Field label="EMA9" value={formatMoney(health.ema9)} />
                <Field label="EMA20" value={formatMoney(health.ema20)} />
                <Field label="RSI" value={health.rsi.toFixed(2)} />
                <Field label="Price trend" value={health.priceTrendState} />
                <Field label="ATR" value={`${formatMoney(health.atr)} / ${formatPercent(health.atrPercent)}`} />
                <Field label="ATR stop distance" value={formatMoney(health.atrStopDistance)} />
                <Field label="ADX" value={health.adx == null ? '-' : health.adx.toFixed(2)} />
                <Field label="+DI / -DI" value={`${health.plusDi == null ? '-' : health.plusDi.toFixed(2)} / ${health.minusDi == null ? '-' : health.minusDi.toFixed(2)}`} />
              </div>
            </article>

            <article className="position-panel">
              <div className="panel-heading">
                <h3>Volume</h3>
                <span>{health.volumeShockLabel}</span>
              </div>
              <div className="position-field-grid">
                <Field label="Volume" value={formatNumber(health.volume)} />
                <Field label="Average volume" value={formatNumber(health.averageVolume)} />
                <Field label="Relative volume" value={formatRatio(health.relativeVolume)} />
                <Field label="Volume shock" value={`${health.volumeShockLabel} / ${formatRatioPercent(health.relativeVolume)} of avg`} />
                <Field label="Last quantity" value={formatNumber(health.lastQuantity)} />
              </div>
            </article>

            <article className="position-panel span-2">
              <div className="panel-heading">
                <h3>Order Book & Depth</h3>
                <span className={bookTone}>{health.orderBookSignal} / {health.orderBookConfidence}</span>
              </div>
              <div className="order-book-table">
                <div>
                  <span>Best bid</span>
                  <strong>{formatMoney(health.bestBid)}</strong>
                  <small>{formatNumber(health.bestBidQuantity)} qty / {formatNumber(health.bestBidOrders)} orders</small>
                </div>
                <div>
                  <span>Best ask</span>
                  <strong>{formatMoney(health.bestAsk)}</strong>
                  <small>{formatNumber(health.bestAskQuantity)} qty / {formatNumber(health.bestAskOrders)} orders</small>
                </div>
                <div>
                  <span>Buy side</span>
                  <strong>{formatNumber(health.buyQuantity)}</strong>
                  <small>{formatNumber(health.buyDepthQuantity)} visible depth</small>
                </div>
                <div>
                  <span>Sell side</span>
                  <strong>{formatNumber(health.sellQuantity)}</strong>
                  <small>{formatNumber(health.sellDepthQuantity)} visible depth</small>
                </div>
              </div>
              <div className="position-compare-row">
                <Field label="Spread" value={formatPercent(health.spreadPercent)} />
                <Field label="Order book" value={health.orderBookSignal} tone={bookTone} />
                <Field label="Depth imbalance" value={health.orderBookImbalancePercent == null ? '-' : `${health.orderBookImbalancePercent.toFixed(0)}%`} tone={bookTone} />
                <Field label="Confidence" value={health.orderBookConfidence} tone={bookTone} />
              </div>
            </article>

            <article className="position-panel">
              <div className="panel-heading">
                <h3>Risk & Levels</h3>
                <span>{position.suggestionStrength}</span>
              </div>
              <div className="position-field-grid">
                <Field label="Target 1" value={formatMoney(position.target1)} />
                <Field label="Target 2" value={formatMoney(position.target2)} />
                <Field label="Stop-loss" value={formatMoney(position.stopLoss)} />
                <Field label="Lower circuit" value={formatMoney(health.lowerCircuitLimit)} />
                <Field label="Upper circuit" value={formatMoney(health.upperCircuitLimit)} />
                <Field label="To upper circuit" value={formatPercent(health.distanceFromUpperCircuitPercent)} />
                <Field label="From lower circuit" value={formatPercent(health.distanceFromLowerCircuitPercent)} />
              </div>
            </article>

            <article className="position-panel">
              <div className="panel-heading">
                <h3>F&O / Freshness</h3>
                <span>{health.quoteFreshness}</span>
              </div>
              <div className="position-field-grid">
                <Field label="OI" value={formatOpenInterest(health.openInterest)} help="Open interest applies to futures/options contracts. For equity symbols this is usually not applicable." />
                <Field label="OI day high" value={formatOpenInterest(health.openInterestDayHigh)} help="Highest open interest seen today for an F&O instrument." />
                <Field label="OI day low" value={formatOpenInterest(health.openInterestDayLow)} help="Lowest open interest seen today for an F&O instrument." />
                <Field label="OI reading" value={oiReading(health.openInterest, health.openInterestDayHigh, health.openInterestDayLow)} help="Shows whether current OI is near today's high, low, or middle. Equity symbols show not applicable." />
                <Field label="OI change" value={health.openInterestChange == null ? '-' : formatSignedNumber(health.openInterestChange)} help="Current OI minus previous saved review OI. Requires at least two reviews of an F&O instrument." />
                <Field label="OI change %" value={formatPercent(health.openInterestChangePercent)} help="OI change compared with previous saved review OI." />
                <Field label="F&O buildup" value={health.futuresBuildUp || 'Not available'} help="Price up + OI up = Long buildup. Price down + OI up = Short buildup. Price up + OI down = Short covering. Price down + OI down = Long unwinding." />
                <Field label="Quote time" value={formatDateTime(health.quoteTimestamp)} />
                <Field label="Last trade" value={formatDateTime(health.lastTradeTime)} />
              </div>
            </article>
          </section>
        ) : null}

        <details className="expandable-section modal-expandable-section">
          <summary>
            <span>Bullish probability formula</span>
            <small>{position.bullishProbability?.totalScore ?? '-'}/100</small>
          </summary>
          <BullishFormulaPanel position={position} />
        </details>

        {rawLogItems.length ? (
          <details className="expandable-section modal-expandable-section">
            <summary>
              <span>Raw Review Log</span>
              <small>{rawLogItems.length} items</small>
            </summary>
            <ul>
              {rawLogItems.map((item, index) => <li key={`${index}-${item}`}>{item}</li>)}
            </ul>
          </details>
        ) : null}

        {warningItems.length ? (
          <details className="expandable-section modal-expandable-section" open>
            <summary>
              <span>Warnings</span>
              <small>{warningItems.length} items</small>
            </summary>
            <ul>
              {warningItems.map((item, index) => <li key={`${index}-${item}`}>{item}</li>)}
            </ul>
          </details>
        ) : null}

        {position.lastError ? (
          <section className="modal-section">
            <h3>Last error</h3>
            <p>{position.lastError}</p>
          </section>
        ) : null}

        <div className="modal-footer sticky-footer">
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

  /*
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

        {position.intradayHealth ? (
          <section className="position-health-grid">
            <article>
              <h3>Price Reference</h3>
              <DetailMetric label="Current" value={formatMoney(position.intradayHealth.currentPrice)} />
              <DetailMetric label="Previous close" value={formatMoney(position.intradayHealth.previousClose)} />
              <DetailMetric label="Quote prev close" value={formatMoney(position.intradayHealth.quotePreviousClose)} />
              <DetailMetric label="Net change" value={formatSignedMoney(position.intradayHealth.netChange)} />
              <DetailMetric label="Day change" value={formatPercent(position.intradayHealth.dayChangePercent)} />
              <DetailMetric label="Open / High / Low" value={`${formatMoney(position.intradayHealth.open)} / ${formatMoney(position.intradayHealth.high)} / ${formatMoney(position.intradayHealth.low)}`} />
            </article>
            <article>
              <h3>VWAP Sanity</h3>
              <DetailMetric label="Computed VWAP" value={formatMoney(position.intradayHealth.computedVwap)} />
              <DetailMetric label="Exchange avg price" value={formatMoney(position.intradayHealth.exchangeAveragePrice)} />
              <DetailMetric label="VWAP sanity gap" value={formatPercent(position.intradayHealth.vwapSanityGapPercent)} />
              <DetailMetric label="VWAP distance" value={formatPercent(position.intradayHealth.distanceFromVwapPercent)} />
              <DetailMetric label="Open gap" value={formatPercent(position.intradayHealth.openGapPercent)} />
              <DetailMetric label="Range position" value={`${position.intradayHealth.dayRangePositionPercent.toFixed(0)}%`} />
            </article>
            <article>
              <h3>Trend Strength</h3>
              <DetailMetric label="EMA state" value={position.intradayHealth.emaTrendState} />
              <DetailMetric label="Price state" value={position.intradayHealth.priceTrendState} />
              <DetailMetric label="ATR" value={`${formatMoney(position.intradayHealth.atr)} (${formatPercent(position.intradayHealth.atrPercent)})`} />
              <DetailMetric label="ATR stop distance" value={formatMoney(position.intradayHealth.atrStopDistance)} />
              <DetailMetric label="ADX" value={position.intradayHealth.adx == null ? '-' : position.intradayHealth.adx.toFixed(2)} />
              <DetailMetric label="+DI / -DI" value={`${position.intradayHealth.plusDi == null ? '-' : position.intradayHealth.plusDi.toFixed(2)} / ${position.intradayHealth.minusDi == null ? '-' : position.intradayHealth.minusDi.toFixed(2)}`} />
              <DetailMetric label="Strength" value={position.intradayHealth.trendStrengthLabel} />
            </article>
            <article>
              <h3>Volume & Liquidity</h3>
              <DetailMetric label="Volume" value={formatNumber(position.intradayHealth.volume)} />
              <DetailMetric label="Average volume" value={formatNumber(position.intradayHealth.averageVolume)} />
              <DetailMetric label="Relative volume" value={formatRatio(position.intradayHealth.relativeVolume)} />
              <DetailMetric label="Last quantity" value={formatNumber(position.intradayHealth.lastQuantity)} />
              <DetailMetric label="Volume shock" value={position.intradayHealth.volumeShockLabel} />
            </article>
            <article>
              <h3>Order Book</h3>
              <DetailMetric label="Best bid" value={`${formatMoney(position.intradayHealth.bestBid)} / ${formatNumber(position.intradayHealth.bestBidQuantity)} / ${formatNumber(position.intradayHealth.bestBidOrders)} orders`} />
              <DetailMetric label="Best ask" value={`${formatMoney(position.intradayHealth.bestAsk)} / ${formatNumber(position.intradayHealth.bestAskQuantity)} / ${formatNumber(position.intradayHealth.bestAskOrders)} orders`} />
              <DetailMetric label="Spread" value={formatPercent(position.intradayHealth.spreadPercent)} />
              <DetailMetric label="Imbalance" value={`${position.intradayHealth.orderBookSignal}${position.intradayHealth.orderBookImbalancePercent == null ? '' : ` (${position.intradayHealth.orderBookImbalancePercent.toFixed(0)}%)`}`} />
              <DetailMetric label="Confidence" value={position.intradayHealth.orderBookConfidence} />
            </article>
            <article>
              <h3>Depth & Flow</h3>
              <DetailMetric label="Buy quantity" value={formatNumber(position.intradayHealth.buyQuantity)} />
              <DetailMetric label="Sell quantity" value={formatNumber(position.intradayHealth.sellQuantity)} />
              <DetailMetric label="Buy depth" value={formatNumber(position.intradayHealth.buyDepthQuantity)} />
              <DetailMetric label="Sell depth" value={formatNumber(position.intradayHealth.sellDepthQuantity)} />
            </article>
            <article>
              <h3>Limits / OI</h3>
              <DetailMetric label="Lower circuit" value={formatMoney(position.intradayHealth.lowerCircuitLimit)} />
              <DetailMetric label="Upper circuit" value={formatMoney(position.intradayHealth.upperCircuitLimit)} />
              <DetailMetric label="From lower circuit" value={formatPercent(position.intradayHealth.distanceFromLowerCircuitPercent)} />
              <DetailMetric label="To upper circuit" value={formatPercent(position.intradayHealth.distanceFromUpperCircuitPercent)} />
              <DetailMetric label="OI" value={formatNumber(position.intradayHealth.openInterest)} />
              <DetailMetric label="OI day high" value={formatNumber(position.intradayHealth.openInterestDayHigh)} />
              <DetailMetric label="OI day low" value={formatNumber(position.intradayHealth.openInterestDayLow)} />
            </article>
            <article>
              <h3>Freshness</h3>
              <DetailMetric label="Quote freshness" value={position.intradayHealth.quoteFreshness} />
              <DetailMetric label="Quote timestamp" value={formatDateTime(position.intradayHealth.quoteTimestamp)} />
              <DetailMetric label="Last trade" value={formatDateTime(position.intradayHealth.lastTradeTime)} />
            </article>
          </section>
        ) : null}

        <details className="expandable-section modal-expandable-section">
          <summary>
            <span>Bullish probability formula</span>
            <small>{position.bullishProbability?.totalScore ?? '—'}/100</small>
          </summary>
          <BullishFormulaPanel position={position} />
        </details>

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
  */
}

function DetailMetric({ label, value }: { label: string; value: string }) {
  return (
    <div className="detail-metric">
      <span>{label}</span>
      <strong>{value}</strong>
    </div>
  );
}

function Field({
  label,
  value,
  tone = 'neutral',
  help,
}: {
  label: string;
  value: string;
  tone?: 'positive' | 'negative' | 'neutral';
  help?: string;
}) {
  return (
    <div className={`position-field ${tone}`}>
      <span className="position-field-label">
        {label}
        {help ? (
          <button className="field-help" type="button" title={help} aria-label={`${label} help`}>
            <HelpCircle size={13} />
          </button>
        ) : null}
      </span>
      <strong>{value}</strong>
    </div>
  );
}
