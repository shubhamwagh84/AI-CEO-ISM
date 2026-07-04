import { BriefcaseBusiness, ExternalLink, ListChecks, Play, RefreshCw, Square, TrendingDown, TrendingUp, X, Zap } from 'lucide-react';
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { api, waitForScanJob } from '../api';
import { StatusPill } from '../components/StatusPill';
import { sourceLabel, sourceTone } from '../sourceLabels';
import type { MarketMoverCategoryCode, MarketMoverCategoryResult, MarketMoverItem, MarketMoversResponse, OpenPositionRequest, PillTone, ScanJobStatus } from '../types';

const tabs: Array<{ code: MarketMoverCategoryCode; label: string }> = [
  { code: 'top-gainers', label: 'Top Gainers' },
  { code: 'top-losers', label: 'Top Losers' },
  { code: 'volume-shockers', label: 'Volume Shockers' },
  { code: 'top-volume', label: 'Top By Volume' },
];

const AUTO_REFRESH_MS = 3 * 60 * 1000;
const AUTO_RANK_IMPROVEMENT = 3;
const AUTO_SCAN_LIMIT = 50;
const AUTO_STORAGE_KEY = 'market-movers-rank-tracker-running';
const AUTO_NEXT_RUN_STORAGE_KEY = 'market-movers-rank-tracker-next-run';
const AUTO_SNAPSHOT_STORAGE_KEY = 'market-movers-rank-tracker-snapshot';
const AUTO_HISTORY_STORAGE_KEY = 'market-movers-rank-tracker-history';
const AUTO_LATEST_MOVES_STORAGE_KEY = 'market-movers-rank-tracker-latest-moves';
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
  companyName: string;
  category: MarketMoverCategoryCode;
  previousRank: number | null;
  currentRank: number;
  improvement: number;
  marketPriceValue: number | null;
  changeText: string;
  changePercent: number | null;
};

type RankMoveHistoryEntry = RankMove & {
  rankPath: Array<number | null>;
  totalImprovement: number;
  consecutiveImproving: number;
  strength: 'Strong' | 'Continuing' | 'Mixed' | 'One-time';
};

