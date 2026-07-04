import { Clipboard, Database, RefreshCw, Save } from 'lucide-react';
import { useEffect, useMemo, useState } from 'react';
import { api } from '../api';
import { MetricCard } from '../components/MetricCard';
import type { InstitutionalDealType, InstitutionalDealUploadResponse, InstitutionalFlowUploadResponse } from '../types';

function formatDateTime(value?: string | null) {
  if (!value) {
    return 'No upload yet';
  }
  return new Intl.DateTimeFormat('en-IN', {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(new Date(value));
}

function formatCrore(value?: number | null) {
  return new Intl.NumberFormat('en-IN', {
    maximumFractionDigits: 2,
    minimumFractionDigits: 0,
  }).format(value ?? 0);
}

function dealTypeLabel(value: InstitutionalDealType) {
  if (value === 'BULK_DEAL') return 'Bulk Deals';
  if (value === 'BLOCK_DEAL') return 'Block Deals';
  return 'F&O Stocks';
}

function dealJsonPlaceholder(value: InstitutionalDealType) {
  if (value === 'FNO_STOCK') {
    return '{"data":{"UnderlyingList":[{"symbol":"RELIANCE","underlying":"Reliance Industries Limited","serialNumber":1}]}}';
  }
  return '{"data":[{"BD_SYMBOL":"RELIANCE"}]}';
}

export function InstitutionalDealsPage() {
  const [dealType, setDealType] = useState<InstitutionalDealType>('BULK_DEAL');
  const [rawJson, setRawJson] = useState('');
  const [flowRawJson, setFlowRawJson] = useState('');
  const [latest, setLatest] = useState<InstitutionalDealUploadResponse | null>(null);
  const [latestFlow, setLatestFlow] = useState<InstitutionalFlowUploadResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [flowLoading, setFlowLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [flowSaving, setFlowSaving] = useState(false);
  const [error, setError] = useState('');
  const [copied, setCopied] = useState(false);

  useEffect(() => {
    loadLatest(dealType);
  }, [dealType]);

  useEffect(() => {
    loadLatestFlow();
  }, []);

  const symbolRows = useMemo(() => latest?.symbols ?? [], [latest]);

  async function loadLatest(nextDealType = dealType) {
    setLoading(true);
    setError('');
    setCopied(false);
    try {
      setLatest(await api.latestInstitutionalDeals(nextDealType));
    } catch (loadError) {
      setError(loadError instanceof Error ? loadError.message : 'Unable to load latest deal symbols.');
    } finally {
      setLoading(false);
    }
  }

  async function loadLatestFlow() {
    setFlowLoading(true);
    setError('');
    try {
      setLatestFlow(await api.latestInstitutionalFlow());
    } catch (loadError) {
      setError(loadError instanceof Error ? loadError.message : 'Unable to load latest FII/DII flow.');
    } finally {
      setFlowLoading(false);
    }
  }

  async function uploadDeals(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSaving(true);
    setError('');
    setCopied(false);
    try {
      const response = await api.uploadInstitutionalDeals(dealType, rawJson);
      setLatest(response);
      setRawJson('');
    } catch (saveError) {
      setError(saveError instanceof Error ? saveError.message : 'Unable to save deal JSON.');
    } finally {
      setSaving(false);
    }
  }

  async function uploadFlow(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setFlowSaving(true);
    setError('');
    try {
      const response = await api.uploadInstitutionalFlow(flowRawJson);
      setLatestFlow(response);
      setFlowRawJson('');
    } catch (saveError) {
      setError(saveError instanceof Error ? saveError.message : 'Unable to save FII/DII flow JSON.');
    } finally {
      setFlowSaving(false);
    }
  }

  async function copySymbols() {
    if (!latest?.symbolsCsv) {
      return;
    }
    await navigator.clipboard.writeText(latest.symbolsCsv);
    setCopied(true);
    window.setTimeout(() => setCopied(false), 1800);
  }

  return (
    <section className="page">
      <div className="page-header">
        <div>
          <p className="eyebrow">Institutional Flow Input</p>
          <h1>Institutional deals and FII/DII flow</h1>
          <p className="page-subtitle">Paste today's JSON. Each upload replaces the previous saved data for that input.</p>
        </div>
        <button className="secondary-button" onClick={() => { loadLatest(); loadLatestFlow(); }} disabled={loading || flowLoading}>
          <RefreshCw size={18} />
          Refresh
        </button>
      </div>

      {error ? <div className="inline-error"><span>{error}</span></div> : null}

      <div className="metrics-grid">
        <MetricCard label="Input Type" value={dealTypeLabel(dealType)} detail="Manual latest upload" />
        <MetricCard label="Unique Symbols" value={`${latest?.uniqueSymbolCount ?? 0}`} detail={`${latest?.recordCount ?? 0} JSON row(s) checked`} />
        <MetricCard label="Uploaded" value={formatDateTime(latest?.uploadedAt)} detail="Only latest data is stored" />
        <MetricCard label="FII Net" value={`₹${formatCrore(latestFlow?.fiiNetValueCrore)} Cr`} detail="Latest saved flow" />
        <MetricCard label="DII Net" value={`₹${formatCrore(latestFlow?.diiNetValueCrore)} Cr`} detail={`Total ₹${formatCrore(latestFlow?.totalNetValueCrore)} Cr`} />
      </div>

      <section className="deal-upload-grid">
        <form className="deal-upload-panel" onSubmit={uploadFlow}>
          <div className="section-title">
            <div>
              <h2>FII/DII market flow</h2>
              <span>{formatDateTime(latestFlow?.uploadedAt)}</span>
            </div>
          </div>
          <label className="deal-json-field">
            <span>Paste FII/DII JSON</span>
            <textarea
              value={flowRawJson}
              onChange={(event) => setFlowRawJson(event.target.value)}
              placeholder='[{"buyValue":"55273.85","category":"DII","date":"29-Jun-2026","netValue":"2801.45","sellValue":"52472.4"}]'
            />
          </label>
          <button className="primary-button" disabled={flowSaving || !flowRawJson.trim()}>
            <Save size={18} />
            {flowSaving ? 'Saving' : 'Save FII/DII flow'}
          </button>
        </form>

        <article className="deal-symbol-panel">
          <div className="section-title">
            <div>
              <h2>Latest flow used by agent</h2>
              <span>{flowLoading ? 'Loading' : `${latestFlow?.recordCount ?? 0} row(s)`}</span>
            </div>
          </div>
          {latestFlow?.records.length ? (
            <div className="table-wrap compact-table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>Category</th>
                    <th>Date</th>
                    <th>Buy Cr</th>
                    <th>Sell Cr</th>
                    <th>Net Cr</th>
                  </tr>
                </thead>
                <tbody>
                  {latestFlow.records.map((row) => (
                    <tr key={`${row.rowIndex}-${row.category}`}>
                      <td><strong>{row.category}</strong></td>
                      <td>{row.tradeDate ?? '-'}</td>
                      <td>{formatCrore(row.buyValue)}</td>
                      <td>{formatCrore(row.sellValue)}</td>
                      <td>{formatCrore(row.netValue)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          ) : (
            <div className="empty-state compact-empty">
              <Database size={24} />
              <h2>No FII/DII flow stored</h2>
              <p>Upload JSON to feed market-wide institutional flow into the agent.</p>
            </div>
          )}
        </article>
      </section>

      <section className="deal-upload-grid">
        <form className="deal-upload-panel" onSubmit={uploadDeals}>
          <div className="deal-type-row">
            <label>
              <span>Deal type</span>
              <select value={dealType} onChange={(event) => setDealType(event.target.value as InstitutionalDealType)} disabled={saving}>
                <option value="BULK_DEAL">Bulk Deals</option>
                <option value="BLOCK_DEAL">Block Deals</option>
                <option value="FNO_STOCK">F&O Stocks</option>
              </select>
            </label>
          </div>
          <label className="deal-json-field">
            <span>Paste JSON</span>
            <textarea
              value={rawJson}
              onChange={(event) => setRawJson(event.target.value)}
              placeholder={dealJsonPlaceholder(dealType)}
            />
          </label>
          <button className="primary-button" disabled={saving || !rawJson.trim()}>
            <Save size={18} />
            {saving ? 'Saving' : 'Save latest symbols'}
          </button>
        </form>

        <article className="deal-symbol-panel">
          <div className="section-title">
            <div>
              <h2>{dealType === 'FNO_STOCK' ? 'Unique F&O symbol output' : 'Unique BD_SYMBOL output'}</h2>
              <span>{loading ? 'Loading' : `${symbolRows.length} symbol(s)`}</span>
            </div>
            <button className="secondary-button" onClick={copySymbols} disabled={!latest?.symbolsCsv}>
              <Clipboard size={17} />
              {copied ? 'Copied' : 'Copy CSV'}
            </button>
          </div>
          {latest?.symbolsCsv ? (
            <textarea className="symbols-output" value={latest.symbolsCsv} readOnly />
          ) : (
            <div className="empty-state compact-empty">
              <Database size={24} />
              <h2>No symbols stored</h2>
              <p>{dealType === 'FNO_STOCK' ? 'Upload JSON to extract unique data.UnderlyingList symbols.' : 'Upload JSON to extract unique BD_SYMBOL values.'}</p>
            </div>
          )}
          {symbolRows.length ? (
            <div className="deal-symbol-list">
              {symbolRows.map((symbol) => (
                <span key={symbol}>{symbol}</span>
              ))}
            </div>
          ) : null}
        </article>
      </section>
    </section>
  );
}
