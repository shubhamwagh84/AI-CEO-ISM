import { AlertTriangle, BarChart3, RefreshCw, ShieldCheck, TrendingDown, TrendingUp } from 'lucide-react';
import { useEffect, useMemo, useState } from 'react';
import { api } from '../api';
import { MetricCard } from '../components/MetricCard';
import { StatusPill } from '../components/StatusPill';
import { sourceLabel, sourceTone } from '../sourceLabels';
import type { MarketContext, PillTone } from '../types';

function formatDateTime(value?: string | null) {
  if (!value) {
    return 'No market update yet';
  }
  return new Intl.DateTimeFormat('en-IN', {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(new Date(value));
}

function biasTone(marketBias: string): PillTone {
  const bias = marketBias.toLowerCase();
  if (bias.includes('bull') || bias.includes('positive')) return 'buy';
  if (bias.includes('bear') || bias.includes('negative')) return 'sell';
  return 'watch';
}

function riskTone(riskEnvironment: string): PillTone {
  const risk = riskEnvironment.toLowerCase();
  if (risk.includes('low')) return 'buy';
  if (risk.includes('high')) return 'sell';
  return 'watch';
}

function signedPercent(value: number) {
  return `${value > 0 ? '+' : ''}${value.toFixed(2)}%`;
}

export function MarketPage() {
  const [context, setContext] = useState<MarketContext | null>(null);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState('');

  async function loadMarket(isRefresh = false) {
    isRefresh ? setRefreshing(true) : setLoading(true);
    setError('');
    try {
      setContext(await api.marketContext());
    } catch {
      setError('Unable to load market context. Please try again.');
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }

  useEffect(() => {
    loadMarket();
  }, []);

  const indexDirection = useMemo(() => {
    if (!context) {
      return 'No market context loaded';
    }
    if (context.niftyChangePercent >= 0 && context.bankNiftyChangePercent >= 0) {
      return 'Both key indices are positive in the current market context.';
    }
    if (context.niftyChangePercent < 0 && context.bankNiftyChangePercent < 0) {
      return 'Both key indices are negative in the current market context.';
    }
    return 'Index trend is mixed in the current market context.';
  }, [context]);

  return (
    <section className="page">
      <div className="page-header">
        <div>
          <p className="eyebrow">Market Context</p>
          <h1>Intraday market read</h1>
          <p className="page-subtitle">Overall market condition used by the scanner before ranking stocks.</p>
        </div>
        <button className="secondary-button" onClick={() => loadMarket(true)} disabled={refreshing}>
          <RefreshCw size={18} />
          {refreshing ? 'Refreshing' : 'Refresh'}
        </button>
      </div>

      {error ? <div className="inline-error">{error}</div> : null}

      {loading ? (
        <div className="empty-state">
          <h2>Loading market context</h2>
          <p>Checking current market bias and risk environment.</p>
        </div>
      ) : context ? (
        <>
          <div className="market-hero-panel">
            <div>
              <p className="eyebrow">Current Read</p>
              <h2>{context.marketBias}</h2>
              <p>{context.breadth}</p>
            </div>
            <div className="market-status-stack">
              <StatusPill label={context.marketBias} tone={biasTone(context.marketBias)} />
              <StatusPill label={`${context.riskEnvironment} risk`} tone={riskTone(context.riskEnvironment)} />
              <StatusPill label={sourceLabel(context.sourceStatus)} tone={sourceTone(context.sourceStatus)} />
            </div>
          </div>

          <div className="metrics-grid">
            <MetricCard label="Preferred Side" value={context.preferredSide} detail="Scanner market posture" />
            <MetricCard label="Nifty" value={signedPercent(context.niftyChangePercent)} detail={sourceLabel(context.sourceStatus)} />
            <MetricCard label="Bank Nifty" value={signedPercent(context.bankNiftyChangePercent)} detail={sourceLabel(context.sourceStatus)} />
            <MetricCard label="India VIX" value={`${context.indiaVix}`} detail="Volatility gauge" />
            <MetricCard label="Adv / Dec" value={`${context.advances} / ${context.declines}`} detail={`${context.unchanged} unchanged`} />
          </div>

          <div className="market-context-grid">
            <article className="market-context-card">
              {context.niftyChangePercent >= 0 ? <TrendingUp size={22} /> : <TrendingDown size={22} />}
              <div>
                <h2>Index Direction</h2>
                <p>{indexDirection}</p>
              </div>
            </article>
            <article className="market-context-card">
              <BarChart3 size={22} />
              <div>
                <h2>Market Breadth</h2>
                <p>{context.breadth}</p>
                <div className="tag-row market-sector-tags">
                  {context.leadingSectors.map((sector) => (
                    <span key={`lead-${sector}`}>{sector}</span>
                  ))}
                </div>
              </div>
            </article>
            <article className="market-context-card">
              <TrendingDown size={22} />
              <div>
                <h2>Lagging Sectors</h2>
                <p>{context.laggingSectors.length ? context.laggingSectors.join(', ') : 'No lagging sector snapshot available yet.'}</p>
              </div>
            </article>
            <article className="market-context-card">
              <ShieldCheck size={22} />
              <div>
                <h2>Risk Environment</h2>
                <p>{context.riskEnvironment} risk environment. Position sizing should follow this risk posture.</p>
              </div>
            </article>
            <article className="market-context-card">
              <AlertTriangle size={22} />
              <div>
                <h2>Source Status</h2>
                <p>{sourceLabel(context.sourceStatus)}. Last updated {formatDateTime(context.lastUpdated)}.</p>
              </div>
            </article>
          </div>
        </>
      ) : (
        <div className="empty-state">
          <h2>No market context</h2>
          <p>Market context is unavailable right now.</p>
        </div>
      )}
    </section>
  );
}