function formatDateTime(value?: string | null) {
  if (!value) {
    return 'No fetch yet';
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
    second: '2-digit',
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

function strengthTone(strength: RankMoveHistoryEntry['strength']): PillTone {
  if (strength === 'Strong') {
    return 'buy';
  }
  if (strength === 'Continuing') {
    return 'watch';
  }
  if (strength === 'Mixed') {
    return 'neutral';
  }
  return 'neutral';
}

function positionSideForMove(move: RankMove) {
  return move.category === 'top-losers' || (move.changePercent ?? 0) < 0 ? 'SELL' : 'BUY';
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

function isAutoTrackerStored() {
  return window.localStorage.getItem(AUTO_STORAGE_KEY) === 'true';
}

function saveRankSnapshot(snapshot: RankSnapshot) {
  const stored = {} as StoredRankSnapshot;
  for (const categoryCode of AUTO_TRACKED_CATEGORIES) {
    stored[categoryCode] = Array.from(snapshot[categoryCode]?.entries() ?? []);
  }
  window.localStorage.setItem(AUTO_SNAPSHOT_STORAGE_KEY, JSON.stringify(stored));
}

function loadStoredRankSnapshot(): RankSnapshot | null {
  const raw = window.localStorage.getItem(AUTO_SNAPSHOT_STORAGE_KEY);
  if (!raw) {
    return null;
  }

  try {
    const parsed = JSON.parse(raw) as Partial<StoredRankSnapshot>;
    const snapshot = {} as RankSnapshot;
    for (const categoryCode of AUTO_TRACKED_CATEGORIES) {
      snapshot[categoryCode] = new Map(parsed[categoryCode] ?? []);
    }
    return snapshot;
  } catch {
    window.localStorage.removeItem(AUTO_SNAPSHOT_STORAGE_KEY);
    return null;
  }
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

function loadLatestRankMoves() {
  const raw = window.localStorage.getItem(AUTO_LATEST_MOVES_STORAGE_KEY);
  if (!raw) {
    return [];
  }

  try {
    return JSON.parse(raw) as RankMoveHistoryEntry[];
  } catch {
    window.localStorage.removeItem(AUTO_LATEST_MOVES_STORAGE_KEY);
    return [];
  }
}

function saveLatestRankMoves(entries: RankMoveHistoryEntry[]) {
  window.localStorage.setItem(AUTO_LATEST_MOVES_STORAGE_KEY, JSON.stringify(entries));
}

function historyKey(move: Pick<RankMove, 'category' | 'symbol'>) {
  return `${move.category}:${move.symbol}`;
}

function summarizeRankPath(rankPath: Array<number | null>) {
  const numericRanks = rankPath.filter((rank): rank is number => rank !== null);
  if (numericRanks.length < 2) {
    return {
      totalImprovement: 0,
      consecutiveImproving: 0,
      strength: 'One-time' as RankMoveHistoryEntry['strength'],
    };
  }

  const totalImprovement = numericRanks[0] - numericRanks[numericRanks.length - 1];
  let consecutiveImproving = 0;
  for (let index = numericRanks.length - 1; index > 0; index -= 1) {
    if (numericRanks[index - 1] > numericRanks[index]) {
      consecutiveImproving += 1;
    } else {
      break;
    }
  }

  let strength: RankMoveHistoryEntry['strength'] = 'One-time';
  if (consecutiveImproving >= 3 || (consecutiveImproving >= 2 && totalImprovement >= AUTO_RANK_IMPROVEMENT * 2)) {
    strength = 'Strong';
  } else if (consecutiveImproving >= 2) {
    strength = 'Continuing';
  } else if (totalImprovement > 0) {
    strength = 'Mixed';
  }

  return { totalImprovement, consecutiveImproving, strength };
}

function rankPathLabel(rankPath: Array<number | null>) {
  return rankPath.map((rank) => rank === null ? 'New' : `#${rank}`).join(' -> ');
}

function sortRankHistory(left: RankMoveHistoryEntry, right: RankMoveHistoryEntry) {
  const strengthWeight: Record<RankMoveHistoryEntry['strength'], number> = {
    Strong: 4,
    Continuing: 3,
    Mixed: 2,
    'One-time': 1,
  };
  return strengthWeight[right.strength] - strengthWeight[left.strength]
    || right.consecutiveImproving - left.consecutiveImproving
    || right.totalImprovement - left.totalImprovement
    || right.improvement - left.improvement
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
    const summary = summarizeRankPath(trimmedPath);
    const entry: RankMoveHistoryEntry = {
      ...move,
      rankPath: trimmedPath,
      ...summary,
    };
    history.set(key, entry);
    latestEntries.push(entry);
  }

  const sortedHistory = Array.from(history.values()).sort(sortRankHistory);
  saveRankMoveHistory(sortedHistory);
  return latestEntries.sort(sortRankHistory);
}

function findRankMoves(previous: RankSnapshot | null, current: MarketMoversResponse): RankMove[] {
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
      const improvement = previousRank === null ? Math.max(1, AUTO_SCAN_LIMIT - item.rank + 1) : previousRank - item.rank;
      if (previousRank === null || improvement >= AUTO_RANK_IMPROVEMENT) {
        moves.push({
          symbol,
          companyName: item.companyName,
          category: category.category,
          previousRank,
          currentRank: item.rank,
          improvement,
          marketPriceValue: item.marketPriceValue,
          changeText: item.changeText,
          changePercent: item.changePercent,
        });
      }
    }
  }

  return moves.sort((left, right) => right.improvement - left.improvement || left.currentRank - right.currentRank);
}

export function MarketMoversPage() {
  const storedAutoTracking = isAutoTrackerStored();
  const [response, setResponse] = useState<MarketMoversResponse | null>(null);
  const [activeTab, setActiveTab] = useState<MarketMoverCategoryCode>('top-gainers');
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState('');
  const [autoRunning, setAutoRunning] = useState(storedAutoTracking);
  const [autoStatus, setAutoStatus] = useState(storedAutoTracking
    ? 'Restoring rank tracker after page refresh.'
    : 'Start the rank tracker to watch position changes every 3 minutes.');
  const [autoError, setAutoError] = useState('');
  const [autoLastRunAt, setAutoLastRunAt] = useState<string | null>(null);
  const [autoNextRunAt, setAutoNextRunAt] = useState<string | null>(null);
  const [autoScanJob, setAutoScanJob] = useState<ScanJobStatus | null>(null);
  const [autoLatestMoves, setAutoLatestMoves] = useState<RankMoveHistoryEntry[]>(() => loadLatestRankMoves());
  const [autoPendingCount, setAutoPendingCount] = useState(0);
  const [showAutoMovesModal, setShowAutoMovesModal] = useState(false);

  const autoRunningRef = useRef(storedAutoTracking);
  const autoTimerRef = useRef<number | null>(null);
  const previousRanksRef = useRef<RankSnapshot | null>(null);
  const scanRunningRef = useRef(false);
  const pendingSymbolsRef = useRef<string[]>([]);
  const pendingMovesRef = useRef<RankMove[]>([]);

  const load = useCallback(async (isRefresh = false) => {
    isRefresh ? setRefreshing(true) : setLoading(true);
    setError('');
    try {
      const nextResponse = await api.marketMovers(isRefresh);
      setResponse(nextResponse);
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

  const scheduleAutoRefresh = useCallback((delayMs = AUTO_REFRESH_MS, fixedNextRun?: string) => {
    if (autoTimerRef.current) {
      window.clearTimeout(autoTimerRef.current);
      autoTimerRef.current = null;
    }
    if (!autoRunningRef.current) {
      setAutoNextRunAt(null);
      window.localStorage.removeItem(AUTO_NEXT_RUN_STORAGE_KEY);
      return;
    }
    const nextRun = fixedNextRun ?? new Date(Date.now() + delayMs).toISOString();
    const nextRunMs = Date.parse(nextRun);
    const timeoutMs = Number.isFinite(nextRunMs) ? Math.max(0, nextRunMs - Date.now()) : delayMs;
    setAutoNextRunAt(nextRun);
    window.localStorage.setItem(AUTO_NEXT_RUN_STORAGE_KEY, nextRun);
    autoTimerRef.current = window.setTimeout(() => {
      void runAutoCycle();
    }, timeoutMs);
  }, []);

  const startScanForMoves = useCallback(async (moves: RankMove[]) => {
    const symbols = Array.from(new Set(moves.map((move) => move.symbol))).slice(0, AUTO_SCAN_LIMIT);
    if (!symbols.length) {
      return;
    }

    if (scanRunningRef.current) {
      pendingSymbolsRef.current = symbols;
      pendingMovesRef.current = moves;
      setAutoPendingCount(symbols.length);
      setAutoStatus(`Scan is already running. Stored ${symbols.length} latest rank mover(s) for the next scan.`);
      return;
    }

    scanRunningRef.current = true;
    setAutoPendingCount(pendingSymbolsRef.current.length);
    setAutoStatus(`Starting scan for ${symbols.length} rank mover(s).`);
    setAutoError('');

    try {
      const job = await api.startScanJob({
        command: `Market mover rank tracker: ${symbols.join(', ')}`,
        limit: AUTO_SCAN_LIMIT,
        symbols: symbols.join(','),
        includeNifty: false,
        includeBulkDeals: false,
        includeBlockDeals: false,
        includeFnoStocks: false,
        includeTopGainers: false,
        includeTopLosers: false,
        includeVolumeShockers: false,
        includeTopVolume: false,
      });
      setAutoScanJob(job);
      await waitForScanJob(job.jobId, setAutoScanJob);
      setAutoStatus(`Completed scan for ${symbols.length} rank mover(s).`);
    } catch (scanError) {
      setAutoError(scanError instanceof Error ? scanError.message : 'Unable to run market mover scan.');
      setAutoStatus('Market mover scan failed.');
    } finally {
      scanRunningRef.current = false;
      if (autoRunningRef.current && pendingSymbolsRef.current.length) {
        const nextMoves = pendingMovesRef.current;
        pendingSymbolsRef.current = [];
        pendingMovesRef.current = [];
        setAutoPendingCount(0);
        void startScanForMoves(nextMoves);
      }
    }
  }, []);

  const runAutoCycle = useCallback(async () => {
    if (!autoRunningRef.current) {
      return;
    }

    setAutoLastRunAt(new Date().toISOString());
    setAutoStatus('Refreshing market movers and checking rank changes.');
    setAutoError('');

    try {
      const latest = await load(true);
      const moves = findRankMoves(previousRanksRef.current, latest);
      const historyMoves = updateRankMoveHistory(moves);
      previousRanksRef.current = buildRankSnapshot(latest);
      saveRankSnapshot(previousRanksRef.current);
      setAutoLatestMoves(historyMoves);
      saveLatestRankMoves(historyMoves);

      if (historyMoves.length) {
        const topMove = historyMoves[0];
        const rankText = topMove.previousRank === null
          ? `new at #${topMove.currentRank}`
          : `#${topMove.previousRank} to #${topMove.currentRank}`;
        setAutoStatus(`Found ${historyMoves.length} rank mover(s). ${topMove.symbol} moved ${rankText}.`);
        void startScanForMoves(historyMoves);
      } else {
        setAutoStatus('No strong rank movers found in this cycle.');
      }
    } catch (cycleError) {
      setAutoError(cycleError instanceof Error ? cycleError.message : 'Unable to refresh market movers automatically.');
      setAutoStatus('Auto refresh failed. The tracker will try again on the next cycle.');
    } finally {
      scheduleAutoRefresh();
    }
  }, [load, scheduleAutoRefresh, startScanForMoves]);

  const startAutoTracking = useCallback(async () => {
    autoRunningRef.current = true;
    window.localStorage.setItem(AUTO_STORAGE_KEY, 'true');
    setAutoRunning(true);
    setAutoError('');
    setAutoLatestMoves([]);
    setAutoPendingCount(0);
    setAutoStatus('Preparing baseline from the latest saved market mover list.');

    try {
      const baseline = response ?? await load(false);
      previousRanksRef.current = buildRankSnapshot(baseline);
      saveRankSnapshot(previousRanksRef.current);
      setAutoStatus('Rank tracker started. First comparison will run in 3 minutes.');
      scheduleAutoRefresh(AUTO_REFRESH_MS);
    } catch (startError) {
      autoRunningRef.current = false;
      window.localStorage.removeItem(AUTO_STORAGE_KEY);
      setAutoRunning(false);
      setAutoError(startError instanceof Error ? startError.message : 'Unable to start market mover rank tracker.');
      setAutoStatus('Rank tracker could not start.');
    }
  }, [load, response, scheduleAutoRefresh]);

  const stopAutoTracking = useCallback(() => {
    autoRunningRef.current = false;
    window.localStorage.removeItem(AUTO_STORAGE_KEY);
    window.localStorage.removeItem(AUTO_NEXT_RUN_STORAGE_KEY);
    window.localStorage.removeItem(AUTO_SNAPSHOT_STORAGE_KEY);
    window.localStorage.removeItem(AUTO_HISTORY_STORAGE_KEY);
    window.localStorage.removeItem(AUTO_LATEST_MOVES_STORAGE_KEY);
    setAutoRunning(false);
    setAutoNextRunAt(null);
    setAutoStatus('Rank tracker stopped.');
    if (autoTimerRef.current) {
      window.clearTimeout(autoTimerRef.current);
      autoTimerRef.current = null;
    }
    pendingSymbolsRef.current = [];
    pendingMovesRef.current = [];
    setAutoPendingCount(0);
  }, []);

  useEffect(() => {
    if (!response || !isAutoTrackerStored() || previousRanksRef.current || autoTimerRef.current) {
      return;
    }
    autoRunningRef.current = true;
    setAutoRunning(true);
    previousRanksRef.current = loadStoredRankSnapshot() ?? buildRankSnapshot(response);
    saveRankSnapshot(previousRanksRef.current);

    const storedNextRun = window.localStorage.getItem(AUTO_NEXT_RUN_STORAGE_KEY);
    const storedNextRunMs = storedNextRun ? Date.parse(storedNextRun) : NaN;
    if (storedNextRun && Number.isFinite(storedNextRunMs) && storedNextRunMs > Date.now()) {
      setAutoStatus('Rank tracker restored. Next comparison is still on the same schedule.');
      scheduleAutoRefresh(storedNextRunMs - Date.now(), storedNextRun);
      return;
    }

    setAutoStatus('Rank tracker restored. Checking market movers now.');
    scheduleAutoRefresh(250);
  }, [response, scheduleAutoRefresh]);

  useEffect(() => {
    return () => {
      autoRunningRef.current = false;
      if (autoTimerRef.current) {
        window.clearTimeout(autoTimerRef.current);
      }
    };
  }, []);

  const activeCategory = useMemo(() => {
    return response?.categories.find((category) => category.category === activeTab) ?? null;
  }, [activeTab, response?.categories]);

  const movesByCategory = useMemo(() => {
    const grouped = new Map<MarketMoverCategoryCode, RankMoveHistoryEntry[]>();
    for (const tab of tabs) {
      grouped.set(tab.code, []);
    }
    for (const move of autoLatestMoves) {
      grouped.get(move.category)?.push(move);
    }
    return grouped;
  }, [autoLatestMoves]);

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
          <div className="market-movers-hero">
            <div>
              <p className="eyebrow">Source Status</p>
              <h2>{response.message}</h2>
              <p>{activeCategory.message}</p>
            </div>
            <div className="market-status-stack">
              <StatusPill label={sourceLabel(response.sourceStatus)} tone={sourceTone(response.sourceStatus)} />
              <StatusPill label={activeCategory.label} tone="neutral" />
            </div>
          </div>

          <div className="market-auto-panel">
            <div>
              <p className="eyebrow">Rank Tracker</p>
              <h2>Auto scan fast-moving stocks</h2>
              <p>{autoStatus}</p>
              {autoError ? <p className="inline-error">{autoError}</p> : null}
              <div className="market-auto-meta">
                <span>Interval: 3 min</span>
                <span>Rank trigger: +{AUTO_RANK_IMPROVEMENT}</span>
                <span>Last check: {formatTime(autoLastRunAt)}</span>
                <span>Next check: {formatTime(autoNextRunAt)}</span>
                <span>Pending: {autoPendingCount}</span>
              </div>
            </div>
            <button
              className={autoRunning ? 'danger-button' : 'primary-button'}
              onClick={autoRunning ? stopAutoTracking : startAutoTracking}
            >
              {autoRunning ? <Square size={17} /> : <Play size={17} />}
              {autoRunning ? 'Stop' : 'Start'}
            </button>
          </div>

          {autoScanJob && autoScanJob.status !== 'completed' ? (
            <div className="scan-progress" role="status" aria-live="polite">
              <div className="scan-progress-row">
                <strong>Market mover scan</strong>
                <span>{autoScanJob.progressPercent}%</span>
              </div>
              <div className="scan-progress-bar">
                <span style={{ width: `${autoScanJob.progressPercent}%` }} />
              </div>
              <p>{autoScanJob.message}</p>
              <small>Job: {autoScanJob.jobId}</small>
            </div>
          ) : null}

          {autoLatestMoves.length ? (
            <div className="market-auto-moves">
              {autoLatestMoves.slice(0, 6).map((move) => (
                <StatusPill
                  key={`${move.category}-${move.symbol}`}
                  label={`${move.symbol} ${move.previousRank === null ? 'new' : `#${move.previousRank}->#${move.currentRank}`}`}
                  tone={move.category === 'top-losers' ? 'sell' : 'buy'}
                />
              ))}
              <button className="secondary-button compact-button" onClick={() => setShowAutoMovesModal(true)}>
                <ListChecks size={16} />
                Show stocks
              </button>
            </div>
          ) : null}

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

          <MarketMoverTable category={activeCategory} />

          {showAutoMovesModal ? (
            <RankMovesModal
              movesByCategory={movesByCategory}
              totalCount={autoLatestMoves.length}
              onClose={() => setShowAutoMovesModal(false)}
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

function RankMovesModal({
  movesByCategory,
  totalCount,
  onClose,
}: {
  movesByCategory: Map<MarketMoverCategoryCode, RankMoveHistoryEntry[]>;
  totalCount: number;
  onClose: () => void;
}) {
  const [selectedCategory, setSelectedCategory] = useState<MarketMoverCategoryCode>('top-volume');
  const [entryBySymbol, setEntryBySymbol] = useState<Record<string, string>>({});
  const [quantityBySymbol, setQuantityBySymbol] = useState<Record<string, string>>({});
  const [openingSymbol, setOpeningSymbol] = useState('');
  const [positionMessage, setPositionMessage] = useState('');
  const selectedTab = tabs.find((tab) => tab.code === selectedCategory) ?? tabs[3];
  const selectedMoves = movesByCategory.get(selectedCategory) ?? [];

  async function openPosition(move: RankMoveHistoryEntry) {
    const entryPrice = Number(entryBySymbol[move.symbol] ?? move.marketPriceValue ?? 0);
    const quantity = Number(quantityBySymbol[move.symbol] ?? 100);
    if (!entryPrice || entryPrice <= 0) {
      setPositionMessage(`Enter a valid executed price for ${move.symbol}.`);
      return;
    }
    if (!quantity || quantity < 1) {
      setPositionMessage(`Enter a valid quantity for ${move.symbol}.`);
      return;
    }

    const side = positionSideForMove(move);
    setOpeningSymbol(move.symbol);
    setPositionMessage('');
    try {
      const payload: OpenPositionRequest = {
        scanId: null,
        symbol: move.symbol,
        companyName: move.companyName,
        sector: 'Market Movers',
        exchange: 'NSE',
        side,
        entryPrice,
        target1: null,
        target2: null,
        stopLoss: null,
        quantity,
        originAction: side,
        originRank: move.currentRank,
        originConfidence: Math.min(95, 45 + move.consecutiveImproving * 12 + Math.max(0, move.totalImprovement)),
      };
      await api.openPosition(payload);
      setPositionMessage(`${move.symbol} position opened at Rs ${entryPrice} for ${quantity} quantity.`);
    } catch (openError) {
      setPositionMessage(openError instanceof Error ? openError.message : 'Unable to open position.');
    } finally {
      setOpeningSymbol('');
    }
  }

  return (
    <div className="modal-backdrop" role="presentation" onMouseDown={onClose}>
      <div className="detail-modal market-rank-modal" role="dialog" aria-modal="true" aria-labelledby="rank-moves-title" onMouseDown={(event) => event.stopPropagation()}>
        <div className="modal-header">
          <div>
            <p className="eyebrow">Rank Tracker</p>
            <h2 id="rank-moves-title">Stocks moved in latest check</h2>
            <p>{totalCount} stock movement(s) matched the +{AUTO_RANK_IMPROVEMENT} rank trigger.</p>
          </div>
          <button className="icon-action" onClick={onClose} aria-label="Close stock movement popup">
            <X size={18} />
          </button>
        </div>

        <div className="market-rank-selector" role="radiogroup" aria-label="Select market mover list">
          {tabs.map((tab) => {
            const moves = movesByCategory.get(tab.code) ?? [];
            return (
              <label className={selectedCategory === tab.code ? 'active' : ''} key={tab.code}>
                <input
                  type="radio"
                  name="rank-mover-category"
                  checked={selectedCategory === tab.code}
                  onChange={() => setSelectedCategory(tab.code)}
                />
                <span>{tab.label}</span>
                <small>{moves.length}</small>
              </label>
            );
          })}
        </div>

        <section className="modal-section market-rank-list">
          <div className="market-rank-list-title">
            <h3>{selectedTab.label}</h3>
            <StatusPill label={`${selectedMoves.length}`} tone="neutral" />
          </div>
          {selectedMoves.length ? (
            <div className="table-wrap compact-rank-table-wrap">
              <table className="compact-rank-table">
                <thead>
                  <tr>
                    <th>Stock</th>
                    <th>Rank Path</th>
                    <th>Latest</th>
                    <th>Price</th>
                    <th>Total</th>
                    <th>Strength</th>
                    <th>Executed Price</th>
                    <th>Qty</th>
                    <th>Take Position</th>
                  </tr>
                </thead>
                <tbody>
                  {selectedMoves.map((move) => (
                    <tr key={`${move.category}-${move.symbol}-${move.currentRank}`}>
                      <td>
                        <strong>{move.symbol}</strong>
                        <small>{move.companyName}</small>
                      </td>
                      <td className="rank-path-cell">{rankPathLabel(move.rankPath)}</td>
                      <td>{move.previousRank === null ? `New -> #${move.currentRank}` : `#${move.previousRank} -> #${move.currentRank}`}</td>
                      <td>
                        {move.changeText ? (
                          <StatusPill label={move.changeText} tone={changeTone(move.changePercent)} />
                        ) : (
                          <span className="muted-table-text">-</span>
                        )}
                      </td>
                      <td>
                        <StatusPill label={move.totalImprovement > 0 ? `+${move.totalImprovement}` : `${move.totalImprovement}`} tone={move.totalImprovement > 0 ? 'buy' : 'neutral'} />
                      </td>
                      <td>
                        <StatusPill label={move.strength} tone={strengthTone(move.strength)} />
                      </td>
                      <td>
                        <input
                          className="table-position-input price-input"
                          aria-label={`Executed price for ${move.symbol}`}
                          type="number"
                          min="0"
                          step="0.05"
                          value={entryBySymbol[move.symbol] ?? String(move.marketPriceValue ?? '')}
                          onChange={(event) => setEntryBySymbol((current) => ({ ...current, [move.symbol]: event.target.value }))}
                        />
                      </td>
                      <td>
                        <input
                          className="table-position-input qty-input"
                          aria-label={`Quantity for ${move.symbol}`}
                          type="number"
                          min="1"
                          step="1"
                          value={quantityBySymbol[move.symbol] ?? '100'}
                          onChange={(event) => setQuantityBySymbol((current) => ({ ...current, [move.symbol]: event.target.value }))}
                        />
                      </td>
                      <td>
                        <button className="secondary-button table-position-button" onClick={() => openPosition(move)} disabled={openingSymbol === move.symbol || !move.marketPriceValue}>
                          <BriefcaseBusiness size={16} />
                          {openingSymbol === move.symbol ? 'Opening' : positionSideForMove(move)}
                        </button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          ) : (
            <p className="muted-table-text">No stock crossed the rank trigger in this list.</p>
          )}
          {positionMessage ? <p className="position-entry-message">{positionMessage}</p> : null}
        </section>

        <div className="modal-footer">
          <button className="secondary-button" onClick={onClose}>
            Close
          </button>
        </div>
      </div>
    </div>
  );
}

function MarketMoverTable({ category }: { category: MarketMoverCategoryResult }) {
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
            <th>Company</th>
            <th>Market Price</th>
            <th>1D Change</th>
            <th>Volume</th>
            <th>Zerodha Match</th>
            <th>Source</th>
          </tr>
        </thead>
        <tbody>
          {category.items.map((item) => (
            <tr key={`${category.category}-${item.rank}-${item.companyName}`}>
              <td>{item.rank}</td>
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
              <td>
                <StatusPill label={sourceLabel(item.sourceStatus)} tone={sourceTone(item.sourceStatus)} />
              </td>
            </tr>
          ))}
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
