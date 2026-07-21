import { Bot, BrainCircuit, History, RefreshCw, Search, ShieldAlert, Sparkles } from 'lucide-react';
import { useEffect, useState } from 'react';
import { api } from '../api';
import type { AiAgentSourceFilters, AiIntradayAgentHistoryItem, AiIntradayAgentResponse, AiIntradaySourceSummary, AiIntradayStockInvestigation, AiIntradayStockPick } from '../types';

const defaultAiFilters: AiAgentSourceFilters = {
  includeNifty: false,
  includeBulkDeals: true,
  includeBlockDeals: true,
  includeFnoStocks: false,
  includeTopGainers: true,
  includeTopLosers: true,
  includeVolumeShockers: true,
  includeTopVolume: true,
  includeOiStocks: true,
};

const aiFilterOptions: Array<{ key: keyof AiAgentSourceFilters; label: string }> = [
  { key: 'includeNifty', label: 'Nifty stocks' },
  { key: 'includeBulkDeals', label: 'Bulk deal stocks' },
  { key: 'includeBlockDeals', label: 'Block deal stocks' },
  { key: 'includeFnoStocks', label: 'F&O stocks' },
  { key: 'includeTopGainers', label: 'Top gainers' },
  { key: 'includeTopLosers', label: 'Top losers' },
  { key: 'includeVolumeShockers', label: 'Volume shockers' },
  { key: 'includeTopVolume', label: 'Top by volume' },
  { key: 'includeOiStocks', label: 'OI stocks' },
];

