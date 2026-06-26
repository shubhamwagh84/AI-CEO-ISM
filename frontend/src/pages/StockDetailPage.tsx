import { ArrowLeft, AlertTriangle, CheckCircle2, Gauge, Newspaper, SearchCheck, ShieldAlert, Users, Waves } from 'lucide-react';
import { useEffect, useMemo, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { api } from '../api';
import { DecisionConfidencePanel } from '../components/DecisionConfidencePanel';
import { MetricCard } from '../components/MetricCard';
import { StatusPill } from '../components/StatusPill';
import { sourceLabel, sourceTone } from '../sourceLabels';
import type { AgentSummary, NewsSignal, PillTone, ResearchSignal, SourceItem, StockCandle, StockCandlesResponse, StockHistoryResult, StockOpportunity } from '../types';

function formatDateTime(value?: string | null) {
  if (!value) {
    return 'No scan yet';
  }
  return new Intl.DateTimeFormat('en-IN', {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(new Date(value));
}

function actionTone(action: 'BUY' | 'SELL' | 'WATCH' | 'AVOID'): PillTone {
  return action.toLowerCase() as PillTone;
}

function agentIcon(agentName: string) {
  if (agentName.includes('Technical')) return Gauge;
  if (agentName.includes('Volume')) return Waves;
  if (agentName.includes('Risk')) return ShieldAlert;
  if (agentName.includes('Research')) return SearchCheck;
  if (agentName.includes('News')) return Newspaper;
  if (agentName.includes('Social')) return Users;
  if (agentName.includes('QA')) return CheckCircle2;
  return AlertTriangle;
}

export function StockDetailPage() {
  const { symbol = '' } = useParams();
  const [item, setItem] = useState<StockOpportunity | null>(null);
  const [history, setHistory] = useState<StockHistoryResult | null>(null);
  const [news, setNews] = useState<NewsSignal | null>(null);
  const [research, setResearch] = useState<ResearchSignal | null>(null);
  const [candles, setCandles] = useState<StockCandlesResponse | null>(null);

  useEffect(() => {
    if (symbol) {
      api.stockAnalysis(symbol).then(setItem).catch(() => undefined);
      api.stockHistory(symbol).then(setHistory).catch(() => undefined);
      api.stockNews(symbol).then(setNews).catch(() => undefined);
      api.stockResearch(symbol).then(setResearch).catch(() => undefined);
    }
  }, [symbol]);

  useEffect(() => {
    if (item) {
      api.stockCandles(item.symbol, '5m', item.exchange || 'NSE').then(setCandles).catch(() => undefined);
    }
  }, [item]);

  const warningCount = useMemo(
    () => item?.agentSummaries.reduce((sum, agent) => sum + agent.warnings.length, 0) ?? 0,
    [item]
  );
  const averageAgentScore = useMemo(() => {
    if (!item?.agentSummaries.length) {
      return 0;
    }
    return Math.round((item.agentSummaries.reduce((sum, agent) => sum + agent.score, 0) / item.agentSummaries.length) * 10) / 10;
  }, [item]);

  if (!item) {
    return <section className="page">Loading analysis...</section>;
  }

  return (
    <section className="page">
      <Link className="back-link" to="/opportunities">
        <ArrowLeft size={18} />
        Opportunities
      </Link>

      <div className="stock-hero">
        <div>
          <p className="eyebrow">{item.sector}</p>
          <h1>{item.symbol}</h1>
          <p>{item.companyName}</p>
        </div>
        <div className="hero-action">
          <StatusPill label={item.action} tone={actionTone(item.action)} />
          <strong>{item.confidence}% confidence</strong>
          <span>{formatDateTime(item.lastUpdated)}</span>
        </div>
      </div>

      <div className="metrics-grid">
        <MetricCard label="Current Price" value={`Rs ${item.currentPrice}`} />
        <MetricCard label="Entry Level" value={`Rs ${item.entryPrice}`} />
        <MetricCard label="Target 1 / 2" value={`Rs ${item.target1} / ${item.target2}`} />
        <MetricCard label="Stop Loss" value={`Rs ${item.stopLoss}`} detail={item.riskLevel} />
        <MetricCard label="Risk Reward" value={`1:${item.riskRewardRatio}`} detail={item.positionSizeSuggestion} />
        <MetricCard label="Agent Score" value={`${averageAgentScore}/10`} detail={`${warningCount} warnings`} />
      </div>

      <section className="stock-decision-layout">
        <article className="ceo-recommendation">
          <div>
            <p className="eyebrow">Final CEO Recommendation</p>
            <h2>{item.action} {item.symbol}</h2>
          </div>
          <StatusPill label={item.qaStatus} tone={item.qaStatus.toLowerCase().includes('pass') ? 'buy' : 'watch'} />
          <p>{item.reason}</p>
          <div className="tag-row">
            <span>{item.riskLevel} risk</span>
            <span>{item.positionSizeSuggestion}</span>
            <span>{sourceLabel(item.sourceStatus)}</span>
          </div>
        </article>

        <PriceLevels item={item} />
      </section>

      <DecisionConfidencePanel opportunity={item} />

      <CandleChartPanel candles={candles} opportunity={item} />

      <section className="stock-history-section">
        <div className="section-title">
          <h2>Historical intelligence</h2>
          <span>{history?.appearances ?? 0} appearances</span>
        </div>

        {history && history.appearances > 0 ? (
          <>
            <div className="metrics-grid">
              <MetricCard label="Latest Action" value={history.latestAction} detail={formatDateTime(history.latestScanTime)} />
              <MetricCard label="Latest Confidence" value={`${history.latestConfidence}%`} />
              <MetricCard label="Average Confidence" value={`${history.averageConfidence}%`} />
              <MetricCard label="Best Confidence" value={`${history.bestConfidence}%`} />
            </div>

            <div className="history-actions stock-history-actions">
              <StatusPill label={`BUY ${history.actionSplit.BUY}`} tone="buy" />
              <StatusPill label={`SELL ${history.actionSplit.SELL}`} tone="sell" />
              <StatusPill label={`WATCH ${history.actionSplit.WATCH}`} tone="watch" />
              <StatusPill label={`AVOID ${history.actionSplit.AVOID}`} tone="avoid" />
            </div>

            <div className="stock-history-list">
              {history.recentAppearances.map((appearance) => (
                <article className="stock-history-row" key={`${appearance.scanId}-${appearance.rank}`}>
                  <div>
                    <strong>#{appearance.rank} - {formatDateTime(appearance.scanTime)}</strong>
                    <span>{appearance.command}</span>
                  </div>
                  <StatusPill label={appearance.action} tone={actionTone(appearance.action)} />
                  <span>{appearance.confidence}%</span>
                  <span>{appearance.qaStatus}</span>
                  <p>{appearance.reason}</p>
                </article>
              ))}
            </div>
          </>
        ) : (
          <div className="empty-state">
            <h2>No historical appearances yet</h2>
            <p>This stock will build history after it appears in saved scan results.</p>
          </div>
        )}
      </section>

      <article className="analysis-card candidate-card stock-section-card">
        <div>
          <h3>Candidate Discovery</h3>
          <StatusPill label={sourceLabel(item.sourceStatus)} tone={sourceTone(item.sourceStatus)} />
        </div>
        <div className="tag-row">
          {item.candidateSources.map((source) => (
            <span key={source}>{source}</span>
          ))}
        </div>
        <ul>
          {item.candidateReasons.map((reason) => (
            <li key={reason}>{reason}</li>
          ))}
        </ul>
      </article>

      <section className="source-section">
        <div className="section-title">
          <h2>Source intelligence</h2>
          <span>{sourceLabel(item.sourceStatus)}</span>
        </div>
        <div className="source-grid">
          <SourcePanel
            title="Research sources"
            status={research?.sourceStatus ?? 'unavailable'}
            freshness={research?.freshness ?? 'unavailable'}
            summary={research?.summary ?? 'Research source contract is loading.'}
            items={research?.items ?? []}
          />
          <SourcePanel
            title="News sources"
            status={news?.sourceStatus ?? 'unavailable'}
            freshness={news?.freshness ?? 'unavailable'}
            summary={news?.summary ?? 'News source contract is loading.'}
            items={news?.items ?? []}
          />
        </div>
      </section>

      <div className="section-title">
        <h2>Agent analysis</h2>
        <span>{item.agentSummaries.length} agents</span>
      </div>
      <div className="analysis-grid">
        {item.agentSummaries.map((agent) => (
          <AgentAnalysisCard agent={agent} key={agent.agentName} />
        ))}
      </div>
    </section>
  );
}

function CandleChartPanel({ candles, opportunity }: { candles: StockCandlesResponse | null; opportunity: StockOpportunity }) {
  return (
    <section className="candle-chart-section">
      <div className="section-title">
        <h2>Intraday candles</h2>
        <span>{candles ? `${candles.interval} - ${sourceLabel(candles.sourceStatus)}` : 'loading'}</span>
      </div>
      {candles?.candles.length ? (
        <article className="candle-chart-card">
          <div className="candle-chart-meta">
            <div>
              <p className="eyebrow">{candles.sourceStatus === 'live' ? 'Zerodha Historical Candles' : 'Test Candle Contract'}</p>
              <strong>{candles.symbol}</strong>
              <span>Last updated {formatDateTime(candles.lastUpdated)}</span>
            </div>
            <StatusPill label={sourceLabel(candles.sourceStatus)} tone={sourceTone(candles.sourceStatus)} />
          </div>
          <MiniCandleChart candles={candles.candles} opportunity={opportunity} />
          <p>{candles.sourceStatus === 'live' ? 'Chart uses live Zerodha historical OHLCV candles.' : 'Chart uses test OHLCV candles and should not be used for live trading.'}</p>
        </article>
      ) : (
        <div className="empty-state">
          <h2>No candle data loaded</h2>
          <p>Live Zerodha candles are unavailable for this symbol and interval.</p>
        </div>
      )}
    </section>
  );
}

function MiniCandleChart({ candles, opportunity }: { candles: StockCandle[]; opportunity: StockOpportunity }) {
  const width = 900;
  const height = 280;
  const padding = 28;
  const prices = candles.flatMap((candle) => [candle.high, candle.low, opportunity.entryPrice, opportunity.target1, opportunity.stopLoss]);
  const min = Math.min(...prices);
  const max = Math.max(...prices);
  const spread = max - min || 1;
  const candleSlot = (width - padding * 2) / candles.length;
  const candleWidth = Math.max(4, Math.min(12, candleSlot * 0.5));
  const yFor = (price: number) => padding + ((max - price) / spread) * (height - padding * 2);
  const levelLines = [
    { label: 'Target 1', value: opportunity.target1, className: 'target' },
    { label: 'Entry', value: opportunity.entryPrice, className: 'entry' },
    { label: 'Stop', value: opportunity.stopLoss, className: 'stop' },
  ];

  return (
    <div className="candle-chart-wrap">
      <svg className="candle-chart" viewBox={`0 0 ${width} ${height}`} role="img" aria-label="Intraday candle chart">
        <line className="chart-axis" x1={padding} x2={width - padding} y1={height - padding} y2={height - padding} />
        {levelLines.map((line) => {
          const y = yFor(line.value);
          return (
            <g key={line.label}>
              <line className={`level-line ${line.className}`} x1={padding} x2={width - padding} y1={y} y2={y} />
              <text className="level-label" x={width - padding + 6} y={y + 4}>{line.label}</text>
            </g>
          );
        })}
        {candles.map((candle, index) => {
          const x = padding + candleSlot * index + candleSlot / 2;
          const openY = yFor(candle.open);
          const closeY = yFor(candle.close);
          const highY = yFor(candle.high);
          const lowY = yFor(candle.low);
          const isUp = candle.close >= candle.open;
          const bodyY = Math.min(openY, closeY);
          const bodyHeight = Math.max(2, Math.abs(closeY - openY));
          return (
            <g key={candle.time}>
              <line className={isUp ? 'wick up' : 'wick down'} x1={x} x2={x} y1={highY} y2={lowY} />
              <rect
                className={isUp ? 'candle-body up' : 'candle-body down'}
                x={x - candleWidth / 2}
                y={bodyY}
                width={candleWidth}
                height={bodyHeight}
                rx="2"
              />
            </g>
          );
        })}
      </svg>
    </div>
  );
}

function SourcePanel({
  title,
  status,
  freshness,
  summary,
  items,
}: {
  title: string;
  status: string;
  freshness: string;
  summary: string;
  items: SourceItem[];
}) {
  const officialItems = items.filter((item) => item.sourceStatus.toLowerCase() === 'official-ingested');
  const otherItems = items.filter((item) => item.sourceStatus.toLowerCase() !== 'official-ingested');

  return (
    <article className={`source-panel ${officialItems.length ? 'source-panel-official' : ''}`}>
      <div className="source-panel-header">
        <div>
          <h3>{title}</h3>
          <span>{freshness}</span>
        </div>
        <StatusPill label={sourceLabel(status)} tone={sourceTone(status)} />
      </div>
      <p>{summary}</p>

      {officialItems.length ? (
        <div className="official-evidence-box">
          <div className="official-evidence-heading">
            <strong>Official ingested evidence</strong>
            <StatusPill label={`${officialItems.length} items`} tone="buy" />
          </div>
          {officialItems.map((source) => (
            <SourceRow item={source} key={`official-${source.sourceName}-${source.title}`} featured />
          ))}
        </div>
      ) : null}

      <div className="source-list">
        {otherItems.length ? (
          otherItems.map((source) => <SourceRow item={source} key={`${source.sourceName}-${source.title}`} />)
        ) : officialItems.length ? (
          <span>All loaded source items are official-ingested evidence.</span>
        ) : (
          <span>No source items loaded yet.</span>
        )}
      </div>
    </article>
  );
}

function SourceRow({ item, featured = false }: { item: SourceItem; featured?: boolean }) {
  const hasUrl = item.sourceUrl && item.sourceUrl.trim().length > 0;

  return (
    <article className={`source-row ${featured ? 'source-row-featured' : ''}`}>
      <div>
        <strong>{item.title}</strong>
        <span>{item.sourceName} - {formatDateTime(item.publishedAt)}</span>
      </div>
      <p>{item.summary}</p>
      <div className="source-row-footer">
        <StatusPill label={sourceLabel(item.sourceStatus)} tone={sourceTone(item.sourceStatus)} />
        <span>{item.freshness}</span>
        {hasUrl ? (
          <a href={item.sourceUrl} target="_blank" rel="noreferrer">Source</a>
        ) : (
          <span>No source link</span>
        )}
      </div>
    </article>
  );
}

function PriceLevels({ item }: { item: StockOpportunity }) {
  const levels = [
    { label: 'Stop-loss', value: item.stopLoss, className: 'danger' },
    { label: 'Entry', value: item.entryPrice, className: 'entry' },
    { label: 'Current', value: item.currentPrice, className: 'current' },
    { label: 'Target 1', value: item.target1, className: 'target' },
    { label: 'Target 2', value: item.target2, className: 'target' },
  ].sort((a, b) => a.value - b.value);
  const min = Math.min(...levels.map((level) => level.value));
  const max = Math.max(...levels.map((level) => level.value));
  const spread = max - min || 1;

  return (
    <article className="price-level-card">
      <div>
        <p className="eyebrow">Price Levels</p>
        <h2>Intraday plan</h2>
      </div>
      <div className="price-rail" aria-label="Price level visual">
        {levels.map((level) => (
          <div
            className={`price-marker ${level.className}`}
            key={level.label}
            style={{ left: `${((level.value - min) / spread) * 100}%` }}
          >
            <span>{level.label}</span>
            <strong>Rs {level.value}</strong>
          </div>
        ))}
      </div>
      <p>Visual uses saved scan levels. Live Zerodha scans use candle-derived indicators for the final analysis.</p>
    </article>
  );
}

function AgentAnalysisCard({ agent }: { agent: AgentSummary }) {
  const Icon = agentIcon(agent.agentName);
  return (
    <article className="analysis-card agent-analysis-card">
      <div className="agent-card-heading">
        <div>
          <Icon size={18} />
          <h3>{agent.agentName}</h3>
        </div>
        <StatusPill label={sourceLabel(agent.sourceStatus)} tone={sourceTone(agent.sourceStatus)} />
      </div>
      <strong>{agent.signal} - {agent.score}/10</strong>
      <p>{agent.summary}</p>
      <DetailList title="Evidence" items={agent.evidence} />
      <AgentSourceSnapshot items={agent.sourceItems ?? []} />
      <DetailList title="Warnings" items={agent.warnings} />
    </article>
  );
}

function AgentSourceSnapshot({ items }: { items: SourceItem[] }) {
  if (!items.length) {
    return null;
  }
  return (
    <div className="detail-list source-evidence-list">
      <span>Source Snapshot</span>
      <ul>
        {items.slice(0, 4).map((item) => (
          <li key={`${item.sourceName}-${item.title}`}>
            <a href={item.sourceUrl} target="_blank" rel="noreferrer">{item.title}</a>
            <small>{item.sourceName} - {sourceLabel(item.sourceStatus)} - {item.freshness}</small>
          </li>
        ))}
      </ul>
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
