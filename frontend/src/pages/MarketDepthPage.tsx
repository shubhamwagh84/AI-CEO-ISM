import { BookOpen, Plug, RefreshCw, Search, Unplug } from 'lucide-react';
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { api } from '../api';
import type { MarketDepthLevel, MarketDepthResponse, StockSearchItem } from '../types';

const numberFormatter = new Intl.NumberFormat('en-IN', { maximumFractionDigits: 0 });
const moneyFormatter = new Intl.NumberFormat('en-IN', {
  style: 'currency',
  currency: 'INR',
  notation: 'compact',
  maximumFractionDigits: 2,
});

function formatTime(value: string | null) {
  if (!value) return '--';
  return new Intl.DateTimeFormat('en-IN', {
    hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: true,
  }).format(new Date(value));
}

function statusTone(status: MarketDepthResponse['status']) {
  if (status === 'LIVE') return 'live';
  if (status === 'ERROR' || status === 'NOT_CONFIGURED' || status === 'STALE') return 'problem';
  return 'waiting';
}

export function MarketDepthPage() {
  const [depth, setDepth] = useState<MarketDepthResponse | null>(null);
  const [query, setQuery] = useState('');
  const [results, setResults] = useState<StockSearchItem[]>([]);
  const [selected, setSelected] = useState<StockSearchItem | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const searchSequence = useRef(0);

  const refresh = useCallback(async (quiet = false) => {
    try {
      const response = await api.marketDepth();
      setDepth(response);
      if (!quiet) setError('');
    } catch (requestError) {
      if (!quiet) setError(requestError instanceof Error ? requestError.message : 'Unable to load market depth.');
    }
  }, []);

  useEffect(() => {
    refresh();
    const timer = window.setInterval(() => refresh(true), 1000);
    return () => window.clearInterval(timer);
  }, [refresh]);

  useEffect(() => {
    const normalized = query.trim();
    if (normalized.length < 2 || selected?.symbol === normalized.toUpperCase()) {
      setResults([]);
      return;
    }
    const sequence = ++searchSequence.current;
    const timer = window.setTimeout(async () => {
      try {
        const matches = await api.searchStocks(normalized, 8);
        if (sequence === searchSequence.current) {
          setResults(matches.filter((item) => item.exchange === 'NSE'));
        }
      } catch {
        if (sequence === searchSequence.current) setResults([]);
      }
    }, 250);
    return () => window.clearTimeout(timer);
  }, [query, selected]);

  async function connect() {
    const symbol = selected?.symbol ?? query.trim().toUpperCase();
    if (!symbol) return;
    setBusy(true);
    setError('');
    setResults([]);
    try {
      const response = await api.subscribeMarketDepth(symbol);
      setDepth(response);
      setQuery(response.symbol || symbol);
    } catch (requestError) {
      setError(requestError instanceof Error ? requestError.message : 'Unable to start market depth.');
    } finally {
      setBusy(false);
    }
  }

  async function disconnect() {
    setBusy(true);
    setError('');
    try {
      setDepth(await api.disconnectMarketDepth());
    } catch (requestError) {
      setError(requestError instanceof Error ? requestError.message : 'Unable to disconnect market depth.');
    } finally {
      setBusy(false);
    }
  }

  function chooseStock(stock: StockSearchItem) {
    setSelected(stock);
    setQuery(stock.symbol);
    setResults([]);
  }

  const rows = useMemo(() => {
    const size = Math.max(depth?.bids.length ?? 0, depth?.asks.length ?? 0);
    return Array.from({ length: size }, (_, index) => ({
      position: index + 1,
      bid: depth?.bids[index],
      ask: depth?.asks[index],
    }));
  }, [depth]);

  const connected = depth && !['IDLE', 'NOT_CONFIGURED'].includes(depth.status);

  return (
    <div className="depth-book-page">
      <div className="page-header depth-page-header">
        <div>
          <div className="eyebrow"><BookOpen size={15} /> DhanHQ market depth</div>
          <h1>Depth Book</h1>
          <p>Live 200-level NSE buy and sell liquidity for one selected stock.</p>
        </div>
        {connected ? (
          <button className="secondary-button" onClick={disconnect} disabled={busy}>
            <Unplug size={17} /> Disconnect
          </button>
        ) : null}
      </div>

      <section className="depth-control-band">
        <div className="depth-search-area">
          <label htmlFor="depth-symbol">NSE stock</label>
          <div className="depth-search-row">
            <div className="depth-search-input-wrap">
              <Search size={18} />
              <input
                id="depth-symbol"
                value={query}
                onChange={(event) => {
                  setQuery(event.target.value.toUpperCase());
                  setSelected(null);
                }}
                onKeyDown={(event) => event.key === 'Enter' && connect()}
                placeholder="Search symbol or company"
                autoComplete="off"
              />
              {results.length > 0 ? (
                <div className="depth-search-results">
                  {results.map((stock) => (
                    <button key={`${stock.exchange}:${stock.symbol}`} onClick={() => chooseStock(stock)}>
                      <strong>{stock.symbol}</strong>
                      <span>{stock.companyName}</span>
                    </button>
                  ))}
                </div>
              ) : null}
            </div>
            <button className="primary-button" onClick={connect} disabled={busy || !query.trim() || depth?.configured === false}>
              {busy ? <RefreshCw className="spin" size={17} /> : <Plug size={17} />}
              {connected ? 'Switch stock' : 'Open depth'}
            </button>
          </div>
        </div>

        <div className={`depth-connection-status ${depth ? statusTone(depth.status) : 'waiting'}`}>
          <span className="depth-status-dot" />
          <div>
            <strong>{depth?.status.replace('_', ' ') ?? 'LOADING'}</strong>
            <small>{depth?.message ?? 'Checking DhanHQ configuration...'}</small>
          </div>
        </div>
      </section>

      {error ? <div className="inline-error">{error}</div> : null}

      {depth?.symbol ? (
        <>
          <section className="depth-instrument-bar">
            <div>
              <span>{depth.exchange}</span>
              <strong>{depth.symbol}</strong>
              <small>{depth.companyName || `Security ID ${depth.securityId}`}</small>
            </div>
            <div className="depth-timestamp">
              <span>Last depth update</span>
              <strong>{formatTime(depth.lastUpdated)}</strong>
            </div>
          </section>

          <section className="depth-summary-grid">
            <DepthSummaryCard side="buy" title="Total buy depth" summary={depth.buySummary} />
            <div className="depth-imbalance-panel">
              <span>200-level imbalance</span>
              <strong className={depth.imbalancePercent >= 0 ? 'buy-text' : 'sell-text'}>
                {depth.imbalancePercent > 0 ? '+' : ''}{depth.imbalancePercent.toFixed(2)}%
              </strong>
              <div className="depth-balance-track" aria-label={`Buy sell imbalance ${depth.imbalancePercent}%`}>
                <span style={{ width: `${Math.max(0, Math.min(100, 50 + depth.imbalancePercent / 2))}%` }} />
              </div>
              <small>Quantity balance across received levels</small>
            </div>
            <DepthSummaryCard side="sell" title="Total sell depth" summary={depth.sellSummary} />
          </section>

          {rows.length > 0 ? (
            <DepthTable rows={rows} />
          ) : (
            <div className="empty-state depth-empty-state">
              <BookOpen size={28} />
              <h2>Waiting for market depth</h2>
              <p>The book will populate when DhanHQ sends live bid and ask packets for {depth.symbol}.</p>
            </div>
          )}
        </>
      ) : (
        <div className="empty-state depth-empty-state">
          <BookOpen size={28} />
          <h2>Select a stock to inspect its book</h2>
          <p>Search an NSE equity above to open its live 200-level buy and sell depth.</p>
        </div>
      )}
    </div>
  );
}

