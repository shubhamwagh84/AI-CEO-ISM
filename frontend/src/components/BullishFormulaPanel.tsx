import type { BullishProbabilityBreakdown, OpenPositionItem, PillTone } from '../types';
import { StatusPill } from './StatusPill';

export function BullishFormulaPanel({ position }: { position: OpenPositionItem }) {
  const data = position.bullishProbability;
  if (!data) {
    return (
      <section className="modal-section confidence-panel">
        <h3>Bullish Probability Formula</h3>
        <p>Awaiting the first live review to compute this score.</p>
      </section>
    );
  }

  return (
    <section className="modal-section confidence-panel">
      <div className="confidence-panel-header">
        <div>
          <h3>Bullish Probability Formula</h3>
          <p>{trendSummary(data)}</p>
        </div>
        <StatusPill label={data.band} tone={bullishTone(data.band)} />
      </div>
      <div className="confidence-summary-grid">
        <FormulaMetric label="Total Score" value={`${data.totalScore}/100`} />
        <FormulaMetric label="Trend" value={`${data.trendScore}/40`} />
        <FormulaMetric label="Momentum" value={`${data.momentumScore}/25`} />
        <FormulaMetric label="Strength" value={`${data.strengthScore}/20`} />
        <FormulaMetric label="Gap" value={`${data.gapScore}/15`} />
      </div>
      <FormulaDetailList title="Trend Notes" items={data.trendNotes} />
      <FormulaDetailList title="Momentum Notes" items={data.momentumNotes} />
      <FormulaDetailList title="Strength Notes" items={data.strengthNotes} />
      <FormulaDetailList title="Gap Notes" items={data.gapNotes} />
      <FormulaDetailList title="Since Last Check" items={data.dynamicNotes} />
    </section>
  );
}

function FormulaMetric({ label, value }: { label: string; value: string }) {
  return (
    <div className="detail-metric">
      <span>{label}</span>
      <strong>{value}</strong>
    </div>
  );
}

function FormulaDetailList({ title, items }: { title: string; items: string[] }) {
  if (!items.length) {
    return null;
  }
  return (
    <div className="detail-list">
      <span>{title}</span>
      <ul>
        {items.map((item, index) => (
          <li key={`${index}-${item}`}>{item}</li>
        ))}
      </ul>
    </div>
  );
}

function trendSummary(data: BullishProbabilityBreakdown) {
  if (data.previousScore === null) {
    return 'First check - no history yet to compare.';
  }
  if (data.scoreTrend === 'Improving') {
    return `Score improved from ${data.previousScore} to ${data.totalScore} since the last check.`;
  }
  if (data.scoreTrend === 'Declining') {
    return `Score declined from ${data.previousScore} to ${data.totalScore} since the last check.`;
  }
  return `Holding steady at ${data.totalScore} (previously ${data.previousScore}).`;
}

function bullishTone(band: string): PillTone {
  const normalized = band.toLowerCase();
  if (normalized.includes('very strong') || normalized.includes('strong')) {
    return 'buy';
  }
  if (normalized.includes('moderate')) {
    return 'watch';
  }
  if (normalized.includes('weak')) {
    return 'avoid';
  }
  return 'neutral';
}
