import { ExternalLink, ListChecks, Plus, RefreshCw, Save, TrendingDown, TrendingUp, X, Zap } from 'lucide-react';
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api';
import { StatusPill } from '../components/StatusPill';
import type { InstitutionalDealType, InstitutionalDealUploadResponse, InstitutionalFlowUploadResponse, MarketMoverCategoryCode, MarketMoverCategoryResult, MarketMoverItem, MarketMoversResponse, PillTone } from '../types';

const tabs: Array<{ code: MarketMoverCategoryCode; label: string }> = [
  { code: 'top-gainers', label: 'Top Gainers' },
  { code: 'top-losers', label: 'Top Losers' },
  { code: 'volume-shockers', label: 'Volume Shockers' },
  { code: 'top-volume', label: 'Top By Volume' },
];

const AUTO_SNAPSHOT_STORAGE_KEY = 'market-movers-rank-tracker-snapshot';
const AUTO_HISTORY_STORAGE_KEY = 'market-movers-rank-tracker-history';
const AUTO_HISTORY_POINTS = 5;
const AUTO_TRACKED_CATEGORIES: MarketMoverCategoryCode[] = [
  'top-gainers',
  'top-losers',
  'volume-shockers',
  'top-volume',
];

type RankSnapshot = Record<MarketMoverCategoryCode, Map<string, number>>;
type StoredRankSnapshot = Record<MarketMoverCategoryCode, Array<[string, number]>>;

type RankMove = {
  symbol: string;
  category: MarketMoverCategoryCode;
  previousRank: number | null;
  currentRank: number;
  improvement: number;
};

type RankMoveHistoryEntry = RankMove & {
  rankPath: Array<number | null>;
};

type ManualSourceCode = 'fii-dii-flow' | 'bulk-deals' | 'block-deals' | 'fno-stocks';

type ManualSourceSummary = {
  flow: InstitutionalFlowUploadResponse | null;
  bulk: InstitutionalDealUploadResponse | null;
  block: InstitutionalDealUploadResponse | null;
  fno: InstitutionalDealUploadResponse | null;
};

