import { StatusPill } from './StatusPill';
import { sourceLabel, sourceTone } from '../sourceLabels';
import type { CandidateDiscoveryAudit } from '../types';

export function DiscoveryAuditPanel({ audits }: { audits: CandidateDiscoveryAudit[] }) {
  const sourceAudits = audits.filter((audit) => audit.sourceType === 'news' || audit.sourceType === 'research');
  if (!sourceAudits.length) {
    return null;
  }
  return (
    <section className="discovery-audit-panel" aria-label="Source discovery audit">
      <div className="section-title">
        <h2>Source discovery audit</h2>
        <span>{sourceAudits.reduce((sum, audit) => sum + audit.promotedCount, 0)} promoted</span>
      </div>
      <div className="discovery-audit-grid">
        {sourceAudits.map((audit) => (
          <article className="discovery-audit-card" key={audit.collectorName}>
            <div>
              <strong>{audit.collectorName}</strong>
              <StatusPill label={sourceLabel(audit.sourceStatus)} tone={sourceTone(audit.sourceStatus)} />
            </div>
            <p>{audit.message}</p>
            <div className="discovery-audit-metrics">
              <span>{audit.stocksChecked}/{audit.stocksAvailable} checked</span>
              <span>{audit.promotedCount} promoted</span>
              <span>{audit.capped ? 'Capped' : 'Full scan'}</span>
            </div>
          </article>
        ))}
      </div>
    </section>
  );
}
