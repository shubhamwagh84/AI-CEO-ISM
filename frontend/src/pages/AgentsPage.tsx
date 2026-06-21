import { RefreshCw, ShieldCheck } from 'lucide-react';
import { useEffect, useMemo, useState } from 'react';
import { api } from '../api';
import { MetricCard } from '../components/MetricCard';
import { StatusPill } from '../components/StatusPill';
import { sourceLabel, sourceTone } from '../sourceLabels';
import type { AgentMonitorItem, PillTone, ScanVerification } from '../types';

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
          <p className="eyebrow">Agent Monitor</p>
          <h1>Intraday agent health</h1>
          <p className="page-subtitle">Latest stored output from the CEO and intraday analysis agents.</p>
        </div>
        <button className="secondary-button" onClick={() => loadAgents(true)} disabled={refreshing}>
          <RefreshCw size={18} />
          {refreshing ? 'Refreshing' : 'Refresh'}
        </button>
      </div>

      {error ? <div className="inline-error">{error}</div> : null}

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
