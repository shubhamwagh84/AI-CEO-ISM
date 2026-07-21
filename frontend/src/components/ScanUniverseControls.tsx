import { Search } from 'lucide-react';
import type { ScanUniverseFilters } from '../types';

export function ScanUniverseControls({
  filters,
  onChange,
  loading,
  onSearch,
  searchLabel = 'Search',
  showTopResults = true,
  showOiStocks = false,
}: {
  filters: ScanUniverseFilters;
  onChange: (patch: Partial<ScanUniverseFilters>) => void;
  loading: boolean;
  onSearch: () => void;
  searchLabel?: string;
  showTopResults?: boolean;
  showOiStocks?: boolean;
}) {
  const customScan = filters.customSymbols.trim().length > 0;

  return (
    <>
      <div className={`scan-control-grid ${showTopResults ? '' : 'no-top-results'}`}>
        <label>
          <span>Nifty universe</span>
          <select
            value={filters.universeLimit}
            onChange={(event) => onChange({ universeLimit: Number(event.target.value) })}
            disabled={customScan || loading}
          >
            <option value={50}>Nifty 50</option>
            <option value={100}>Nifty 100</option>
            <option value={200}>Nifty 200</option>
            <option value={500}>Nifty 500</option>
          </select>
        </label>
        {showTopResults ? (
          <label>
            <span>Top results</span>
            <input
              type="number"
              min="1"
              max="500"
              step="1"
              value={filters.topLimit}
              onChange={(event) => onChange({ topLimit: Math.max(1, Number(event.target.value) || 1) })}
            />
          </label>
        ) : null}
        <label className="scan-symbol-control">
          <span>Custom symbols</span>
          <input
            value={filters.customSymbols}
            onChange={(event) => onChange({ customSymbols: event.target.value })}
            placeholder="RELIANCE,TCS,INFY"
          />
        </label>
        <button className="primary-button scan-search-button" onClick={onSearch} disabled={loading}>
          <Search size={18} />
          {loading ? 'Scanning' : searchLabel}
        </button>
      </div>
      <div className="scan-source-row">
        <label>
          <input
            type="checkbox"
            checked={filters.includeNifty}
            onChange={(event) => onChange({ includeNifty: event.target.checked })}
            disabled={customScan || loading}
          />
          <span>Nifty stocks</span>
        </label>
        <label>
          <input
            type="checkbox"
            checked={filters.includeBulkDeals}
            onChange={(event) => onChange({ includeBulkDeals: event.target.checked })}
            disabled={customScan || loading}
          />
          <span>Bulk deal stocks</span>
        </label>
        <label>
          <input
            type="checkbox"
            checked={filters.includeBlockDeals}
            onChange={(event) => onChange({ includeBlockDeals: event.target.checked })}
            disabled={customScan || loading}
          />
          <span>Block deal stocks</span>
        </label>
        <label>
          <input
            type="checkbox"
            checked={filters.includeFnoStocks}
            onChange={(event) => onChange({ includeFnoStocks: event.target.checked })}
            disabled={customScan || loading}
          />
          <span>F&amp;O stocks</span>
        </label>
        <label>
          <input
            type="checkbox"
            checked={filters.includeTopGainers}
            onChange={(event) => onChange({ includeTopGainers: event.target.checked })}
            disabled={customScan || loading}
          />
          <span>Top gainers</span>
        </label>
        <label>
          <input
            type="checkbox"
            checked={filters.includeTopLosers}
            onChange={(event) => onChange({ includeTopLosers: event.target.checked })}
            disabled={customScan || loading}
          />
          <span>Top losers</span>
        </label>
        <label>
          <input
            type="checkbox"
            checked={filters.includeVolumeShockers}
            onChange={(event) => onChange({ includeVolumeShockers: event.target.checked })}
            disabled={customScan || loading}
          />
          <span>Volume shockers</span>
        </label>
        <label>
          <input
            type="checkbox"
            checked={filters.includeTopVolume}
            onChange={(event) => onChange({ includeTopVolume: event.target.checked })}
            disabled={customScan || loading}
          />
          <span>Top by volume</span>
        </label>
        {showOiStocks ? (
          <label>
            <input
              type="checkbox"
              checked={filters.includeOiStocks}
              onChange={(event) => onChange({ includeOiStocks: event.target.checked })}
              disabled={customScan || loading}
            />
            <span>OI stocks</span>
          </label>
        ) : null}
      </div>
    </>
  );
}
