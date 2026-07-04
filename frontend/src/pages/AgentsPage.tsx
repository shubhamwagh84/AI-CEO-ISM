import { Activity, Bot, CheckCircle2, Database, Eye, GitMerge, RefreshCw, ShieldCheck, SlidersHorizontal } from 'lucide-react';
import { useEffect, useMemo, useState } from 'react';
import { api } from '../api';
import { MetricCard } from '../components/MetricCard';
import { StatusPill } from '../components/StatusPill';
import { sourceLabel, sourceTone } from '../sourceLabels';
import type { AgentMonitorItem, PillTone, ScanVerification } from '../types';

const universeSources = [
  'Nifty stocks',
  'Bulk deal stocks',
  'Block deal stocks',
  'F&O stocks',
  'Top Gainers',
  'Top Losers',
  'Volume Shockers',
  'Top By Volume',
  'Manual symbols',
];

const activeAgents = [
  {
    name: 'Market Context Agent',
    status: 'Active',
    role: 'Reads market bias, risk environment, preferred side, breadth, and sector direction before stock-level scoring.',
    output: 'Market bias and preferred trade side',
  },
  {
    name: 'Technical Analysis Agent',
    status: 'Active',
    role: 'Checks VWAP, EMA9, EMA20, RSI, gap, intraday range, price move, and extension from VWAP.',
    output: 'BUY, SELL, watch, mixed, or overextended setup',
  },
  {
    name: 'Volume & Liquidity Agent',
    status: 'Active',
    role: 'Validates tradable volume, relative volume, liquidity strength, and abnormal participation.',
    output: 'Volume strength and liquidity warning',
  },
  {
    name: 'Risk Management Agent',
    status: 'Active',
    role: 'Checks intraday range and volatility so wide or risky stocks are downgraded before final ranking.',
    output: 'Risk score and caution flags',
  },
  {
    name: 'Sector Rotation Agent',
    status: 'Active',
    role: 'Compares the stock sector with leading and lagging sectors to detect tailwind or headwind.',
    output: 'Sector tailwind, neutral, or conflict',
  },
  {
    name: 'Catalyst Agent',
    status: 'Active',
    role: 'Looks for movement reasons from candidate sources, news RSS when enabled, unusual activity, and live behavior.',
    output: 'Bullish, bearish, conflicting, or no catalyst',
  },
  {
    name: 'Institutional Flow Agent',
    status: 'Active',
    role: 'Uses latest saved FII/DII market flow, bulk/block evidence, and live Zerodha futures OI/build-up when available to check whether big-money pressure supports the setup.',
    output: 'Bullish flow, bearish flow, institutional watch, or skipped when not applicable',
  },
  {
    name: 'Options Data Agent',
    status: 'Active',
    role: 'Builds a live Zerodha mini option chain around current price, then calculates PCR, max pain, writing strikes, support, and resistance when F&O data is available.',
    output: 'Bullish options support, bearish options resistance, neutral, unavailable, or not F&O',
  },
  {
    name: 'QA / Validation Agent',
    status: 'Guardrail',
    role: 'Runs after other agents and can approve, downgrade to watch, or reject setups using rule checks and optional AI validation.',
    output: 'Approved, needs watch, or rejected',
  },
  {
    name: 'Confidence Engine',
    status: 'Scoring',
    role: 'Blends weighted agent scores with the deterministic decision, then applies QA caps and data quality penalties.',
    output: 'Final confidence score and band',
  },
];

const reservedAgents = [
  {
    name: 'Social Sentiment Agent',
    status: 'Inactive',
    detail: 'Code exists, but it is not currently wired into the normal Spring agent pipeline.',
  },
  {
    name: 'Liquidity Filter Agent',
    status: 'Legacy',
    detail: 'Older filter-style logic. The active Volume & Liquidity Agent now covers this responsibility.',
  },
  {
    name: 'Volume Shock Agent',
    status: 'Legacy',
    detail: 'Older volume-shock-only logic. The active Volume & Liquidity Agent now handles volume shock context.',
  },
];

const pipelineSteps = [
  'User selects stock sources on Dashboard.',
  'Backend merges sources and maps symbols to Zerodha instruments.',
  'Dynamic universe selects the best candidates for deeper analysis.',
  'Live snapshot, decision service, and specialist agents analyze each stock.',
  'QA validates the setup, then Confidence Engine calculates the final score.',
  'Dashboard, Opportunities, Stock Detail, and Positions show the saved agent output.',
];