function DepthSummaryCard({ side, title, summary }: {
  side: 'buy' | 'sell';
  title: string;
  summary: MarketDepthResponse['buySummary'];
}) {
  return (
    <div className={`depth-summary-card ${side}`}>
      <span>{title}</span>
      <strong>{numberFormatter.format(summary.totalQuantity)}</strong>
      <div>
        <small>{summary.levels} levels</small>
        <small>{numberFormatter.format(summary.totalOrders)} orders</small>
        <small>{moneyFormatter.format(summary.totalValue)}</small>
      </div>
    </div>
  );
}

function DepthTable({ rows }: {
  rows: Array<{ position: number; bid?: MarketDepthLevel; ask?: MarketDepthLevel }>;
}) {
  return (
    <section className="depth-table-section">
      <div className="depth-table-heading">
        <div><span className="depth-side-marker buy" /> Buy orders</div>
        <strong>Level</strong>
        <div>Sell orders <span className="depth-side-marker sell" /></div>
      </div>
      <div className="depth-table-wrap">
        <table className="depth-table">
          <thead>
            <tr>
              <th className="numeric">Value</th>
              <th className="numeric">Orders</th>
              <th className="numeric">Quantity</th>
              <th className="numeric">Bid price</th>
              <th className="depth-level-column">#</th>
              <th>Ask price</th>
              <th className="numeric">Quantity</th>
              <th className="numeric">Orders</th>
              <th className="numeric">Value</th>
            </tr>
          </thead>
          <tbody>
            {rows.map(({ position, bid, ask }) => (
              <tr key={position}>
                <DepthCell value={bid ? moneyFormatter.format(bid.value) : '--'} side="buy" muted />
                <DepthCell value={bid ? numberFormatter.format(bid.orderCount) : '--'} side="buy" muted />
                <DepthCell value={bid ? numberFormatter.format(bid.quantity) : '--'} side="buy" />
                <DepthCell value={bid ? bid.price.toFixed(2) : '--'} side="buy" price />
                <td className="depth-level-column">{position}</td>
                <DepthCell value={ask ? ask.price.toFixed(2) : '--'} side="sell" price left />
                <DepthCell value={ask ? numberFormatter.format(ask.quantity) : '--'} side="sell" />
                <DepthCell value={ask ? numberFormatter.format(ask.orderCount) : '--'} side="sell" muted />
                <DepthCell value={ask ? moneyFormatter.format(ask.value) : '--'} side="sell" muted />
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </section>
  );
}

function DepthCell({ value, side, price = false, muted = false, left = false }: {
  value: string;
  side: 'buy' | 'sell';
  price?: boolean;
  muted?: boolean;
  left?: boolean;
}) {
  return <td className={`${left ? '' : 'numeric'} depth-${side}-cell ${price ? 'depth-price-cell' : ''} ${muted ? 'muted' : ''}`}>{value}</td>;
}
