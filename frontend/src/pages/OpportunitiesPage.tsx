import { BarChart3, BriefcaseBusiness, Eye, X } from 'lucide-react';
import { useEffect, useMemo, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, waitForScanJob } from '../api';
import { DecisionConfidencePanel } from '../components/DecisionConfidencePanel';
import { DiscoveryAuditPanel } from '../components/DiscoveryAuditPanel';
import { ScanUniverseAuditPanel } from '../components/ScanUniverseAuditPanel';
import { ScanErrorActions } from '../components/ScanErrorActions';
import { ScanUniverseControls } from '../components/ScanUniverseControls';
import { StatusPill } from '../components/StatusPill';
import { scanEstimateText, scanEstimateTone } from '../scanEstimate';
import { sourceLabel, sourceTone } from '../sourceLabels';
import type { OpenPositionRequest, ScanJobStatus, ScanResult, ScanUniverseAudit, ScanUniverseFilters, SourceItem, StockOpportunity } from '../types';

type SortDirection = 'asc' | 'desc';
type SortKey =
  | 'rank'
  | 'symbol'
  | 'companyName'
  | 'action'
  | 'currentPrice'
  | 'entryPrice'
  | 'target1'
  | 'target2'
  | 'stopLoss'
  | 'riskRewardRatio'
  | 'riskLevel'
  | 'confidence'
  | 'qaStatus'
  | 'candidateSources'
  | 'lastUpdated';