function formatDateTime(value?: string | null) {
  if (!value) {
    return 'No scan yet';
  }
  return new Intl.DateTimeFormat('en-IN', {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(new Date(value));
}

function statusTone(status: string): PillTone {
  return status.toLowerCase() === 'working' ? 'buy' : 'neutral';
}

export function AgentsPage() {
  const [agents, setAgents] = useState<AgentMonitorItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState('');
  const [verification, setVerification] = useState<ScanVerification | null>(null);

  async function loadAgents(isRefresh = false) {
    isRefresh ? setRefreshing(true) : setLoading(true);
    setError('');
    try {
      const [agentSummary, latestVerification] = await Promise.all([
        api.agentSummary(),
        api.scanVerificationLatest(),
      ]);
      setAgents(agentSummary);
      setVerification(latestVerification);
    } catch {
      setError('Unable to load agent monitor. Please run a scan and try again.');
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }

  useEffect(() => {
    loadAgents();
  }, []);

  const totals = useMemo(() => {
    const working = agents.filter((agent) => agent.status.toLowerCase() === 'working').length;
    const testData = agents.filter((agent) => agent.sourceStatus.toLowerCase() === 'test-data').length;
    const live = agents.filter((agent) => agent.sourceStatus.toLowerCase() === 'live').length;
    const warnings = agents.reduce((sum, agent) => sum + agent.warningCount, 0);
    const outputs = agents.reduce((sum, agent) => sum + agent.totalOutputs, 0);
    return { working, testData, live, warnings, outputs };
  }, [agents]);

  return (
    <section className="page">
      <div className="page-header">
        <div>
          <p className="eyebrow">Agent System</p>
          <h1>Intraday agent architecture</h1>
          <p className="page-subtitle">How stock sources, specialist agents, QA, and confidence scoring work together.</p>
        </div>
        <button className="secondary-button" onClick={() => loadAgents(true)} disabled={refreshing}>
          <RefreshCw size={18} />
          {refreshing ? 'Refreshing' : 'Refresh'}
        </button>
      </div>

      {error ? <div className="inline-error">{error}</div> : null}

      <div className="agent-architecture-grid">
        <article className="agent-architecture-panel agent-flow-panel">
          <div className="agent-panel-title">
            <GitMerge size={20} />
            <div>
              <h2>End-to-end flow</h2>
              <span>Source selection to final recommendation</span>
            </div>
          </div>
          <ol className="agent-flow-list">
            {pipelineSteps.map((step) => (
              <li key={step}>{step}</li>
            ))}
          </ol>
        </article>

        <article className="agent-architecture-panel">
          <div className="agent-panel-title">
            <Database size={20} />
            <div>
              <h2>Universe sources</h2>
              <span>These feed Dashboard scan before agents analyze stocks</span>
            </div>
          </div>
          <div className="agent-source-chip-grid">
            {universeSources.map((source) => (
              <span key={source}>{source}</span>
            ))}
          </div>
        </article>
      </div>

      <div className="section-title">
        <h2>Active analysis pipeline</h2>
        <span>{activeAgents.length} visible outputs</span>
      </div>
      <div className="agent-playbook-grid">
        {activeAgents.map((agent) => (
          <article className="agent-playbook-card" key={agent.name}>
            <div className="agent-playbook-heading">
              <div className="agent-playbook-icon">
                {agent.status === 'Guardrail' ? <ShieldCheck size={18} /> : agent.status === 'Scoring' ? <SlidersHorizontal size={18} /> : agent.status === 'Context' ? <Eye size={18} /> : <Bot size={18} />}
              </div>
              <div>
                <h3>{agent.name}</h3>
                <StatusPill label={agent.status} tone={agent.status === 'Active' ? 'buy' : agent.status === 'Guardrail' ? 'watch' : 'neutral'} />
              </div>
            </div>
            <p>{agent.role}</p>
            <span className="agent-output-line">
              <CheckCircle2 size={15} />
              {agent.output}
            </span>
          </article>
        ))}
      </div>

      <div className="agent-support-grid">
        <article className="agent-architecture-panel">
          <div className="agent-panel-title">
            <Activity size={20} />
            <div>
              <h2>Reserved or legacy agents</h2>
              <span>Present in code, but not part of the normal active scan path</span>
            </div>
          </div>
          <div className="agent-reserved-list">
            {reservedAgents.map((agent) => (
              <div key={agent.name}>
                <strong>{agent.name}</strong>
                <StatusPill label={agent.status} tone={agent.status === 'Conditional' ? 'watch' : 'neutral'} />
                <span>{agent.detail}</span>
              </div>
            ))}
          </div>
        </article>

        <article className="agent-architecture-panel">
          <div className="agent-panel-title">
            <ShieldCheck size={20} />
            <div>
              <h2>Position review agents</h2>
              <span>Used after a trade is opened</span>
            </div>
          </div>
          <p className="agent-architecture-copy">
            Open positions are reviewed with Market Context, Volume & Liquidity, Technical Analysis, and Risk Management agents. Their job is to watch live price behavior and suggest whether the position still looks healthy.
          </p>
        </article>
      </div>

      {verification ? (
        <article className="verification-panel">
          <div className="verification-heading">
            <ShieldCheck size={20} />
            <div>
              <strong>Latest scan verification</strong>
              <span>{verification.scanId ?? 'No scan yet'} / {formatDateTime(verification.checkedAt)}</span>
            </div>
            <StatusPill label={verification.status} tone={verification.status === 'passed' ? 'buy' : verification.status === 'empty' ? 'neutral' : 'watch'} />
          </div>
          <div className="provider-status-grid">
            <span>{verification.resultCount} results</span>
            <span>{verification.orchestrationStepCount} CEO steps</span>
            <span>{verification.aiRunCount} AI audit rows</span>
          </div>
          <div className="verification-lists">
            {verification.checks.length ? (
              <ul>
                {verification.checks.map((item) => (
                  <li key={item}>{item}</li>
                ))}
              </ul>
            ) : null}
            {verification.warnings.length ? (
              <ul className="warning-list">
                {verification.warnings.map((item) => (
                  <li key={item}>{item}</li>
                ))}
              </ul>
            ) : null}
          </div>
        </article>
      ) : null}

      <div className="metrics-grid">
        <MetricCard label="Agents Working" value={`${totals.working}/${agents.length || 9}`} detail="Based on saved scan output" />
        <MetricCard label="Live Sources" value={`${totals.live}`} detail={totals.testData ? `${totals.testData} test-data source rows` : 'Zerodha rows where available'} />
        <MetricCard label="Stored Outputs" value={`${totals.outputs}`} detail="Agent rows and CEO decisions" />
        <MetricCard label="Warnings" value={`${totals.warnings}`} detail="Caution flags from agents" />
      </div>

      {loading ? (
        <div className="empty-state">
          <h2>Loading agents</h2>
          <p>Checking the latest saved agent outputs.</p>
        </div>
      ) : (
        <>
          <div className="agent-monitor-grid">
            {agents.map((agent) => (
              <article className="agent-monitor-card" key={agent.agentName}>
                <div className="agent-card-header">
                  <div>
                    <h2>{agent.agentName}</h2>
                    <span>{formatDateTime(agent.latestRunTime)}</span>
                  </div>
                  <div className="agent-card-status">
                    <StatusPill label={agent.status} tone={statusTone(agent.status)} />
                    <StatusPill label={sourceLabel(agent.sourceStatus)} tone={sourceTone(agent.sourceStatus)} />
                  </div>
                </div>
                <p>{agent.latestSummary}</p>
                <div className="agent-card-metrics">
                  <span>Signal: {agent.latestSignal}</span>
                  <span>Avg score: {agent.averageScore}</span>
                  <span>Stocks: {agent.relatedStockCount}</span>
                  <span>Warnings: {agent.warningCount}</span>
                </div>
              </article>
            ))}
          </div>

          <div className="section-title agent-table-title">
            <h2>Agent output summary</h2>
            <span>{agents.length} agents</span>
          </div>
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Agent</th>
                  <th>Status</th>
                  <th>Source</th>
                  <th>Latest Signal</th>
                  <th>Avg Score</th>
                  <th>Stocks</th>
                  <th>Outputs</th>
                  <th>Latest Run</th>
                </tr>
              </thead>
              <tbody>
                {agents.map((agent) => (
                  <tr key={agent.agentName}>
                    <td>
                      <strong>{agent.agentName}</strong>
                    </td>
                    <td>
                      <StatusPill label={agent.status} tone={statusTone(agent.status)} />
                    </td>
                    <td>
                      <StatusPill label={sourceLabel(agent.sourceStatus)} tone={sourceTone(agent.sourceStatus)} />
                    </td>
                    <td>{agent.latestSignal}</td>
                    <td>{agent.averageScore}</td>
                    <td>{agent.relatedStockCount}</td>
                    <td>{agent.totalOutputs}</td>
                    <td>{formatDateTime(agent.latestRunTime)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </>
      )}
    </section>
  );
}
