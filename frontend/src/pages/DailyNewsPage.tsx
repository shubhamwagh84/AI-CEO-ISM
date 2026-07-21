import { ExternalLink, Eye, Play, RefreshCw, RotateCcw, Search, Sparkles, Square, Trash2, X } from 'lucide-react';
import { useEffect, useMemo, useRef, useState } from 'react';
import { api } from '../api';
import { StatusPill } from '../components/StatusPill';
import type { DailyNewsAiAnalysis, DailyNewsItem, DailyNewsResponse, PillTone } from '../types';

const AUTO_REFRESH_MS = 15 * 60 * 1000;

function formatDateTime(value?: string | null) {
  if (!value) {
    return '-';
  }
  return new Intl.DateTimeFormat('en-IN', {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(new Date(value));
}

function statusTone(status: string): PillTone {
  if (status === 'live') {
    return 'buy';
  }
  if (status === 'saved') {
    return 'neutral';
  }
  return 'watch';
}

function aiStatusTone(status: string): PillTone {
  if (status === 'DONE') {
    return 'buy';
  }
  if (status === 'FAILED') {
    return 'sell';
  }
  if (status === 'RUNNING') {
    return 'watch';
  }
  return 'neutral';
}

function matchesQuery(item: DailyNewsItem, query: string) {
  if (!query.trim()) {
    return true;
  }
  const normalized = query.trim().toLowerCase();
  return [
    item.title,
    item.description,
    item.publisher,
    item.ageText,
    item.publishedAtText,
  ].some((value) => value.toLowerCase().includes(normalized));
}

export function DailyNewsPage() {
  const [response, setResponse] = useState<DailyNewsResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [autoRunning, setAutoRunning] = useState(false);
  const [lastRefreshAt, setLastRefreshAt] = useState<string | null>(null);
  const [nextRefreshAt, setNextRefreshAt] = useState<string | null>(null);
  const [error, setError] = useState('');
  const [query, setQuery] = useState('');
  const [publisher, setPublisher] = useState('ALL');
  const [selectedItem, setSelectedItem] = useState<DailyNewsItem | null>(null);
  const [analysis, setAnalysis] = useState<DailyNewsAiAnalysis | null>(null);
  const [analysisLoading, setAnalysisLoading] = useState(false);
  const [analysisError, setAnalysisError] = useState('');
  const [rejectingPulseId, setRejectingPulseId] = useState<string | null>(null);
  const [analyzingPulseIds, setAnalyzingPulseIds] = useState<string[]>([]);
  const autoTimerRef = useRef<number | null>(null);

  async function load(refresh = false) {
    setLoading(true);
    setError('');
    try {
      const nextResponse = await api.dailyNews(refresh);
      setResponse(nextResponse);
      if (refresh) {
        setLastRefreshAt(new Date().toISOString());
      }
    } catch (exception) {
      setError(exception instanceof Error ? exception.message : 'Unable to load Zerodha Pulse news.');
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    void load(false);
  }, []);

  useEffect(() => {
    return () => {
      if (autoTimerRef.current !== null) {
        window.clearInterval(autoTimerRef.current);
      }
    };
  }, []);

  function scheduleNextAutoRefresh() {
    setNextRefreshAt(new Date(Date.now() + AUTO_REFRESH_MS).toISOString());
  }

  function startAutoRefresh() {
    if (autoTimerRef.current !== null) {
      window.clearInterval(autoTimerRef.current);
    }
    setAutoRunning(true);
    scheduleNextAutoRefresh();
    void load(true);
    autoTimerRef.current = window.setInterval(() => {
      scheduleNextAutoRefresh();
      void load(true);
    }, AUTO_REFRESH_MS);
  }

  function stopAutoRefresh() {
    if (autoTimerRef.current !== null) {
      window.clearInterval(autoTimerRef.current);
      autoTimerRef.current = null;
    }
    setAutoRunning(false);
    setNextRefreshAt(null);
  }

  function applyAnalysisResult(item: DailyNewsItem, nextAnalysis: DailyNewsAiAnalysis) {
    setResponse((current) => current ? {
      ...current,
      items: nextAnalysis.status === 'DONE' && !nextAnalysis.marketRelevant
        ? current.items.filter((newsItem) => newsItem.pulseId !== item.pulseId)
        : current.items.map((newsItem) => newsItem.pulseId === item.pulseId
          ? { ...newsItem, aiStatus: nextAnalysis.status }
          : newsItem),
      totalCount: nextAnalysis.status === 'DONE' && !nextAnalysis.marketRelevant
        ? Math.max(0, current.totalCount - 1)
        : current.totalCount,
    } : current);
  }

  async function openAnalysis(item: DailyNewsItem) {
    setSelectedItem(item);
    setAnalysis(null);
    setAnalysisError('');
    setAnalysisLoading(true);
    try {
      const nextAnalysis = await api.dailyNewsAnalysis(item.pulseId);
      setAnalysis(nextAnalysis);
    } catch (exception) {
      setAnalysisError(exception instanceof Error ? exception.message : 'Unable to load AI news analysis.');
    } finally {
      setAnalysisLoading(false);
    }
  }

  async function runAnalysis(item: DailyNewsItem, force = false) {
    if (analyzingPulseIds.includes(item.pulseId)) {
      return;
    }
    setAnalyzingPulseIds((current) => [...current, item.pulseId]);
    setError('');
    setResponse((current) => current ? {
      ...current,
      items: current.items.map((newsItem) => newsItem.pulseId === item.pulseId
        ? { ...newsItem, aiStatus: 'RUNNING' }
        : newsItem),
    } : current);
    try {
      const nextAnalysis = await api.analyzeDailyNews(item.pulseId, force);
      applyAnalysisResult(item, nextAnalysis);
      if (selectedItem?.pulseId === item.pulseId) {
        setAnalysis(nextAnalysis);
      }
    } catch (exception) {
      setError(exception instanceof Error ? exception.message : 'Unable to run AI news analysis.');
      setResponse((current) => current ? {
        ...current,
        items: current.items.map((newsItem) => newsItem.pulseId === item.pulseId
          ? { ...newsItem, aiStatus: 'FAILED' }
          : newsItem),
      } : current);
    } finally {
      setAnalyzingPulseIds((current) => current.filter((pulseId) => pulseId !== item.pulseId));
    }
  }

  async function rejectNews(item: DailyNewsItem) {
    setRejectingPulseId(item.pulseId);
    setError('');
    try {
      await api.rejectDailyNews(item.pulseId);
      setResponse((current) => current ? {
        ...current,
        items: current.items.filter((newsItem) => newsItem.pulseId !== item.pulseId),
        totalCount: Math.max(0, current.totalCount - 1),
      } : current);
      if (selectedItem?.pulseId === item.pulseId) {
        closeAnalysis();
      }
    } catch (exception) {
      setError(exception instanceof Error ? exception.message : 'Unable to reject news.');
    } finally {
      setRejectingPulseId(null);
    }
  }

  function closeAnalysis() {
    setSelectedItem(null);
    setAnalysis(null);
    setAnalysisError('');
    setAnalysisLoading(false);
  }

  const publishers = useMemo(() => {
    return Array.from(new Set((response?.items ?? []).map((item) => item.publisher).filter(Boolean))).sort();
  }, [response]);

  const visibleItems = useMemo(() => {
    return (response?.items ?? []).filter((item) => {
      const publisherMatches = publisher === 'ALL' || item.publisher === publisher;
      return publisherMatches && matchesQuery(item, query);
    });
  }, [publisher, query, response]);

  return (
    <section className="page daily-news-page">
      <div className="page-header">
        <div>
          <p className="eyebrow">Zerodha Pulse</p>
          <h1>Daily News</h1>
        </div>
        <div className="daily-news-header-actions">
          <button className="secondary-button" onClick={() => load(true)} disabled={loading}>
            <RefreshCw size={18} />
            {loading ? 'Refreshing' : 'Refresh'}
          </button>
          <button className={autoRunning ? 'danger-button' : 'primary-button'} onClick={autoRunning ? stopAutoRefresh : startAutoRefresh}>
            {autoRunning ? <Square size={17} /> : <Play size={17} />}
            {autoRunning ? 'Stop' : 'Start'}
          </button>
        </div>
      </div>

      {error ? <div className="inline-error">{error}</div> : null}

      <section className="daily-news-toolbar">
        <div className="news-symbol-search">
          <Search size={16} />
          <input
            value={query}
            onChange={(event) => setQuery(event.target.value)}
            placeholder="Search title, publisher, or time"
          />
        </div>
        <select value={publisher} onChange={(event) => setPublisher(event.target.value)}>
          <option value="ALL">All publishers</option>
          {publishers.map((item) => (
            <option value={item} key={item}>{item}</option>
          ))}
        </select>
        <div className="daily-news-status">
          <StatusPill label={response?.sourceStatus ?? 'loading'} tone={statusTone(response?.sourceStatus ?? '')} />
          <strong>{visibleItems.length}</strong>
          <span>of {response?.totalCount ?? 0}</span>
          <span>history {response?.historyCount ?? 0}</span>
        </div>
      </section>

      <section className="daily-news-run-state">
        <span>Last refresh {formatDateTime(lastRefreshAt ?? response?.fetchedAt)}</span>
        <span>Next refresh {formatDateTime(nextRefreshAt)}</span>
        <span>{autoRunning ? 'Auto refresh running every 15 min' : 'Auto refresh stopped'}</span>
      </section>

      <section className="daily-news-list">
        {loading && !response ? (
          <div className="empty-state compact-empty">
            <h2>Loading saved Pulse news</h2>
            <p>Reading stored Zerodha Pulse news.</p>
          </div>
        ) : visibleItems.length ? (
          visibleItems.map((item) => (
            <article className="daily-news-card" key={item.pulseId}>
              <div className="daily-news-meta">
                <StatusPill label={item.publisher} tone="neutral" />
                <span>{item.ageText || formatDateTime(item.publishedAt)}</span>
                <small>{item.publishedAtText}</small>
              </div>
              <h2>{item.title}</h2>
              {item.description ? <p>{item.description}</p> : null}
              <div className="daily-news-footer">
                <span>Saved {formatDateTime(item.lastSeenAt)}</span>
                <div className="daily-news-card-actions">
                  <StatusPill label={`AI ${item.aiStatus ?? 'PENDING'}`} tone={aiStatusTone(item.aiStatus ?? 'PENDING')} />
                  <button className="secondary-button compact-action" onClick={() => openAnalysis(item)}>
                    <Eye size={14} />
                    View
                  </button>
                  <button
                    className="primary-button compact-action"
                    onClick={() => runAnalysis(item)}
                    disabled={analyzingPulseIds.includes(item.pulseId) || item.aiStatus === 'RUNNING'}
                  >
                    <Sparkles size={14} />
                    {analyzingPulseIds.includes(item.pulseId) || item.aiStatus === 'RUNNING' ? 'Analyzing' : 'Analysis'}
                  </button>
                  <button className="danger-button compact-action" onClick={() => rejectNews(item)} disabled={rejectingPulseId === item.pulseId}>
                    <Trash2 size={14} />
                    {rejectingPulseId === item.pulseId ? 'Rejecting' : 'Reject'}
                  </button>
                  <a href={item.url} target="_blank" rel="noreferrer">
                    Open source <ExternalLink size={14} />
                  </a>
                </div>
              </div>
            </article>
          ))
        ) : (
          <div className="empty-state compact-empty">
            <h2>No matching news</h2>
            <p>Try a different search or publisher filter.</p>
          </div>
        )}
      </section>

      {selectedItem ? (
        <div className="daily-news-modal-backdrop" role="presentation" onClick={closeAnalysis}>
          <section className="daily-news-modal" role="dialog" aria-modal="true" aria-label="AI news analysis" onClick={(event) => event.stopPropagation()}>
            <div className="daily-news-modal-header">
              <div>
                <p className="eyebrow">AI News Analysis</p>
                <h2>{selectedItem.title}</h2>
              </div>
              <button className="icon-button" onClick={closeAnalysis} aria-label="Close AI analysis">
                <X size={18} />
              </button>
            </div>

            {analysisLoading ? (
              <div className="empty-state compact-empty">
                <Sparkles size={22} />
                <h2>AI is reading the news</h2>
                <p>Checking article context, stock impact, sentiment, and similar past news.</p>
              </div>
            ) : analysisError ? (
              <div className="inline-error">{analysisError}</div>
            ) : analysis ? (
              <div className="daily-news-analysis">
                <div className="daily-news-analysis-topline">
                  <StatusPill label={analysis.status} tone={aiStatusTone(analysis.status)} />
                  <StatusPill
                    label={analysis.marketRelevant ? analysis.relevanceCategory : 'Hidden'}
                    tone={analysis.marketRelevant ? 'buy' : 'avoid'}
                  />
                  <StatusPill label={analysis.sentimentLabel} tone={analysis.positivePercent >= analysis.negativePercent ? 'buy' : 'sell'} />
                  <span>{analysis.provider} / {analysis.model}</span>
                  <span>Confidence {analysis.confidence}%</span>
                </div>

                {analysis.status === 'FAILED' ? (
                  <div className="daily-news-analysis-failed">
                    <p>{analysis.errorMessage ?? 'AI analysis failed.'}</p>
                    <button className="secondary-button" onClick={() => runAnalysis(selectedItem, true)}>
                      <RotateCcw size={15} />
                      Retry
                    </button>
                  </div>
                ) : (
                  <>
                    {!analysis.marketRelevant ? (
                      <div className="daily-news-hidden-note">
                        <strong>Hidden from Daily News</strong>
                        <p>{analysis.relevanceReason || 'AI classified this as not related to stock, sector, index, or market impact.'}</p>
                      </div>
                    ) : null}

                    <div className="sentiment-bars">
                      <div>
                        <span>Positive {analysis.positivePercent}%</span>
                        <div><i style={{ width: `${analysis.positivePercent}%` }} /></div>
                      </div>
                      <div>
                        <span>Negative {analysis.negativePercent}%</span>
                        <div><i style={{ width: `${analysis.negativePercent}%` }} /></div>
                      </div>
                      <div>
                        <span>Neutral {analysis.neutralPercent}%</span>
                        <div><i style={{ width: `${analysis.neutralPercent}%` }} /></div>
                      </div>
                    </div>

                    <section>
                      <h3>Summary</h3>
                      <p>{analysis.summary || 'No summary returned.'}</p>
                    </section>
                    <section>
                      <h3>Relevance</h3>
                      <p>{analysis.relevanceReason || 'AI did not return a relevance reason.'}</p>
                    </section>
                    <section>
                      <h3>Market Impact</h3>
                      <p>{analysis.marketImpact || 'No market impact returned.'}</p>
                    </section>
                    <section>
                      <h3>Trading View</h3>
                      <p>{analysis.tradingView || 'No trading view returned.'}</p>
                    </section>

                    <section>
                      <h3>Impacted Stocks</h3>
                      {analysis.impactedStocks.length ? (
                        <div className="daily-news-stock-grid">
                          {analysis.impactedStocks.map((stock) => (
                            <article key={`${stock.symbol}-${stock.companyName}`}>
                              <strong>{stock.symbol || 'UNKNOWN'}</strong>
                              <span>{stock.companyName}</span>
                              <StatusPill label={`${stock.impact} ${stock.confidence}%`} tone={stock.impact === 'Negative' ? 'sell' : stock.impact === 'Positive' ? 'buy' : 'neutral'} />
                              <p>{stock.reason}</p>
                            </article>
                          ))}
                        </div>
                      ) : (
                        <p>No impacted stocks returned.</p>
                      )}
                    </section>

                    <section>
                      <h3>Key Drivers</h3>
                      <ul>
                        {analysis.keyDrivers.map((driver) => <li key={driver}>{driver}</li>)}
                      </ul>
                    </section>

                    <section>
                      <h3>Risks</h3>
                      <ul>
                        {analysis.risks.map((risk) => <li key={risk}>{risk}</li>)}
                      </ul>
                    </section>

                    <section>
                      <h3>Past Similar News</h3>
                      <p>{analysis.pastSimilarNewsView || 'No past similar-news view returned.'}</p>
                      {analysis.similarPastEvents.length ? (
                        <div className="daily-news-similar-list">
                          {analysis.similarPastEvents.map((event) => (
                            <article key={`${event.event}-${event.stocks}`}>
                              <strong>{event.event}</strong>
                              <span>{event.stocks}</span>
                              <p>{event.marketReaction}</p>
                              <small>{event.lesson}</small>
                            </article>
                          ))}
                        </div>
                      ) : null}
                    </section>
                  </>
                )}
              </div>
            ) : null}
          </section>
        </div>
      ) : null}
    </section>
  );
}