const manualSources: Array<{
  code: ManualSourceCode;
  label: string;
  detail: string;
  dealType?: InstitutionalDealType;
}> = [
  { code: 'fii-dii-flow', label: 'FII/DII market flow', detail: 'Paste latest FII/DII buy, sell, and net value JSON.' },
  { code: 'bulk-deals', label: 'Bulk deal', detail: 'Paste latest bulk deal JSON.', dealType: 'BULK_DEAL' },
  { code: 'block-deals', label: 'Block deal', detail: 'Paste latest block deal JSON.', dealType: 'BLOCK_DEAL' },
  { code: 'fno-stocks', label: 'F&O stock', detail: 'Paste latest F&O stock universe JSON.', dealType: 'FNO_STOCK' },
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

function formatCrore(value?: number | null) {
  return new Intl.NumberFormat('en-IN', {
    maximumFractionDigits: 2,
    minimumFractionDigits: 0,
  }).format(value ?? 0);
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

function buildRankSnapshot(response: MarketMoversResponse | null): RankSnapshot {
  const snapshot = {} as RankSnapshot;
  for (const categoryCode of AUTO_TRACKED_CATEGORIES) {
    snapshot[categoryCode] = new Map<string, number>();
  }
  for (const category of response?.categories ?? []) {
    if (!AUTO_TRACKED_CATEGORIES.includes(category.category)) {
      continue;
    }
    const ranks = snapshot[category.category];
    for (const item of category.items) {
      const symbol = normalizedSymbol(item);
      if (symbol) {
        ranks.set(symbol, item.rank);
      }
    }
  }
  return snapshot;
}

function normalizedSymbol(item: MarketMoverItem) {
  return item.matchedSymbol?.trim().toUpperCase() || '';
}

function saveRankSnapshot(snapshot: RankSnapshot) {
  const stored = {} as StoredRankSnapshot;
  for (const categoryCode of AUTO_TRACKED_CATEGORIES) {
    stored[categoryCode] = Array.from(snapshot[categoryCode]?.entries() ?? []);
  }
  window.localStorage.setItem(AUTO_SNAPSHOT_STORAGE_KEY, JSON.stringify(stored));
}

function loadRankMoveHistory() {
  const raw = window.localStorage.getItem(AUTO_HISTORY_STORAGE_KEY);
  if (!raw) {
    return new Map<string, RankMoveHistoryEntry>();
  }

  try {
    const entries = JSON.parse(raw) as RankMoveHistoryEntry[];
    return new Map(entries.map((entry) => [historyKey(entry), entry]));
  } catch {
    window.localStorage.removeItem(AUTO_HISTORY_STORAGE_KEY);
    return new Map<string, RankMoveHistoryEntry>();
  }
}

function saveRankMoveHistory(entries: RankMoveHistoryEntry[]) {
  window.localStorage.setItem(AUTO_HISTORY_STORAGE_KEY, JSON.stringify(entries.slice(0, 160)));
}

function historyKey(move: Pick<RankMove, 'category' | 'symbol'>) {
  return `${move.category}:${move.symbol}`;
}

function rankPathLabel(rankPath: Array<number | null>) {
  return rankPath.map((rank) => rank === null ? 'New' : `${rank}`).join(' -> ');
}

function rankMoveLabel(entry: RankMoveHistoryEntry) {
  if (entry.previousRank === null) {
    return 'New';
  }
  if (entry.improvement > 0) {
    return `+${entry.improvement}`;
  }
  return `${entry.improvement}`;
}

function sortRankHistory(left: RankMoveHistoryEntry, right: RankMoveHistoryEntry) {
  return Math.abs(right.improvement) - Math.abs(left.improvement)
    || left.currentRank - right.currentRank;
}

function updateRankMoveHistory(moves: RankMove[]) {
  const history = loadRankMoveHistory();
  const latestEntries: RankMoveHistoryEntry[] = [];

  for (const move of moves) {
    const key = historyKey(move);
    const existing = history.get(key);
    const rankPath = [...(existing?.rankPath ?? [])];
    const previousPoint = move.previousRank;

    if (!rankPath.length) {
      rankPath.push(previousPoint);
    } else if (previousPoint !== null && rankPath[rankPath.length - 1] !== previousPoint) {
      rankPath.push(previousPoint);
    }

    if (rankPath[rankPath.length - 1] !== move.currentRank) {
      rankPath.push(move.currentRank);
    }

    const trimmedPath = rankPath.slice(-AUTO_HISTORY_POINTS);
    const entry: RankMoveHistoryEntry = {
      ...move,
      rankPath: trimmedPath,
    };
    history.set(key, entry);
    latestEntries.push(entry);
  }

  const sortedHistory = Array.from(history.values()).sort(sortRankHistory);
  saveRankMoveHistory(sortedHistory);
  return latestEntries.sort(sortRankHistory);
}

function findRankChanges(previous: RankSnapshot | null, current: MarketMoversResponse): RankMove[] {
  if (!previous) {
    return [];
  }

  const moves: RankMove[] = [];
  for (const category of current.categories) {
    if (!AUTO_TRACKED_CATEGORIES.includes(category.category)) {
      continue;
    }
    const previousRanks = previous[category.category] ?? new Map<string, number>();
    for (const item of category.items) {
      const symbol = normalizedSymbol(item);
      if (!symbol) {
        continue;
      }
      const previousRank = previousRanks.get(symbol) ?? null;
      const improvement = previousRank === null ? 0 : previousRank - item.rank;
      if (previousRank === null || improvement !== 0) {
        moves.push({
          symbol,
          category: category.category,
          previousRank,
          currentRank: item.rank,
          improvement,
        });
      }
    }
  }

  return moves.sort((left, right) => Math.abs(right.improvement) - Math.abs(left.improvement) || left.currentRank - right.currentRank);
}

function emptyManualSourceSummary(): ManualSourceSummary {
  return {
    flow: null,
    bulk: null,
    block: null,
    fno: null,
  };
}

function manualSourceUpdatedAt(summary: ManualSourceSummary, code: ManualSourceCode) {
  if (code === 'fii-dii-flow') {
    return summary.flow?.uploadedAt ?? null;
  }
  if (code === 'bulk-deals') {
    return summary.bulk?.uploadedAt ?? null;
  }
  if (code === 'block-deals') {
    return summary.block?.uploadedAt ?? null;
  }
  return summary.fno?.uploadedAt ?? null;
}

function manualSourcePlaceholder(source: typeof manualSources[number]) {
  if (source.code === 'fii-dii-flow') {
    return '[{"buyValue":"55273.85","category":"DII","date":"29-Jun-2026","netValue":"2801.45","sellValue":"52472.4"}]';
  }
  if (source.dealType === 'FNO_STOCK') {
    return '{"data":{"UnderlyingList":[{"symbol":"RELIANCE","underlying":"Reliance Industries Limited","serialNumber":1}]}}';
  }
  return '{"data":[{"BD_SYMBOL":"RELIANCE"}]}';
}

export function MarketMoversPage() {
  const [response, setResponse] = useState<MarketMoversResponse | null>(null);
  const [activeTab, setActiveTab] = useState<MarketMoverCategoryCode>('top-gainers');
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState('');
  const [rankHistoryByKey, setRankHistoryByKey] = useState<Map<string, RankMoveHistoryEntry>>(() => loadRankMoveHistory());
  const [manualSummary, setManualSummary] = useState<ManualSourceSummary>(() => emptyManualSourceSummary());
  const [manualLoading, setManualLoading] = useState(true);
  const [activeManualSource, setActiveManualSource] = useState<typeof manualSources[number] | null>(null);
  const [viewManualSource, setViewManualSource] = useState<typeof manualSources[number] | null>(null);

  const previousRanksRef = useRef<RankSnapshot | null>(null);
  const responseRef = useRef<MarketMoversResponse | null>(null);

  const load = useCallback(async (isRefresh = false, trackRankChanges = isRefresh) => {
    isRefresh ? setRefreshing(true) : setLoading(true);
    setError('');
    try {
      const previous = previousRanksRef.current ?? buildRankSnapshot(responseRef.current);
      const nextResponse = await api.marketMovers(isRefresh);
      responseRef.current = nextResponse;
      setResponse(nextResponse);
      if (trackRankChanges && previous) {
        const changes = findRankChanges(previous, nextResponse);
        if (changes.length) {
          updateRankMoveHistory(changes);
          setRankHistoryByKey(loadRankMoveHistory());
        }
      }
      previousRanksRef.current = buildRankSnapshot(nextResponse);
      saveRankSnapshot(previousRanksRef.current);
      return nextResponse;
    } catch (loadError) {
      setError(loadError instanceof Error ? loadError.message : 'Unable to load Groww market movers.');
      throw loadError;
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  const loadManualSources = useCallback(async () => {
    setManualLoading(true);
    try {
      const [flow, bulk, block, fno] = await Promise.all([
        api.latestInstitutionalFlow(),
        api.latestInstitutionalDeals('BULK_DEAL'),
        api.latestInstitutionalDeals('BLOCK_DEAL'),
        api.latestInstitutionalDeals('FNO_STOCK'),
      ]);
      setManualSummary({ flow, bulk, block, fno });
    } catch {
      setError('Unable to load saved institutional source data.');
    } finally {
      setManualLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadManualSources();
  }, [loadManualSources]);

  const activeCategory = useMemo(() => {
    return response?.categories.find((category) => category.category === activeTab) ?? null;
  }, [activeTab, response?.categories]);

  return (
    <section className="page">
      <div className="page-header">
        <div>
          <p className="eyebrow">Groww Source Agent</p>
          <h1>Market movers</h1>
          <p className="page-subtitle">
            Top gainers, top losers, volume shockers, and highest-volume stocks collected from Groww.
          </p>
          <p className="page-subtitle">Last fetched: {formatDateTime(response?.fetchedAt)}</p>
        </div>
        <button className="secondary-button" onClick={() => load(true)} disabled={refreshing}>
          <RefreshCw size={18} />
          {refreshing ? 'Refreshing' : 'Refresh'}
        </button>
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

          <ManualSourcesPanel
            summary={manualSummary}
            loading={manualLoading}
            onAdd={setActiveManualSource}
            onView={setViewManualSource}
          />

          <MarketMoverTable category={activeCategory} rankHistoryByKey={rankHistoryByKey} />

          {activeManualSource ? (
            <ManualSourceModal
              source={activeManualSource}
              onClose={() => setActiveManualSource(null)}
              onSaved={loadManualSources}
            />
          ) : null}
          {viewManualSource ? (
            <ManualSourceDataModal
              source={viewManualSource}
              summary={manualSummary}
              onClose={() => setViewManualSource(null)}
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

function ManualSourcesPanel({
  summary,
  loading,
  onAdd,
  onView,
}: {
  summary: ManualSourceSummary;
  loading: boolean;
  onAdd: (source: typeof manualSources[number]) => void;
  onView: (source: typeof manualSources[number]) => void;
}) {
  return (
    <section className="market-manual-sources">
      <div className="section-title">
        <div>
          <h2>All deal and F&O sources</h2>
        </div>
      </div>
      <div className="market-manual-grid">
        {manualSources.map((source) => (
          <article className="market-manual-card" key={source.code}>
            <strong>{source.label}</strong>
            <div className="market-manual-actions">
              <button className="secondary-button compact-button" onClick={() => onView(source)} disabled={loading}>
                <ListChecks size={16} />
                View
              </button>
              <button className="primary-button compact-button" onClick={() => onAdd(source)}>
                <Plus size={16} />
                Add
              </button>
            </div>
          </article>
        ))}
      </div>
    </section>
  );
}

function ManualSourceDataModal({
  source,
  summary,
  onClose,
}: {
  source: typeof manualSources[number];
  summary: ManualSourceSummary;
  onClose: () => void;
}) {
  const dealData = source.code === 'bulk-deals'
    ? summary.bulk
    : source.code === 'block-deals'
      ? summary.block
      : source.code === 'fno-stocks'
        ? summary.fno
        : null;

  return (
    <div className="modal-backdrop" role="presentation" onMouseDown={onClose}>
      <div className="detail-modal market-source-modal" role="dialog" aria-modal="true" aria-labelledby="manual-source-data-title" onMouseDown={(event) => event.stopPropagation()}>
        <div className="modal-header">
          <div>
            <p className="eyebrow">Saved Source Data</p>
            <h2 id="manual-source-data-title">{source.label}</h2>
            <p>Updated: {formatDateTime(manualSourceUpdatedAt(summary, source.code))}</p>
          </div>
          <button className="icon-action" onClick={onClose} aria-label="Close saved source data">
            <X size={18} />
          </button>
        </div>

        {source.code === 'fii-dii-flow' ? (
          summary.flow?.records.length ? (
            <div className="table-wrap compact-table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>Category</th>
                    <th>Date</th>
                    <th>Buy Cr</th>
                    <th>Sell Cr</th>
                    <th>Net Cr</th>
                  </tr>
                </thead>
                <tbody>
                  {summary.flow.records.map((row) => (
                    <tr key={`${row.rowIndex}-${row.category}`}>
                      <td><strong>{row.category}</strong></td>
                      <td>{row.tradeDate ?? '-'}</td>
                      <td>{formatCrore(row.buyValue)}</td>
                      <td>{formatCrore(row.sellValue)}</td>
                      <td>{formatCrore(row.netValue)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          ) : (
            <div className="empty-state compact-empty">
              <h2>No FII/DII flow saved</h2>
              <p>Use Add to paste the latest FII/DII JSON.</p>
            </div>
          )
        ) : dealData?.symbols.length ? (
          <>
            <div className="manual-source-summary-row">
              <StatusPill label={`${dealData.uniqueSymbolCount} unique`} tone="neutral" />
              <StatusPill label={`${dealData.recordCount} rows`} tone="neutral" />
            </div>
            <div className="deal-symbol-list market-source-symbol-list">
              {dealData.symbols.map((symbol) => (
                <Link to={`/stocks/${symbol}`} key={symbol}>{symbol}</Link>
              ))}
            </div>
          </>
        ) : (
          <div className="empty-state compact-empty">
            <h2>No symbols saved</h2>
            <p>Use Add to paste the latest {source.label} JSON.</p>
          </div>
        )}

        <div className="modal-footer">
          <button className="secondary-button" onClick={onClose}>Close</button>
        </div>
      </div>
    </div>
  );
}

function ManualSourceModal({
  source,
  onClose,
  onSaved,
}: {
  source: typeof manualSources[number];
  onClose: () => void;
  onSaved: () => Promise<void>;
}) {
  const [rawJson, setRawJson] = useState('');
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState('');
  const [error, setError] = useState('');

  async function save(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!rawJson.trim()) {
      setError('Paste JSON before saving.');
      return;
    }

    setSaving(true);
    setError('');
    setMessage('');
    try {
      if (source.code === 'fii-dii-flow') {
        await api.uploadInstitutionalFlow(rawJson);
      } else if (source.dealType) {
        await api.uploadInstitutionalDeals(source.dealType, rawJson);
      }
      setRawJson('');
      setMessage(`${source.label} saved.`);
      await onSaved();
    } catch (saveError) {
      setError(saveError instanceof Error ? saveError.message : `Unable to save ${source.label}.`);
    } finally {
      setSaving(false);
    }
  }

  return (
    <div className="modal-backdrop" role="presentation" onMouseDown={onClose}>
      <div className="detail-modal market-source-modal" role="dialog" aria-modal="true" aria-labelledby="manual-source-title" onMouseDown={(event) => event.stopPropagation()}>
        <div className="modal-header">
          <div>
            <p className="eyebrow">Manual Source</p>
            <h2 id="manual-source-title">{source.label}</h2>
            <p>{source.detail}</p>
          </div>
          <button className="icon-action" onClick={onClose} aria-label="Close manual source popup">
            <X size={18} />
          </button>
        </div>

        {error ? <div className="inline-error">{error}</div> : null}
        {message ? <div className="inline-success">{message}</div> : null}

        <form className="market-source-form" onSubmit={save}>
          <label>
            <span>Paste JSON</span>
            <textarea
              value={rawJson}
              onChange={(event) => setRawJson(event.target.value)}
              placeholder={manualSourcePlaceholder(source)}
              rows={10}
            />
          </label>
          <div className="modal-footer">
            <button className="secondary-button" type="button" onClick={onClose}>Close</button>
            <button className="primary-button" type="submit" disabled={saving || !rawJson.trim()}>
              <Save size={17} />
              {saving ? 'Saving' : 'Save'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}

function MarketMoverTable({
  category,
  rankHistoryByKey,
}: {
  category: MarketMoverCategoryResult;
  rankHistoryByKey: Map<string, RankMoveHistoryEntry>;
}) {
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
            <th>Ranking</th>
            <th>Company</th>
            <th>Market Price</th>
            <th>1D Change</th>
            <th>Volume</th>
            <th>Zerodha Match</th>
          </tr>
        </thead>
        <tbody>
          {category.items.map((item) => {
            const symbol = normalizedSymbol(item);
            const rankHistory = symbol ? rankHistoryByKey.get(historyKey({ category: category.category, symbol })) : null;
            return (
              <tr key={`${category.category}-${item.rank}-${item.companyName}`}>
                <td>{item.rank}</td>
                <td className="rank-movement-cell">
                  {rankHistory ? (
                    <>
                      <StatusPill label={rankMoveLabel(rankHistory)} tone={rankHistory.improvement > 0 ? 'buy' : rankHistory.improvement < 0 ? 'sell' : 'neutral'} />
                      <span>{rankPathLabel(rankHistory.rankPath)}</span>
                    </>
                  ) : (
                    <span className="muted-table-text">No change yet</span>
                  )}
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
                <td>
                  {item.matchedSymbol ? (
                    <Link to={`/stocks/${item.matchedSymbol}`}>
                      <strong>{item.matchedSymbol}</strong>
                      <small>{item.matchedExchange ?? 'NSE'}</small>
                    </Link>
                  ) : (
                    <span className="muted-table-text">Not mapped</span>
                  )}
                </td>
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
  if (code === 'top-losers') {
    return <TrendingDown size={16} />;
  }
  return <Zap size={16} />;
}
