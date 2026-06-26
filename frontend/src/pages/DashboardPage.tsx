import { Eye, RefreshCw, Search, Sparkles, X } from 'lucide-react';
import { useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { api, waitForScanJob } from '../api';
import { DecisionConfidencePanel } from '../components/DecisionConfidencePanel';
import { DiscoveryAuditPanel } from '../components/DiscoveryAuditPanel';
import { MetricCard } from '../components/MetricCard';
import { ScanUniverseAuditPanel } from '../components/ScanUniverseAuditPanel';
import { ScanErrorActions } from '../components/ScanErrorActions';
import { StatusPill } from '../components/StatusPill';
import { scanEstimateText, scanEstimateTone, scanLimitFromCommand } from '../scanEstimate';
import type { ScanHistoryItem, ScanJobStatus, ScanResult, StockHistorySummaryItem } from '../types';

function formatDateTime(value?: string | null) {
  if (!value) {
    return 'No scan yet';
  }
  return new Intl.DateTimeFormat('en-IN', {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(new Date(value));
}

export function DashboardPage() {
  const [message, setMessage] = useState('CEO, scan today top intraday opportunities');
  const [result, setResult] = useState<ScanResult | null>(null);
  const [history, setHistory] = useState<ScanHistoryItem[]>([]);
  const [stockMemory, setStockMemory] = useState<StockHistorySummaryItem[]>([]);
  const [selectedHistoryResult, setSelectedHistoryResult] = useState<ScanResult | null>(null);
  const [loading, setLoading] = useState(false);
  const [historyLoadingId, setHistoryLoadingId] = useState('');
  const [initialLoading, setInitialLoading] = useState(true);
  const [error, setError] = useState('');
  const [scanJob, setScanJob] = useState<ScanJobStatus | null>(null);

  useEffect(() => {
    let cancelled = false;
    Promise.all([api.latestScan(), api.scanHistory(), api.stockHistorySummary()])
      .then(([latestResult, scanHistory, stockHistorySummary]) => {
        if (cancelled) {
          return;
        }
        setResult(latestResult);
        setHistory(scanHistory);
        setStockMemory(stockHistorySummary);
      })
      .catch(() => setError('Unable to load latest scan. Please try again.'))
      .finally(() => {
        if (!cancelled) {
          setInitialLoading(false);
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

  const counts = useMemo(() => {
    const base = { BUY: 0, SELL: 0, WATCH: 0, AVOID: 0 };
    result?.opportunities.forEach((item) => {
      base[item.action] += 1;
    });
    return base;
  }, [result]);
  const hasResults = Boolean(result?.opportunities.length);
  const requestedLimit = scanLimitFromCommand(message);
  const estimateTone = scanEstimateTone(requestedLimit);

  async function runScan() {
    await runScanJob(message);
  }

  async function askCeo() {
    await runScanJob(message);
  }

  async function runScanJob(command: string) {
    setLoading(true);
    setError('');
    try {
      const job = await api.startScanJob(command);
      await resumeScanJob(job);
    } catch (scanError) {
      setError(scanError instanceof Error ? scanError.message : 'Scan failed. Please try again.');
    } finally {
      setLoading(false);
      setScanJob(null);
    }
  }

  async function resumeScanJob(job: ScanJobStatus) {
    setLoading(true);
    setError('');
    setScanJob(job);
    try {
      setResult(await waitForScanJob(job.jobId, setScanJob));
      setHistory(await api.scanHistory());
      setStockMemory(await api.stockHistorySummary());
    } catch (scanError) {
      setError(scanError instanceof Error ? scanError.message : 'Scan failed. Please try again.');
    } finally {
      setLoading(false);
      setScanJob(null);
    }
  }

  async function viewHistoryResult(scanId: string) {
    setHistoryLoadingId(scanId);
    setError('');
    try {
      setSelectedHistoryResult(await api.scanHistoryResult(scanId));
    } catch {
      setError('Unable to load this historical scan result.');
    } finally {
      setHistoryLoadingId('');
    }
  }

  return (
    <section className="page">
      <div className="page-header">
        <div>
          <p className="eyebrow">CEO Command Center</p>
          <h1>Intraday opportunity scanner</h1>
          <p className="page-subtitle">
            Latest command: {result?.metadata.command ?? 'No scan command yet'}
          </p>
          <p className="page-subtitle">Last scan: {formatDateTime(result?.lastUpdated)}</p>
        </div>
        <button className="secondary-button" onClick={runScan} disabled={loading}>
          <RefreshCw size={18} />
          {loading ? 'Scanning' : 'Run Intraday Scan'}
        </button>
      </div>

      <div className="ceo-box">
        <Search size={20} />
        <input value={message} onChange={(event) => setMessage(event.target.value)} />
        <button className="primary-button" onClick={askCeo} disabled={loading}>
          <Sparkles size={18} />
          Ask CEO
        </button>
      </div>
      <div className={`scan-estimate ${estimateTone}`}>
        <strong>Top {requestedLimit}</strong>
        <span>{scanEstimateText(requestedLimit)}</span>
      </div>
      {result?.ceoSummary ? (
        <article className="ceo-summary-panel">
          <strong>CEO summary</strong>
          <p>{result.ceoSummary}</p>
        </article>
      ) : null}
      {result?.orchestrationSteps?.length ? (
        <section className="orchestration-panel">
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
      ) : null}

      {error ? (
        <div className="inline-error">
          <span>{error}</span>
          <ScanErrorActions error={error} />
        </div>
      ) : null}
      {scanJob ? <ScanJobProgress job={scanJob} /> : null}
      {initialLoading ? <div className="empty-state"><h2>Loading latest scan</h2><p>Checking whether an intraday scan is already available.</p></div> : null}

      {!initialLoading ? <div className="metrics-grid">
        <MetricCard label="Market Bias" value={result?.marketContext?.marketBias ?? 'No scan'} detail={result?.marketContext?.breadth ?? 'Run scan to load context'} />
        <MetricCard label="Risk Environment" value={result?.marketContext?.riskEnvironment ?? '-'} detail={result?.marketContext?.sourceStatus ?? 'No live context'} />
        <MetricCard label="Preferred Side" value={result?.marketContext?.preferredSide ?? '-'} detail={`Provider: ${result?.dataProvider ?? 'unavailable'}`} />
        <MetricCard label="Stocks Scanned" value={`${result?.stocksScanned ?? 0}`} detail={result?.status ?? 'idle'} />
      </div> : null}

      <div className="summary-row">
        <StatusPill label={`BUY ${counts.BUY}`} tone="buy" />
        <StatusPill label={`SELL ${counts.SELL}`} tone="sell" />
        <StatusPill label={`WATCH ${counts.WATCH}`} tone="watch" />
        <StatusPill label={`AVOID ${counts.AVOID}`} tone="avoid" />
      </div>

      {!initialLoading && hasResults ? (
        <>
          <div className="section-title">
            <h2>Top opportunities</h2>
            <Link to="/opportunities">View all</Link>
          </div>

          <div className="compact-list">
            {result?.opportunities.slice(0, 5).map((item) => (
              <Link to={`/stocks/${item.symbol}`} className="compact-row" key={item.symbol}>
                <strong>{item.symbol}</strong>
                <span>{item.companyName}</span>
                <StatusPill label={item.action} tone={item.action.toLowerCase() as 'buy' | 'sell' | 'watch' | 'avoid'} />
                <b>{item.confidence}%</b>
              </Link>
            ))}
          </div>
        </>
      ) : !initialLoading ? (
        <div className="empty-state">
          <h2>No scan results yet</h2>
          <p>Click Run Intraday Scan or ask CEO to generate the latest intraday opportunities.</p>
        </div>
      ) : null}

      {!initialLoading ? (
        <section className="recurring-section">
          <div className="section-title">
            <h2>Recurring opportunities</h2>
            <span>{stockMemory.length} tracked stocks</span>
          </div>
          {stockMemory.length ? (
            <div className="recurring-grid">
              {stockMemory.map((item) => (
                <Link className="recurring-item" to={`/stocks/${item.symbol}`} key={item.symbol}>
                  <div>
                    <strong>{item.symbol}</strong>
                    <span>{item.companyName}</span>
                  </div>
                  <StatusPill label={item.latestAction} tone={item.latestAction.toLowerCase() as 'buy' | 'sell' | 'watch' | 'avoid'} />
                  <div className="recurring-metrics">
                    <span>{item.appearances} scans</span>
                    <span>{item.averageConfidence}% avg</span>
                    <span>{item.bestConfidence}% best</span>
                    <span>{formatDateTime(item.latestScanTime)}</span>
                  </div>
                  <div className="history-actions">
                    <StatusPill label={`BUY ${item.actionSplit.BUY}`} tone="buy" />
                    <StatusPill label={`SELL ${item.actionSplit.SELL}`} tone="sell" />
                    <StatusPill label={`WATCH ${item.actionSplit.WATCH}`} tone="watch" />
                    <StatusPill label={`AVOID ${item.actionSplit.AVOID}`} tone="avoid" />
                  </div>
                </Link>
              ))}
            </div>
          ) : (
            <div className="empty-state">
              <h2>No recurring memory yet</h2>
              <p>Run scans to build stock memory across historical opportunities.</p>
            </div>
          )}
        </section>
      ) : null}

      {!initialLoading ? (
        <section className="history-section">
          <div className="section-title">
            <h2>Recent scan history</h2>
            <Link to="/history">{history.length} saved runs</Link>
          </div>
          {history.length ? (
            <div className="history-list">
              {history.slice(0, 8).map((item) => (
                <article className="history-item" key={item.scanId}>
                  <div>
                    <strong>{formatDateTime(item.lastUpdated)}</strong>
                    <p>{item.command}</p>
                  </div>
                  <div className="history-metrics">
                    <span>{item.resultCount}/{item.resultLimit} results</span>
                    <span>{item.stocksScanned} scanned</span>
                    <span>{item.marketBias}</span>
                    <span>{item.riskEnvironment} risk</span>
                  </div>
                  <div className="history-actions">
                    <StatusPill label={`BUY ${item.buyCount}`} tone="buy" />
                    <StatusPill label={`SELL ${item.sellCount}`} tone="sell" />
                    <StatusPill label={`WATCH ${item.watchCount}`} tone="watch" />
                    <StatusPill label={`AVOID ${item.avoidCount}`} tone="avoid" />
                  </div>
                  <button className="secondary-button history-view-button" onClick={() => viewHistoryResult(item.scanId)} disabled={historyLoadingId === item.scanId}>
                    <Eye size={17} />
                    {historyLoadingId === item.scanId ? 'Loading' : 'View results'}
                  </button>
                </article>
              ))}
            </div>
          ) : (
            <div className="empty-state">
              <h2>No scan history yet</h2>
              <p>Run the first scan and this section will show previous commands, timing, result count, and action split.</p>
            </div>
          )}
        </section>
      ) : null}

      <p className="disclaimer">{result?.disclaimer}</p>

      {selectedHistoryResult ? (
        <HistoryResultModal result={selectedHistoryResult} onClose={() => setSelectedHistoryResult(null)} />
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

function HistoryResultModal({ result, onClose }: { result: ScanResult; onClose: () => void }) {
  return (
    <div className="modal-backdrop" role="presentation" onMouseDown={onClose}>
      <div className="detail-modal history-result-modal" role="dialog" aria-modal="true" aria-labelledby="history-result-title" onMouseDown={(event) => event.stopPropagation()}>
        <div className="modal-header">
          <div>
            <p className="eyebrow">Historical Scan</p>
            <h2 id="history-result-title">{result.opportunities.length}/{result.metadata.resultLimit} results</h2>
            <p>{formatDateTime(result.lastUpdated)} · {result.metadata.command}</p>
          </div>
          <button className="icon-action" aria-label="Close historical scan results" onClick={onClose}>
            <X size={18} />
          </button>
        </div>

        {result.discoveryAudits?.length ? <DiscoveryAuditPanel audits={result.discoveryAudits} /> : null}
        {result.universeAudit ? <ScanUniverseAuditPanel audit={result.universeAudit} /> : null}

        <div className="history-result-list">
          {result.opportunities.map((item) => (
            <article className="history-result-row" key={item.symbol}>
              <div>
                <strong>#{item.rank} {item.symbol}</strong>
                <span>{item.companyName}</span>
              </div>
              <StatusPill label={item.action} tone={item.action.toLowerCase() as 'buy' | 'sell' | 'watch' | 'avoid'} />
              <span>Rs {item.currentPrice}</span>
              <span>{item.confidence}%</span>
              <span>{item.qaStatus}</span>
              {hasOfficialEvidence(item) ? (
                <StatusPill label="Official evidence" tone="buy" />
              ) : (
                <span>-</span>
              )}
              <Link to={`/stocks/${item.symbol}`} onClick={onClose}>Open</Link>
              <div className="history-result-explain">
                <p>{item.reason}</p>
                <DecisionConfidencePanel opportunity={item} />
              </div>
            </article>
          ))}
        </div>
      </div>
    </div>
  );
}

function hasOfficialEvidence(item: ScanResult['opportunities'][number]) {
  return item.agentSummaries.some((agent) =>
    (agent.sourceItems ?? []).some((source) => source.sourceStatus.toLowerCase() === 'official-ingested')
  );
}
