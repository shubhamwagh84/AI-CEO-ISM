import type { ScanUniverseAudit, ScanUniverseStock } from '../types';

export function ScanUniverseAuditPanel({ audit }: { audit: ScanUniverseAudit }) {
  return (
    <section className="scan-universe-panel">
      <div className="scan-universe-summary">
        <article><strong>{audit.fetchedCount}</strong><span>Loaded from universe</span></article>
        <article><strong>{audit.zerodhaMappedCount}</strong><span>Available in Zerodha</span></article>
        <article><strong>{audit.zerodhaUnavailableCount}</strong><span>Not found in Zerodha</span></article>
        <article><strong>{audit.analyzedCount}</strong><span>Executed by agents</span></article>
        <article><strong>{audit.notSelectedCount}</strong><span>Analyzed not selected</span></article>
        <article><strong>{audit.skippedCount}</strong><span>Skipped in live execution</span></article>
        <article><strong>{audit.rankedCount}</strong><span>Final ranked results</span></article>
      </div>

      <div className="scan-universe-groups">
        <UniverseList title={`Configured universe stocks (${audit.fetchedStocks.length})`} items={audit.fetchedStocks} />
        <UniverseList title={`Available in Zerodha (${audit.zerodhaMappedStocks.length})`} items={audit.zerodhaMappedStocks} />
        <UniverseList title={`Not found in Zerodha (${audit.zerodhaUnavailableStocks.length})`} items={audit.zerodhaUnavailableStocks} />
        <UniverseList title={`Executed by agents (${audit.analyzedStocks.length})`} items={audit.analyzedStocks} />
        <UniverseList title={`Analyzed but not selected (${audit.notSelectedStocks.length})`} items={audit.notSelectedStocks} />
        <UniverseList title={`Skipped during execution (${audit.skippedStocks.length})`} items={audit.skippedStocks} />
        <UniverseList title={`Final ranked stocks (${audit.rankedStocks.length})`} items={audit.rankedStocks} />
      </div>
    </section>
  );
}

function UniverseList({ title, items }: { title: string; items: ScanUniverseStock[] }) {
  return (
    <article className="scan-universe-list">
      <div className="scan-universe-list-title">
        <strong>{title}</strong>
      </div>
      {items.length ? (
        <div className="scan-universe-items">
          {items.map((item, index) => (
            <div className="scan-universe-item" key={`${title}-${item.symbol}-${item.exchangeSymbol}-${index}`}>
              <div>
                <strong>{item.symbol}</strong>
                <span>{item.companyName}</span>
              </div>
              <div>
                {item.direction ? <span>{item.direction}</span> : null}
                {item.changePercent ? <span>{item.changePercent}</span> : null}
                {item.zerodhaSymbol ? <span>Zerodha: {item.exchange}:{item.zerodhaSymbol}</span> : <span>Source: {item.exchange}:{item.exchangeSymbol}</span>}
                <span>{item.detail}</span>
              </div>
            </div>
          ))}
        </div>
      ) : (
        <p className="scan-universe-empty">No stocks in this group.</p>
      )}
    </article>
  );
}
