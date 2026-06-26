import { sourceLabel } from '../sourceLabels';
import type { PillTone, StockOpportunity } from '../types';
import { StatusPill } from './StatusPill';

export function DecisionConfidencePanel({ opportunity }: { opportunity: StockOpportunity }) {
  const confidenceAgent = opportunity.agentSummaries.find((agent) => agent.agentName === 'Confidence Engine');
  const qaAgent = opportunity.agentSummaries.find((agent) => agent.agentName === 'QA / Validation Agent');
  const contributionItems = confidenceAgent?.evidence.filter((item) => item.toLowerCase().includes('contribution:')) ?? [];
  const confidenceEvidence = confidenceAgent?.evidence.filter((item) => !item.toLowerCase().includes('contribution:')) ?? [];
  const unavailableAgents = opportunity.agentSummaries.filter((agent) => agent.sourceStatus.toLowerCase() === 'unavailable');
  const confidenceBand = confidenceAgent?.signal ?? confidenceBandFromScore(opportunity.confidence);

  return (
    <section className="modal-section confidence-panel">
      <div className="confidence-panel-header">
        <div>
          <h3>Decision Confidence</h3>
          <p>{confidenceAgent?.summary ?? 'Confidence Engine output is not available for this opportunity.'}</p>
        </div>
        <StatusPill label={confidenceBand} tone={confidenceTone(confidenceBand)} />
      </div>
      <div className="confidence-summary-grid">
        <ConfidenceMetric label="Final Score" value={`${opportunity.confidence}/100`} />
        <ConfidenceMetric label="QA Result" value={qaAgent?.signal ?? opportunity.qaStatus} />
        <ConfidenceMetric label="Agent Score" value={confidenceAgent ? `${confidenceAgent.score}/10` : 'N/A'} />
        <ConfidenceMetric label="Source Gaps" value={`${unavailableAgents.length}`} />
      </div>
      {confidenceEvidence.length ? <ConfidenceDetailList title="Confidence Evidence" items={confidenceEvidence} /> : null}
      {contributionItems.length ? <ContributionGrid items={contributionItems} /> : null}
      {unavailableAgents.length ? (
        <ConfidenceDetailList
          title="Missing Data / No Uplift"
          items={unavailableAgents.map((agent) => `${agent.agentName}: ${sourceLabel(agent.sourceStatus)}`)}
        />
      ) : null}
      {confidenceAgent?.warnings.length ? <ConfidenceDetailList title="Confidence Warnings" items={confidenceAgent.warnings} /> : null}
    </section>
  );
}

function ConfidenceMetric({ label, value }: { label: string; value: string }) {
  return (
    <div className="detail-metric">
      <span>{label}</span>
      <strong>{value}</strong>
    </div>
  );
}

function ConfidenceDetailList({ title, items }: { title: string; items: string[] }) {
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

function ContributionGrid({ items }: { items: string[] }) {
  return (
    <div className="contribution-grid">
      {items.map((item) => {
        const [agentName, contribution = ''] = item.split(' contribution: ');
        return (
          <div className="contribution-item" key={item}>
            <span>{agentName}</span>
            <strong>{contribution}</strong>
          </div>
        );
      })}
    </div>
  );
}

function confidenceBandFromScore(score: number) {
  if (score >= 85) {
    return 'Very High';
  }
  if (score >= 75) {
    return 'High';
  }
  if (score >= 60) {
    return 'Medium';
  }
  if (score >= 45) {
    return 'Low';
  }
  return 'Avoid';
}

function confidenceTone(band: string): PillTone {
  const normalized = band.toLowerCase();
  if (normalized.includes('very') || normalized === 'high') {
    return 'buy';
  }
  if (normalized === 'medium') {
    return 'watch';
  }
  if (normalized === 'avoid') {
    return 'avoid';
  }
  return 'neutral';
}