function formatDateTime(value?: string | null) {
  if (!value) return '-';
  return new Intl.DateTimeFormat('en-IN', {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(new Date(value));
}

function formatNumber(value?: number | null) {
  if (value == null || Number.isNaN(value)) return '-';
  return value.toLocaleString('en-IN', { maximumFractionDigits: 2 });
}

function formatPercent(value?: number | null) {
  if (value == null || Number.isNaN(value)) return '-';
  const sign = value > 0 ? '+' : '';
  return `${sign}${value.toFixed(2)}%`;
}

export function AiAgentPage() {
  const [command, setCommand] = useState('');
  const [filters, setFilters] = useState<AiAgentSourceFilters>(defaultAiFilters);
  const [report, setReport] = useState<AiIntradayAgentResponse | null>(null);
  const [history, setHistory] = useState<AiIntradayAgentHistoryItem[]>([]);
  const [loadingMode, setLoadingMode] = useState<'search' | 'analyze' | ''>('');
  const [historyLoading, setHistoryLoading] = useState(true);
  const [error, setError] = useState('');

  async function loadHistory(restoreLatest: boolean) {
    setHistoryLoading(true);
    try {
      const snapshot = await api.aiAgentHistory(20);
      setHistory(snapshot.history);
      if (restoreLatest && snapshot.latest?.report) {
        setReport(snapshot.latest.report);
        setCommand(snapshot.latest.report.query ?? '');
      }
    } catch (exception) {
      setError(exception instanceof Error ? exception.message : 'Unable to load saved AI agent history.');
    } finally {
      setHistoryLoading(false);
    }
  }

  useEffect(() => {
    void loadHistory(true);
  }, []);

  async function runSearch() {
    if (!command.trim()) {
      setError('Type a stock or intraday question first.');
      return;
    }
    setLoadingMode('search');
    setError('');
    try {
      setReport(await api.searchIntradayAgent(command.trim(), filters));
      await loadHistory(false);
    } catch (exception) {
      setError(exception instanceof Error ? exception.message : 'Unable to search with AI agent.');
    } finally {
      setLoadingMode('');
    }
  }

  async function runAnalyze() {
    setLoadingMode('analyze');
    setError('');
    try {
      setReport(await api.analyzeIntradayAgent(command.trim(), filters));
      await loadHistory(false);
    } catch (exception) {
      setError(exception instanceof Error ? exception.message : 'Unable to analyze with AI agent.');
    } finally {
      setLoadingMode('');
    }
  }

  const allFiltersSelected = aiFilterOptions.every((option) => filters[option.key]);
  const loading = Boolean(loadingMode);

  function toggleAllFilters(checked: boolean) {
    setFilters(Object.fromEntries(aiFilterOptions.map((option) => [option.key, checked])) as AiAgentSourceFilters);
  }

  return (
    <section className="page ai-agent-page">
      <div className="page-header ai-agent-header">
        <div>
          <p className="eyebrow">AI Command Center</p>
          <h1>Intraday AI Agent</h1>
          <p className="page-subtitle">One focused agent that studies today&apos;s portal data and ranks real intraday positive and negative stocks.</p>
        </div>
        <div className="ai-agent-status">
          <BrainCircuit size={20} />
          <span>Latest portal context only</span>
        </div>
      </div>

      <section className="ai-command-panel">
        <div className="ai-command-input">
          <Search size={18} />
          <input
            value={command}
            onChange={(event) => setCommand(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === 'Enter') void runSearch();
            }}
            placeholder="RELIANCE analyze, why TCS falling, best intraday setup today"
          />
        </div>
        <button className="secondary-button" onClick={runSearch} disabled={Boolean(loadingMode)}>
          {loadingMode === 'search' ? <RefreshCw size={17} className="spin-icon" /> : <Search size={17} />}
          Search
        </button>
        <button className="primary-button" onClick={runAnalyze} disabled={Boolean(loadingMode)}>
          {loadingMode === 'analyze' ? <RefreshCw size={17} className="spin-icon" /> : <Sparkles size={17} />}
          Analyze
        </button>
      </section>

      <section className="ai-source-filter-panel">
        <div className="section-heading-row">
          <div>
            <h2>AI Stock Sources</h2>
            <span>Select only the stock groups you want AI to investigate.</span>
          </div>
        </div>
        <div className="scan-source-row">
          <label>
            <input
              type="checkbox"
              checked={allFiltersSelected}
              onChange={(event) => toggleAllFilters(event.target.checked)}
              disabled={loading}
            />
            <span>All</span>
          </label>
          {aiFilterOptions.map((option) => (
            <label key={option.key}>
              <input
                type="checkbox"
                checked={filters[option.key]}
                onChange={(event) => setFilters((current) => ({ ...current, [option.key]: event.target.checked }))}
                disabled={loading}
              />
              <span>{option.label}</span>
            </label>
          ))}
        </div>
      </section>

      {error ? (
        <div className="inline-error">
          <ShieldAlert size={16} />
          <span>{error}</span>
        </div>
      ) : null}

      <section className="ai-history-panel">
        <div className="section-heading-row">
          <div>
            <h2>Recent AI History</h2>
            <span>{historyLoading ? 'Loading saved reports' : `${history.length} report(s), auto-cleared after 48 hours`}</span>
          </div>
          <button className="secondary-button" onClick={() => void loadHistory(false)} disabled={historyLoading || Boolean(loadingMode)}>
            <History size={16} />
            Refresh history
          </button>
        </div>
        {history.length ? (
          <div className="ai-history-list">
            {history.map((item) => (
              <button
                className={`ai-history-item ${report?.generatedAt === item.report.generatedAt ? 'active' : ''}`}
                key={item.id}
                onClick={() => {
                  setReport(item.report);
                  setCommand(item.report.query ?? '');
                }}
              >
                <strong>{item.report.mode}</strong>
                <span>{formatDateTime(item.savedAt)}</span>
                <small>{item.report.query || 'Full market analysis'}</small>
              </button>
            ))}
          </div>
        ) : (
          <div className="empty-state compact-empty">
            <p>No saved AI history yet. Your next successful Search or Analyze result will stay here for 48 hours.</p>
          </div>
        )}
      </section>

      {report ? (
        <>
          <section className="ai-report-summary">
            <div>
              <span>Generated</span>
              <strong>{formatDateTime(report.generatedAt)}</strong>
            </div>
            <div>
              <span>Mode</span>
              <strong>{report.mode}</strong>
            </div>
            <div>
              <span>Source</span>
              <strong>{report.sourceStatus}</strong>
            </div>
          </section>

          <section className="ai-read-panel">
            <div>
              <p className="eyebrow">AI Summary</p>
              <h2>{report.summary}</h2>
            </div>
            <p>{report.marketRead}</p>
          </section>

          <InvestigationSection rows={report.stockInvestigations ?? []} />

          <section className="ai-read-panel">
            <div>
              <p className="eyebrow">Final Chief Analyst Review</p>
              <h2>{report.chiefReviewSummary || 'Chief review ranked the final positive and negative intraday watchlists.'}</h2>
            </div>
          </section>

          <div className="ai-result-grid">
            <PickSection
              title="Positive Intraday Watchlist"
              tone="positive"
              rows={report.positive}
              question={report.analysisQuestion}
              aiSummary={report.positiveAiSummary}
            />
            <PickSection
              title="Negative Intraday Watchlist"
              tone="negative"
              rows={report.negative}
              question={report.analysisQuestion}
              aiSummary={report.negativeAiSummary}
            />
          </div>

          <SourceStrip sources={report.sources} />

          {report.rejected.length ? <PickSection title="Rejected / Weak Evidence" tone="neutral" rows={report.rejected} compact /> : null}

          {report.warnings.length ? (
            <section className="ai-warning-panel">
              <h2>Warnings</h2>
              {report.warnings.map((warning) => <p key={warning}>{warning}</p>)}
            </section>
          ) : null}
        </>
      ) : (
        <section className="empty-state ai-agent-empty">
          <Bot size={34} />
          <h2>Ready for intraday study</h2>
          <p>Click Analyze for the full market read, or type a stock/question and click Search.</p>
        </section>
      )}
    </section>
  );
}

function InvestigationSection({ rows }: { rows: AiIntradayStockInvestigation[] }) {
  const [activeView, setActiveView] = useState<'Positive' | 'Negative' | 'Rejected'>('Positive');
  const groupedRows = {
    Positive: rows.filter((row) => row.verdict.toLowerCase().includes('positive')),
    Negative: rows.filter((row) => row.verdict.toLowerCase().includes('negative')),
    Rejected: rows.filter((row) => row.verdict.toLowerCase().includes('reject') || row.verdict.toLowerCase().includes('bubble')),
  };
  const visibleRows = groupedRows[activeView];

  return (
    <section className="ai-investigation-section">
      <div className="section-heading-row">
        <div>
          <h2>AI Stock Investigations</h2>
          <span>{rows.length} stock case(s) reviewed before chief review</span>
        </div>
      </div>
      <div className="ai-view-toggle" role="radiogroup" aria-label="AI investigation category">
        {(['Positive', 'Negative', 'Rejected'] as const).map((view) => (
          <button
            key={view}
            type="button"
            role="radio"
            aria-checked={activeView === view}
            className={activeView === view ? 'active' : ''}
            onClick={() => setActiveView(view)}
          >
            {view}
            <span>{groupedRows[view].length}</span>
          </button>
        ))}
      </div>
      {rows.length ? (
        <div className="ai-investigation-list">
          {visibleRows.length ? visibleRows.map((row, index) => (
            <article className="ai-investigation-card" key={`${row.symbol}-${index}`}>
              <div className="ai-pick-topline">
                <div>
                  <span>#{row.rank || index + 1}</span>
                  <strong>{row.symbol}</strong>
                  <small>{row.companyName || 'Company name unavailable'}</small>
                </div>
                <div className="ai-pick-action">
                  <strong>{row.verdict}</strong>
                  <span>{row.confidence}% confidence</span>
                </div>
              </div>

              <div className="ai-section-summary">
                <div>
                  <span>Question AI asked</span>
                  <p>{row.investigationQuestion}</p>
                </div>
                <div>
                  <span>AI returned</span>
                  <p>{row.aiReturned || row.finalSummary}</p>
                </div>
              </div>

              <div className="ai-metric-row">
                <span>Positive <strong className="positive-text">{row.positivePercent}%</strong></span>
                <span>Negative <strong className="negative-text">{row.negativePercent}%</strong></span>
                <span>Verdict <strong>{row.verdict}</strong></span>
                <span>Bubble check <strong>{row.bubbleCheck}</strong></span>
              </div>

              <p>{row.whyTrending}</p>
              <p>{row.newsAndSectorImpact}</p>
              <p>{row.todayMoveRead}</p>
              <p>{row.finalSummary}</p>

              <TagList label="Sections" values={row.sections} />
              <BulletList label="Evidence" values={row.evidence} />
              <BulletList label="Risk" values={row.risks} />
            </article>
          )) : (
            <div className="empty-state compact-empty">
              <p>No {activeView.toLowerCase()} stock investigations in this report.</p>
            </div>
          )}
        </div>
      ) : (
        <div className="empty-state compact-empty">
          <p>No stock-level AI investigations were saved in this report.</p>
        </div>
      )}
    </section>
  );
}

function PickSection({
  title,
  tone,
  rows,
  compact = false,
  question,
  aiSummary,
}: {
  title: string;
  tone: 'positive' | 'negative' | 'neutral';
  rows: AiIntradayStockPick[];
  compact?: boolean;
  question?: string | null;
  aiSummary?: string | null;
}) {
  return (
    <section className={`ai-pick-section ${tone}`}>
      <div className="section-heading-row">
        <div>
          <h2>{title}</h2>
          <span>{rows.length} stock(s)</span>
        </div>
      </div>
      {question || aiSummary ? (
        <div className="ai-section-summary">
          {question ? (
            <div>
              <span>Question AI asked</span>
              <p>{question}</p>
            </div>
          ) : null}
          {aiSummary ? (
            <div>
              <span>AI returned</span>
              <p>{aiSummary}</p>
            </div>
          ) : null}
        </div>
      ) : null}
      {rows.length ? (
        <div className="ai-pick-list">
          {rows.map((row, index) => (
            <article className="ai-pick-card" key={`${title}-${row.symbol}-${index}`}>
              <div className="ai-pick-topline">
                <div>
                  <span>#{row.rank || index + 1}</span>
                  <strong>{row.symbol}</strong>
                  <small>{row.companyName}</small>
                </div>
                <div className="ai-pick-action">
                  <strong>{row.action}</strong>
                  <span>{row.confidence}%</span>
                </div>
              </div>

              <div className="ai-metric-row">
                <span>Price <strong>{formatNumber(row.currentPrice)}</strong></span>
                <span>Change <strong className={(row.changePercent ?? 0) >= 0 ? 'positive-text' : 'negative-text'}>{formatPercent(row.changePercent)}</strong></span>
                <span>Volume <strong>{formatNumber(row.volume)}</strong></span>
                <span>OI <strong>{formatPercent(row.oiChangePercent)}</strong></span>
              </div>

              <p>{row.whyTrending}</p>
              {!compact ? <p>{row.intradayReason}</p> : null}

              <div className="ai-detail-grid">
                <div>
                  <span>Continuation</span>
                  <strong>{row.trendContinuation}</strong>
                </div>
                <div>
                  <span>Entry timing</span>
                  <strong>{row.entryTiming}</strong>
                </div>
                <div>
                  <span>Normalise point</span>
                  <strong>{row.normalisationPoint}</strong>
                </div>
              </div>

              <TagList label="Sources" values={row.sources} />
              <BulletList label="Evidence" values={row.evidence} />
              <BulletList label="Risk" values={row.risks} />
            </article>
          ))}
        </div>
      ) : (
        <div className="empty-state compact-empty">
          <p>No strong stock selected in this section.</p>
        </div>
      )}
    </section>
  );
}

function TagList({ label, values }: { label: string; values: string[] }) {
  if (!values.length) return null;
  return (
    <div className="ai-tags">
      <span>{label}</span>
      {values.slice(0, 8).map((value) => <strong key={value}>{value}</strong>)}
    </div>
  );
}

function BulletList({ label, values }: { label: string; values: string[] }) {
  if (!values.length) return null;
  return (
    <div className="ai-bullets">
      <span>{label}</span>
      <ul>
        {values.slice(0, 4).map((value) => <li key={value}>{value}</li>)}
      </ul>
    </div>
  );
}

function SourceStrip({ sources }: { sources: AiIntradaySourceSummary[] }) {
  return (
    <section className="ai-source-strip">
      {sources.map((source) => (
        <article key={`${source.source}-${source.updatedAt}`}>
          <span>{source.source}</span>
          <strong>{source.itemCount}</strong>
          <small>{source.status} / {formatDateTime(source.updatedAt)}</small>
        </article>
      ))}
    </section>
  );
}