function formatDateTime(value?: string | null) {
  if (!value) {
    return 'No scan yet';
  }
  return new Intl.DateTimeFormat('en-IN', {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(new Date(value));
}

export function OpportunitiesPage() {
  const [filters, setFilters] = useState<ScanUniverseFilters>({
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
  });
  const [result, setResult] = useState<ScanResult | null>(null);
  const [filter, setFilter] = useState('ALL');
  const [sortKey, setSortKey] = useState<SortKey>('confidence');
  const [sortDirection, setSortDirection] = useState<SortDirection>('desc');
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState('');
  const [selectedOpportunity, setSelectedOpportunity] = useState<StockOpportunity | null>(null);
  const [showUniverseAudit, setShowUniverseAudit] = useState(false);
  const [scanJob, setScanJob] = useState<ScanJobStatus | null>(null);
  const [quickEntryBySymbol, setQuickEntryBySymbol] = useState<Record<string, string>>({});
  const [quickQuantityBySymbol, setQuickQuantityBySymbol] = useState<Record<string, string>>({});
  const [openingSymbol, setOpeningSymbol] = useState('');
  const [positionMessage, setPositionMessage] = useState('');
  const hasResults = Boolean(result?.opportunities.length);
  const requestedLimit = Math.max(1, filters.topLimit);
  const estimateTone = scanEstimateTone(requestedLimit);
  const customScan = filters.customSymbols.trim().length > 0;
  const selectedSources = [
    filters.includeNifty ? `Nifty ${filters.universeLimit}` : '',
    filters.includeBulkDeals ? 'Bulk Deals' : '',
    filters.includeBlockDeals ? 'Block Deals' : '',
    filters.includeFnoStocks ? 'F&O Stocks' : '',
    filters.includeTopGainers ? 'Top Gainers' : '',
    filters.includeTopLosers ? 'Top Losers' : '',
    filters.includeVolumeShockers ? 'Volume Shockers' : '',
    filters.includeTopVolume ? 'Top By Volume' : '',
    filters.includeOiStocks ? 'OI Stocks' : '',
  ].filter(Boolean);

  useEffect(() => {
    let cancelled = false;
    api.latestScan()
      .then((latestResult) => {
        if (!cancelled) {
          setResult(latestResult);
        }
      })
      .catch(() => setError('Unable to load scan results. Please try again.'))
      .finally(() => {
        if (!cancelled) {
          setLoading(false);
        }
      });

    api.activeScanJob()
      .then((job) => {
        if (!cancelled) {
          resumeScanJob(job);
        }
      })
      .catch(() => {
      });

    return () => {
      cancelled = true;
    };
  }, []);

  const rows = useMemo(() => {
    const filtered = result?.opportunities.filter((item) => filter === 'ALL' || item.action === filter) ?? [];
    return [...filtered].sort((left, right) => compareRows(left, right, sortKey, sortDirection));
  }, [filter, result?.opportunities, sortDirection, sortKey]);

  function changeSort(nextKey: SortKey) {
    if (nextKey === sortKey) {
      setSortDirection((current) => (current === 'asc' ? 'desc' : 'asc'));
      return;
    }
    setSortKey(nextKey);
    setSortDirection(nextKey === 'confidence' ? 'desc' : 'asc');
  }

  function sortLabel(key: SortKey) {
    if (key !== sortKey) {
      return '';
    }
    return sortDirection === 'asc' ? ' ASC' : ' DESC';
  }

  function scanCommand() {
    if (customScan) {
      return `Intraday custom stock scan for ${filters.customSymbols.trim()} returning top ${requestedLimit}`;
    }
    return `Intraday scan from ${selectedSources.join(', ')} returning top ${requestedLimit}`;
  }

  async function searchScan() {
    setRefreshing(true);
    setError('');
    try {
      const job = await api.startScanJob({
        command: scanCommand(),
        limit: requestedLimit,
        universeLimit: filters.universeLimit,
        symbols: filters.customSymbols,
        includeNifty: filters.includeNifty,
        includeBulkDeals: filters.includeBulkDeals,
        includeBlockDeals: filters.includeBlockDeals,
        includeFnoStocks: filters.includeFnoStocks,
        includeTopGainers: filters.includeTopGainers,
        includeTopLosers: filters.includeTopLosers,
        includeVolumeShockers: filters.includeVolumeShockers,
        includeTopVolume: filters.includeTopVolume,
        includeOiStocks: filters.includeOiStocks,
      });
      await resumeScanJob(job);
    } catch (scanError) {
      setError(scanError instanceof Error ? scanError.message : 'Search failed. Please try again.');
    } finally {
      setRefreshing(false);
      setScanJob(null);
    }
  }

  async function resumeScanJob(job: ScanJobStatus) {
    setRefreshing(true);
    setError('');
    setScanJob(job);
    try {
      setResult(await waitForScanJob(job.jobId, setScanJob));
    } catch (scanError) {
      setError(scanError instanceof Error ? scanError.message : 'Search failed. Please try again.');
    } finally {
      setRefreshing(false);
      setScanJob(null);
    }
  }

  async function quickOpenPosition(opportunity: StockOpportunity) {
    if (!result?.scanId) {
      setPositionMessage('No scan id is available for this result yet.');
      return;
    }
    const entryPrice = Number(quickEntryBySymbol[opportunity.symbol] ?? opportunity.currentPrice);
    const quantity = Number(quickQuantityBySymbol[opportunity.symbol] ?? 100);
    if (!entryPrice || entryPrice <= 0) {
      setPositionMessage(`Enter a valid executed price for ${opportunity.symbol}.`);
      return;
    }
    if (!quantity || quantity < 1) {
      setPositionMessage(`Enter a valid quantity for ${opportunity.symbol}.`);
      return;
    }

    setOpeningSymbol(opportunity.symbol);
    setPositionMessage('');
    try {
      const payload: OpenPositionRequest = {
        scanId: result.scanId,
        symbol: opportunity.symbol,
        companyName: opportunity.companyName,
        sector: opportunity.sector,
        exchange: opportunity.exchange || 'NSE',
        side: opportunity.action === 'SELL' ? 'SELL' : 'BUY',
        entryPrice,
        target1: opportunity.target1,
        target2: opportunity.target2,
        stopLoss: opportunity.stopLoss,
        quantity,
        originAction: opportunity.action,
        originRank: opportunity.rank,
        originConfidence: opportunity.confidence,
      };
      await api.openPosition(payload);
      setPositionMessage(`${opportunity.symbol} position opened at Rs ${entryPrice} for ${quantity} quantity.`);
    } catch (openError) {
      setPositionMessage(openError instanceof Error ? openError.message : 'Unable to open position.');
    } finally {
      setOpeningSymbol('');
    }
  }

  return (
    <section className="page">
      <div className="page-header">
        <div>
          <p className="eyebrow">Top 50</p>
          <h1>Intraday opportunities</h1>
          <p className="page-subtitle">Last updated: {formatDateTime(result?.lastUpdated)}</p>
          <p className="page-subtitle">Command: {result?.metadata.command ?? 'No scan command yet'}</p>
        </div>
      </div>

      <ScanUniverseControls
        filters={filters}
        onChange={(patch) => setFilters((prev) => ({ ...prev, ...patch }))}
        loading={refreshing}
        onSearch={searchScan}
      />
      <div className={`scan-estimate ${estimateTone}`}>
        <strong>Top {requestedLimit}</strong>
        <span>
          {customScan
            ? 'Custom symbols only. Nifty universe is ignored for this scan.'
            : `Scanning ${selectedSources.length ? selectedSources.join(' + ') : 'no selected source'}. Duplicates are removed before Zerodha quotes. ${scanEstimateText(requestedLimit)}`}
        </span>
      </div>

      {error ? (
        <div className="inline-error">
          <span>{error}</span>
          <ScanErrorActions error={error} />
        </div>
      ) : null}
      {scanJob ? <ScanJobProgress job={scanJob} /> : null}
      {positionMessage ? <div className="inline-success">{positionMessage}</div> : null}
      {result?.ceoSummary ? (
        <article className="ceo-summary-panel">
          <strong>CEO summary</strong>
          <p>{result.ceoSummary}</p>
        </article>
      ) : null}
      {result?.orchestrationSteps?.length ? (
        <details className="expandable-section">
          <summary>
            <span>Agent workflow</span>
            <small>{result.orchestrationSteps.length} steps</small>
          </summary>
          <section className="orchestration-panel compact">
            {result.orchestrationSteps.map((step) => (
              <article key={`${step.orderIndex}-${step.agentName}`}>
                <span>{step.orderIndex}</span>
                <div>
                  <strong>{step.agentName}</strong>
                  <small>{step.status}</small>
                  <p>{step.summary}</p>
                </div>
              </article>
            ))}
          </section>
        </details>
      ) : null}
      {result?.discoveryAudits?.length ? (
        <details className="expandable-section">
          <summary>
            <span>Source discovery audit</span>
            <small>{result.discoveryAudits.length} sources</small>
          </summary>
          <DiscoveryAuditPanel audits={result.discoveryAudits} />
        </details>
      ) : null}

      {loading ? (
        <div className="empty-state">
          <h2>Loading opportunities</h2>
          <p>Checking whether a previous intraday scan is available.</p>
        </div>
      ) : hasResults ? (
        <>
          <div className="filter-bar">
            {['ALL', 'BUY', 'SELL', 'WATCH', 'AVOID'].map((item) => (
              <button key={item} className={filter === item ? 'filter active' : 'filter'} onClick={() => setFilter(item)}>
                {item}
              </button>
            ))}
            <button
              className="secondary-button"
              onClick={() => setShowUniverseAudit(true)}
              disabled={!result?.universeAudit}
              title={result?.universeAudit ? 'View full scan universe audit' : 'Run a fresh scan to create the scan universe audit'}
            >
              <BarChart3 size={17} />
              View Scan Universe
            </button>
          </div>

          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th><button className="sort-button" onClick={() => changeSort('rank')}>Rank{sortLabel('rank')}</button></th>
                  <th><button className="sort-button" onClick={() => changeSort('symbol')}>Stock{sortLabel('symbol')}</button></th>
                  <th><button className="sort-button" onClick={() => changeSort('action')}>Action{sortLabel('action')}</button></th>
                  <th><button className="sort-button" onClick={() => changeSort('currentPrice')}>Price{sortLabel('currentPrice')}</button></th>
                  <th><button className="sort-button" onClick={() => changeSort('entryPrice')}>Entry{sortLabel('entryPrice')}</button></th>
                  <th><button className="sort-button" onClick={() => changeSort('target1')}>Target 1{sortLabel('target1')}</button></th>
                  <th><button className="sort-button" onClick={() => changeSort('target2')}>Target 2{sortLabel('target2')}</button></th>
                  <th><button className="sort-button" onClick={() => changeSort('stopLoss')}>Stop{sortLabel('stopLoss')}</button></th>
                  <th><button className="sort-button" onClick={() => changeSort('riskRewardRatio')}>R:R{sortLabel('riskRewardRatio')}</button></th>
                  <th><button className="sort-button" onClick={() => changeSort('riskLevel')}>Risk{sortLabel('riskLevel')}</button></th>
                  <th><button className="sort-button" onClick={() => changeSort('confidence')}>Confidence{sortLabel('confidence')}</button></th>
                  <th><button className="sort-button" onClick={() => changeSort('qaStatus')}>QA{sortLabel('qaStatus')}</button></th>
                  <th><button className="sort-button" onClick={() => changeSort('candidateSources')}>Sources{sortLabel('candidateSources')}</button></th>
                  <th><button className="sort-button" onClick={() => changeSort('lastUpdated')}>Last Updated{sortLabel('lastUpdated')}</button></th>
                  <th>Executed Price</th>
                  <th>Qty</th>
                  <th>Take Position</th>
                  <th>View</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((item) => (
                  <tr key={item.symbol}>
                    <td>{item.rank}</td>
                    <td>
                      <Link to={`/stocks/${item.symbol}`}>
                        <strong>{item.symbol}</strong>
                        <small>{item.companyName}</small>
                      </Link>
                    </td>
                    <td>
                      <StatusPill label={item.action} tone={item.action.toLowerCase() as 'buy' | 'sell' | 'watch' | 'avoid'} />
                    </td>
                    <td>Rs {item.currentPrice}</td>
                    <td>Rs {item.entryPrice}</td>
                    <td>Rs {item.target1}</td>
                    <td>Rs {item.target2}</td>
                    <td>Rs {item.stopLoss}</td>
                    <td>1:{item.riskRewardRatio}</td>
                    <td>{item.riskLevel}</td>
                    <td>{item.confidence}%</td>
                    <td>{item.qaStatus}</td>
                    <td>
                      <span>{item.candidateSources.join(', ')}</span>
                      <StatusPill label={sourceLabel(item.sourceStatus)} tone={sourceTone(item.sourceStatus)} />
                    </td>
                    <td>{formatDateTime(item.lastUpdated)}</td>
                    <td>
                      <input
                        className="table-position-input price-input"
                        aria-label={`Executed price for ${item.symbol}`}
                        type="number"
                        min="0"
                        step="0.05"
                        value={quickEntryBySymbol[item.symbol] ?? String(item.currentPrice)}
                        onChange={(event) => setQuickEntryBySymbol((current) => ({ ...current, [item.symbol]: event.target.value }))}
                      />
                    </td>
                    <td>
                      <input
                        className="table-position-input qty-input"
                        aria-label={`Quantity for ${item.symbol}`}
                        type="number"
                        min="1"
                        step="1"
                        value={quickQuantityBySymbol[item.symbol] ?? '100'}
                        onChange={(event) => setQuickQuantityBySymbol((current) => ({ ...current, [item.symbol]: event.target.value }))}
                      />
                    </td>
                    <td>
                      <button className="secondary-button table-position-button" onClick={() => quickOpenPosition(item)} disabled={openingSymbol === item.symbol || !result?.scanId}>
                        <BriefcaseBusiness size={16} />
                        {openingSymbol === item.symbol ? 'Opening' : item.action === 'SELL' ? 'Sell' : 'Buy'}
                      </button>
                    </td>
                    <td>
                      <button className="icon-action" aria-label={`View ${item.symbol} details`} onClick={() => setSelectedOpportunity(item)}>
                        <Eye size={17} />
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </>
      ) : (
        <div className="empty-state">
          <h2>No scan results yet</h2>
          <p>Use Search to run the first intraday scan. Results will stay here until a new scan is run.</p>
        </div>
      )}

      {selectedOpportunity ? (
        <OpportunityDetailModal
          opportunity={selectedOpportunity}
          scanId={result?.scanId ?? ''}
          onClose={() => setSelectedOpportunity(null)}
        />
      ) : null}
      {showUniverseAudit && result?.universeAudit ? (
        <ScanUniverseAuditModal
          command={result.metadata.command}
          lastUpdated={result.lastUpdated}
          audit={result.universeAudit}
          onClose={() => setShowUniverseAudit(false)}
        />
      ) : null}
    </section>
  );
}

function ScanJobProgress({ job }: { job: ScanJobStatus }) {
  return (
    <div className="scan-progress" role="status" aria-live="polite">
      <div className="scan-progress-row">
        <strong>{job.status === 'queued' ? 'Queued' : 'Running scan'}</strong>
        <span>{job.progressPercent}%</span>
      </div>
      <div className="scan-progress-bar">
        <span style={{ width: `${job.progressPercent}%` }} />
      </div>
      <p>{job.message}</p>
      <small>{scanEstimateText(job.resultLimit)}</small>
    </div>
  );
}

function OpportunityDetailModal({
  opportunity,
  scanId,
  onClose,
}: {
  opportunity: StockOpportunity;
  scanId: string;
  onClose: () => void;
}) {
  const navigate = useNavigate();
  const [side, setSide] = useState<'BUY' | 'SELL'>(opportunity.action === 'SELL' ? 'SELL' : 'BUY');
  const [entryPrice, setEntryPrice] = useState(String(opportunity.entryPrice));
  const [quantity, setQuantity] = useState('1');
  const [opening, setOpening] = useState(false);
  const [message, setMessage] = useState('');

  async function openPosition() {
    if (!scanId) {
      setMessage('No scan id is available for this result yet.');
      return;
    }
    setOpening(true);
    setMessage('');
    try {
      const payload: OpenPositionRequest = {
        scanId,
        symbol: opportunity.symbol,
        companyName: opportunity.companyName,
        sector: opportunity.sector,
        exchange: opportunity.exchange || 'NSE',
        side,
        entryPrice: Number(entryPrice),
        target1: opportunity.target1,
        target2: opportunity.target2,
        stopLoss: opportunity.stopLoss,
        quantity: Number(quantity),
        originAction: opportunity.action,
        originRank: opportunity.rank,
        originConfidence: opportunity.confidence,
      };
      await api.openPosition(payload);
      onClose();
      navigate('/positions');
    } catch (openError) {
      setMessage(openError instanceof Error ? openError.message : 'Unable to open position.');
    } finally {
      setOpening(false);
    }
  }

  return (
    <div className="modal-backdrop" role="presentation" onMouseDown={onClose}>
      <div className="detail-modal" role="dialog" aria-modal="true" aria-labelledby="opportunity-detail-title" onMouseDown={(event) => event.stopPropagation()}>
        <div className="modal-header">
          <div>
            <p className="eyebrow">Rank #{opportunity.rank}</p>
            <h2 id="opportunity-detail-title">{opportunity.symbol} · {opportunity.companyName}</h2>
            <p>{opportunity.sector} · Last updated {formatDateTime(opportunity.lastUpdated)}</p>
          </div>
          <button className="icon-action" aria-label="Close details" onClick={onClose}>
            <X size={18} />
          </button>
        </div>

        <div className="modal-status-row">
          <StatusPill label={opportunity.action} tone={opportunity.action.toLowerCase() as 'buy' | 'sell' | 'watch' | 'avoid'} />
          <strong>{opportunity.confidence}% confidence</strong>
          <span>{opportunity.qaStatus}</span>
          <span>{opportunity.riskLevel} risk</span>
          <StatusPill label={sourceLabel(opportunity.sourceStatus)} tone={sourceTone(opportunity.sourceStatus)} />
        </div>

        <details className="expandable-section modal-expandable-section">
          <summary>
            <span>Confidence analysis</span>
            <small>{opportunity.confidence}% confidence</small>
          </summary>
          <DecisionConfidencePanel opportunity={opportunity} />
        </details>

        <section className="modal-section source-quality-section">
          <h3>Data Quality</h3>
          <p>{sourceDescription(opportunity.sourceStatus)}</p>
        </section>

        <div className="detail-grid">
          <DetailMetric label="Current" value={`Rs ${opportunity.currentPrice}`} />
          <DetailMetric label="Entry" value={`Rs ${opportunity.entryPrice}`} />
          <DetailMetric label="Target 1" value={`Rs ${opportunity.target1}`} />
          <DetailMetric label="Target 2" value={`Rs ${opportunity.target2}`} />
          <DetailMetric label="Stop-loss" value={`Rs ${opportunity.stopLoss}`} />
          <DetailMetric label="Risk:Reward" value={`1:${opportunity.riskRewardRatio}`} />
          <DetailMetric label="Position Size" value={opportunity.positionSizeSuggestion} />
        </div>

        <section className="modal-section">
          <h3>CEO Summary</h3>
          <p>{opportunity.reason}</p>
        </section>

        <section className="modal-section">
          <h3>Candidate Discovery</h3>
          <div className="tag-row">
            {opportunity.candidateSources.map((source) => (
              <span key={source}>{source}</span>
            ))}
          </div>
          <ul>
            {opportunity.candidateReasons.map((reason) => (
              <li key={reason}>{reason}</li>
            ))}
          </ul>
        </section>

        <section className="modal-section position-entry-panel">
          <h3>Take position</h3>
          <p>Record the side and execution price so the position monitor can review it every few minutes.</p>
          <div className="position-side-toggle">
            <button className={side === 'BUY' ? 'filter active' : 'filter'} onClick={() => setSide('BUY')}>BUY</button>
            <button className={side === 'SELL' ? 'filter active' : 'filter'} onClick={() => setSide('SELL')}>SELL</button>
          </div>
          <div className="position-entry-grid">
            <label>
              <span>Executed price</span>
              <input type="number" min="0" step="0.05" value={entryPrice} onChange={(event) => setEntryPrice(event.target.value)} />
            </label>
            <label>
              <span>Quantity</span>
              <input type="number" min="1" step="1" value={quantity} onChange={(event) => setQuantity(event.target.value)} />
            </label>
          </div>
          <div className="modal-footer">
            <button className="primary-button" onClick={openPosition} disabled={opening || !scanId}>
              {opening ? 'Opening' : `Open ${side} position`}
            </button>
          </div>
          {message ? <p className="position-entry-message">{message}</p> : null}
        </section>

        <details className="modal-section expandable-section agent-results-section">
          <summary>
            <span>Agent Results</span>
            <small>{opportunity.agentSummaries.length} agents</small>
          </summary>
          <div className="agent-detail-grid">
            {opportunity.agentSummaries.map((agent) => (
              <article className="agent-detail" key={agent.agentName}>
                <div className="agent-detail-title">
                  <div>
                    <strong>{agent.agentName}</strong>
                    <small>{sourceLabel(agent.sourceStatus)} · {formatDateTime(agent.lastUpdated)}</small>
                  </div>
                  <span>{agent.signal} · {agent.score}/10</span>
                </div>
                <p>{agent.summary}</p>
                <DetailList title="Evidence" items={agent.evidence} />
                <SourceEvidenceList items={agent.sourceItems ?? []} />
                <DetailList title="Warnings" items={agent.warnings} />
              </article>
            ))}
          </div>
        </details>
      </div>
    </div>
  );
}

function ScanUniverseAuditModal({
  command,
  lastUpdated,
  audit,
  onClose,
}: {
  command: string | null;
  lastUpdated: string | null;
  audit: ScanUniverseAudit;
  onClose: () => void;
}) {
  return (
    <div className="modal-backdrop" role="presentation" onMouseDown={onClose}>
      <div className="detail-modal history-result-modal" role="dialog" aria-modal="true" aria-labelledby="scan-universe-title" onMouseDown={(event) => event.stopPropagation()}>
        <div className="modal-header">
          <div>
            <p className="eyebrow">Current Scan</p>
            <h2 id="scan-universe-title">Scan Universe Audit</h2>
            <p>{formatDateTime(lastUpdated)} - {command ?? 'No scan command yet'}</p>
          </div>
          <button className="icon-action" aria-label="Close scan universe audit" onClick={onClose}>
            <X size={18} />
          </button>
        </div>
        <ScanUniverseAuditPanel audit={audit} />
      </div>
    </div>
  );
}

function sourceDescription(sourceStatus: string) {
  const normalized = sourceStatus.toLowerCase();
  if (normalized === 'live') {
    return 'This opportunity uses live Zerodha quotes and Zerodha 5-minute candles. VWAP, EMA 9, EMA 20, RSI, and relative volume are calculated from candle data.';
  }
  if (normalized === 'test-data') {
    return 'This opportunity uses test data. Do not use this result for live trading.';
  }
  return 'Live market data is unavailable for this opportunity.';
}

function DetailMetric({ label, value }: { label: string; value: string }) {
  return (
    <div className="detail-metric">
      <span>{label}</span>
      <strong>{value}</strong>
    </div>
  );
}

function DetailList({ title, items }: { title: string; items: string[] }) {
  if (!items.length) {
    return null;
  }
  return (
    <div className="detail-list">
      <span>{title}</span>
      <ul>
        {items.map((item) => (
          <li key={item}>{item}</li>
        ))}
      </ul>
    </div>
  );
}

function SourceEvidenceList({ items }: { items: SourceItem[] }) {
  if (!items.length) {
    return null;
  }
  const officialItems = items.filter((item) => item.sourceStatus.toLowerCase() === 'official-ingested');
  const otherItems = items.filter((item) => item.sourceStatus.toLowerCase() !== 'official-ingested');

  return (
    <div className="detail-list source-evidence-list">
      <span>Source Snapshot</span>
      {officialItems.length ? (
        <div className="modal-official-evidence">
          <div className="modal-official-evidence-title">
            <strong>Official ingested evidence</strong>
            <StatusPill label={`${officialItems.length} items`} tone="buy" />
          </div>
          <ul>
            {officialItems.slice(0, 4).map((item) => (
              <li key={`official-${item.sourceName}-${item.title}`}>
                <SourceEvidenceLink item={item} />
                <small>{item.sourceName} - {sourceLabel(item.sourceStatus)} - {item.freshness}</small>
              </li>
            ))}
          </ul>
        </div>
      ) : null}
      <ul>
        {otherItems.slice(0, 4).map((item) => (
          <li key={`${item.sourceName}-${item.title}`}>
            <SourceEvidenceLink item={item} />
            <small>{item.sourceName} - {sourceLabel(item.sourceStatus)} - {item.freshness}</small>
          </li>
        ))}
      </ul>
    </div>
  );
}

function SourceEvidenceLink({ item }: { item: SourceItem }) {
  if (!item.sourceUrl?.trim()) {
    return <strong>{item.title}</strong>;
  }
  return <a href={item.sourceUrl} target="_blank" rel="noreferrer">{item.title}</a>;
}

function compareRows(left: StockOpportunity, right: StockOpportunity, key: SortKey, direction: SortDirection) {
  const leftValue = valueForSort(left, key);
  const rightValue = valueForSort(right, key);
  const multiplier = direction === 'asc' ? 1 : -1;

  if (typeof leftValue === 'number' && typeof rightValue === 'number') {
    return (leftValue - rightValue) * multiplier;
  }

  return String(leftValue).localeCompare(String(rightValue), 'en-IN', {
    numeric: true,
    sensitivity: 'base',
  }) * multiplier;
}

function valueForSort(row: StockOpportunity, key: SortKey) {
  if (key === 'lastUpdated') {
    return new Date(row.lastUpdated).getTime();
  }
  if (key === 'candidateSources') {
    return row.candidateSources.join(', ');
  }
  return row[key];
}
