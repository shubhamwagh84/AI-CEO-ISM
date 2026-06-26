import { Eye, RefreshCw, Search, X } from 'lucide-react';
import { useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api';
import { DecisionConfidencePanel } from '../components/DecisionConfidencePanel';
import { DiscoveryAuditPanel } from '../components/DiscoveryAuditPanel';
import { MetricCard } from '../components/MetricCard';
import { ScanUniverseAuditPanel } from '../components/ScanUniverseAuditPanel';
import { StatusPill } from '../components/StatusPill';
import type { ScanHistoryItem, ScanResult } from '../types';

function formatDateTime(value?: string | null) {
  if (!value) {
    return 'No scan yet';
  }
  return new Intl.DateTimeFormat('en-IN', {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(new Date(value));
}

function actionTone(action: 'BUY' | 'SELL' | 'WATCH' | 'AVOID') {
  return action.toLowerCase() as 'buy' | 'sell' | 'watch' | 'avoid';
}

export function HistoryPage() {
  const [history, setHistory] = useState<ScanHistoryItem[]>([]);
  const [selectedResult, setSelectedResult] = useState<ScanResult | null>(null);
  const [query, setQuery] = useState('');
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [historyLoadingId, setHistoryLoadingId] = useState('');
  const [error, setError] = useState('');

  async function loadHistory(isRefresh = false) {
    isRefresh ? setRefreshing(true) : setLoading(true);
    setError('');
    try {
      setHistory(await api.scanHistory());
    } catch {
      setError('Unable to load scan history. Please try again.');
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }

  useEffect(() => {
    loadHistory();
  }, []);

  const filteredHistory = useMemo(() => {
    const normalized = query.trim().toLowerCase();
    if (!normalized) {
      return history;
    }
    return history.filter((item) =>
      [item.command, item.marketBias, item.riskEnvironment, item.dataProvider]
        .join(' ')
        .toLowerCase()
        .includes(normalized)
    );
  }, [history, query]);

  const totals = useMemo(() => {
    return history.reduce(
      (sum, item) => ({
        scans: sum.scans + 1,
        results: sum.results + item.resultCount,
        buy: sum.buy + item.buyCount,
        sell: sum.sell + item.sellCount,
        watch: sum.watch + item.watchCount,
        avoid: sum.avoid + item.avoidCount,
      }),
      { scans: 0, results: 0, buy: 0, sell: 0, watch: 0, avoid: 0 }
    );
  }, [history]);

  async function viewHistoryResult(scanId: string) {
    setHistoryLoadingId(scanId);
    setError('');
    try {
      setSelectedResult(await api.scanHistoryResult(scanId));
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
          <p className="eyebrow">Scan History</p>
          <h1>Last 7 days</h1>
          <p className="page-subtitle">Review recent intraday scans and open the exact saved results.</p>
        </div>
        <button className="secondary-button" onClick={() => loadHistory(true)} disabled={refreshing}>
          <RefreshCw size={18} />
          {refreshing ? 'Refreshing' : 'Refresh'}
        </button>
      </div>

      {error ? <div className="inline-error">{error}</div> : null}

      <div className="metrics-grid">
        <MetricCard label="Scans" value={`${totals.scans}`} detail="Last 7 days only" />
        <MetricCard label="Saved Results" value={`${totals.results}`} detail="Across visible scans" />
        <MetricCard label="BUY / SELL" value={`${totals.buy} / ${totals.sell}`} detail="Action split" />
        <MetricCard label="WATCH / AVOID" value={`${totals.watch} / ${totals.avoid}`} detail="Action split" />
      </div>

      <div className="ceo-box history-search">
        <Search size={20} />
        <input value={query} onChange={(event) => setQuery(event.target.value)} placeholder="Search command, market bias, risk..." />
      </div>

      {loading ? (
        <div className="empty-state">
          <h2>Loading scan history</h2>
          <p>Checking saved scan runs from the last 7 days.</p>
        </div>
      ) : filteredHistory.length ? (
        <div className="history-list history-page-list">
          {filteredHistory.map((item) => (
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
          <h2>No visible scan history</h2>
          <p>Only scans from the last 7 days are shown here. Run a new scan to add fresh history.</p>
        </div>
      )}

      {selectedResult ? (
        <HistoryResultModal result={selectedResult} onClose={() => setSelectedResult(null)} />
      ) : null}
    </section>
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
            <p>{formatDateTime(result.lastUpdated)} - {result.metadata.command}</p>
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
              <StatusPill label={item.action} tone={actionTone(item.action)} />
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
