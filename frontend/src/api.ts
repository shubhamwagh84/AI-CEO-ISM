import type { AgentMonitorItem, AiAgentRun, AiProviderStatus, AppSetting, InstitutionalDealType, InstitutionalDealUploadResponse, InstitutionalFlowUploadResponse, LiveScanTestResponse, LoginResponse, ManualAnnouncementRequest, MarketContext, MarketDataProviderStatus, MarketMoverCategoryCode, MarketMoverCategoryResult, MarketMoversResponse, NewsSignal, OfficialAnnouncement, OfficialAnnouncementIngestionStatus, OpenPositionItem, OpenPositionRequest, ProductionReadinessStatus, ResearchSignal, ScanHistoryItem, ScanJobStatus, ScanModesResponse, ScanResult, ScanVerification, SignalIngestionRun, SignalSourceConfiguration, StockCandlesResponse, StockHistoryResult, StockHistorySummaryItem, StockOpportunity, StockSearchItem, UserProfile, ZerodhaInstrumentSyncResponse, ZerodhaLoginResponse, ZerodhaQuoteResponse } from './types';

const jsonHeaders = {
  'Content-Type': 'application/json',
};

const TOKEN_KEY = 'ai-ceo-ism-token';
const API_BASE_URL = (import.meta as ImportMeta & { env?: { VITE_API_BASE_URL?: string } }).env?.VITE_API_BASE_URL?.trim() || 'http://127.0.0.1:8090';

export type ScanStartOptions = {
  command?: string;
  limit?: number;
  universeLimit?: number;
  symbols?: string;
  includeNifty?: boolean;
  includeBulkDeals?: boolean;
  includeBlockDeals?: boolean;
  includeFnoStocks?: boolean;
  includeTopGainers?: boolean;
  includeTopLosers?: boolean;
  includeVolumeShockers?: boolean;
  includeTopVolume?: boolean;
};

function apiUrl(path: string) {
  if (path.startsWith('http://') || path.startsWith('https://')) {
    return path;
  }
  return `${API_BASE_URL}${path}`;
}

function authHeaders(): HeadersInit {
  const token = localStorage.getItem(TOKEN_KEY);
  return token ? { Authorization: `Bearer ${token}` } : {};
}

function authJsonHeaders(): HeadersInit {
  return {
    ...jsonHeaders,
    ...authHeaders(),
  };
}

async function getJson<T>(url: string, headers?: HeadersInit): Promise<T> {
  const response = await fetch(apiUrl(url), { headers: headers ?? authHeaders() });
  if (!response.ok) {
    throw new Error(await errorMessage(response));
  }
  return response.json() as Promise<T>;
}

async function postJson<T>(url: string, body: unknown, method = 'POST'): Promise<T> {
  const response = await fetch(apiUrl(url), {
    method,
    headers: authJsonHeaders(),
    body: JSON.stringify(body),
  });
  if (!response.ok) {
    throw new Error(await errorMessage(response));
  }
  return response.json() as Promise<T>;
}

async function errorMessage(response: Response) {
  try {
    const body = await response.json();
    if (body?.message) {
      return String(body.message);
    }
    if (body?.error) {
      return String(body.error);
    }
  } catch {
  }
  return `Request failed: ${response.status}`;
}

export const api = {
  login: (identity: string, passkey: string) =>
    postJson<LoginResponse>('/api/auth/login', { identity, passkey }),
  me: (token: string) =>
    getJson<UserProfile>('/api/auth/me', {
      Authorization: `Bearer ${token}`,
  }),
  marketContext: () => getJson<MarketContext>('/api/market/context'),
  marketMovers: (refresh = false) =>
    getJson<MarketMoversResponse>(`/api/market-movers${refresh ? '?refresh=true' : ''}`),
  marketMoversCategory: (category: MarketMoverCategoryCode) =>
    getJson<MarketMoverCategoryResult>(`/api/market-movers/${encodeURIComponent(category)}`),
  aiProviderStatus: () => getJson<AiProviderStatus>('/api/ai/status'),
  recentAiRuns: (limit = 10) => getJson<AiAgentRun[]>(`/api/ai/runs/recent?limit=${encodeURIComponent(limit)}`),
  aiRunsForScan: (scanId: string) => getJson<AiAgentRun[]>(`/api/ai/runs/scan/${encodeURIComponent(scanId)}`),
  aiRunsForSymbol: (symbol: string) => getJson<AiAgentRun[]>(`/api/ai/runs/symbol/${encodeURIComponent(symbol)}`),
  marketDataProviderStatus: () => getJson<MarketDataProviderStatus>('/api/providers/market-data/status'),
  productionReadiness: () => getJson<ProductionReadinessStatus>('/api/readiness'),
  zerodhaLogin: () => getJson<ZerodhaLoginResponse>('/api/auth/zerodha/login'),
  clearZerodhaSession: () => postJson<MarketDataProviderStatus>('/api/providers/market-data/zerodha/session', {}, 'DELETE'),
  zerodhaQuote: (symbol = 'RELIANCE', exchange = 'NSE') =>
    getJson<ZerodhaQuoteResponse>(`/api/providers/market-data/zerodha/quote?symbol=${encodeURIComponent(symbol)}&exchange=${encodeURIComponent(exchange)}`),
  zerodhaCandles: (symbol = 'RELIANCE', exchange = 'NSE', interval = '5m') =>
    getJson<StockCandlesResponse>(`/api/providers/market-data/zerodha/candles?symbol=${encodeURIComponent(symbol)}&exchange=${encodeURIComponent(exchange)}&interval=${encodeURIComponent(interval)}`),
  zerodhaInstrumentStatus: (exchange = 'NSE') =>
    getJson<ZerodhaInstrumentSyncResponse>(`/api/providers/market-data/zerodha/instruments/status?exchange=${encodeURIComponent(exchange)}`),
  syncZerodhaInstruments: (exchange = 'NSE') =>
    getJson<ZerodhaInstrumentSyncResponse>(`/api/providers/market-data/zerodha/instruments/sync?exchange=${encodeURIComponent(exchange)}`),
  latestScan: () => getJson<ScanResult>('/api/scan/results'),
  scanModes: () => getJson<ScanModesResponse>('/api/scan/modes'),
  scanVerificationLatest: () => getJson<ScanVerification>('/api/scan/verification/latest'),
  runLiveScanTest: (limits: number[]) => postJson<LiveScanTestResponse>('/api/scan/live-test', { limits }),
  scanHistory: () => getJson<ScanHistoryItem[]>('/api/scan/history'),
  scanHistoryResult: (scanId: string) => getJson<ScanResult>(`/api/scan/history/${scanId}`),
  runScan: (commandOrOptions?: string | ScanStartOptions, limit?: number) => {
    const body = typeof commandOrOptions === 'object' && commandOrOptions !== null
      ? commandOrOptions
      : { command: commandOrOptions, limit };
    return postJson<ScanResult>('/api/scan/intraday', body);
  },
  startScanJob: (commandOrOptions?: string | ScanStartOptions, limit?: number) => {
    const body = typeof commandOrOptions === 'object' && commandOrOptions !== null
      ? commandOrOptions
      : { command: commandOrOptions, limit };
    return postJson<ScanJobStatus>('/api/scan/intraday/jobs', body);
  },
  activeScanJob: () => getJson<ScanJobStatus>('/api/scan/jobs/active'),
  scanJobStatus: (jobId: string) => getJson<ScanJobStatus>(`/api/scan/jobs/${jobId}`),
  askCeo: (message: string) =>
    postJson<{ answer: string; result: ScanResult }>('/api/ceo/ask', { message }),
  stockAnalysis: (symbol: string) => getJson<StockOpportunity>(`/api/stocks/${symbol}/analysis`),
  searchStocks: (query: string, limit = 12) =>
    getJson<StockSearchItem[]>(`/api/stocks/search?q=${encodeURIComponent(query)}&limit=${encodeURIComponent(limit)}`),
  stockCandles: (symbol: string, interval = '5m', exchange = 'NSE') =>
    getJson<StockCandlesResponse>(`/api/stocks/${symbol}/candles?exchange=${encodeURIComponent(exchange)}&interval=${encodeURIComponent(interval)}`),
  stockHistory: (symbol: string) => getJson<StockHistoryResult>(`/api/stocks/${symbol}/history`),
  stockHistorySummary: () => getJson<StockHistorySummaryItem[]>('/api/stocks/history/summary'),
  latestInstitutionalDeals: (dealType: InstitutionalDealType) =>
    getJson<InstitutionalDealUploadResponse>(`/api/institutional-deals/latest?dealType=${encodeURIComponent(dealType)}`),
  uploadInstitutionalDeals: (dealType: InstitutionalDealType, rawJson: string) =>
    postJson<InstitutionalDealUploadResponse>('/api/institutional-deals/latest', { dealType, rawJson }),
  latestInstitutionalFlow: () => getJson<InstitutionalFlowUploadResponse>('/api/institutional-deals/flow/latest'),
  uploadInstitutionalFlow: (rawJson: string) =>
    postJson<InstitutionalFlowUploadResponse>('/api/institutional-deals/flow/latest', { rawJson }),
  positions: (status = 'OPEN') => getJson<OpenPositionItem[]>(`/api/positions?status=${encodeURIComponent(status)}`),
  openPosition: (body: OpenPositionRequest) => postJson<OpenPositionItem>('/api/positions/open', body),
  closePosition: (positionId: number) => postJson<OpenPositionItem>(`/api/positions/${positionId}/close`, {}, 'POST'),
  reviewPositionsNow: () => postJson<{ status: string; updated: number }>('/api/positions/review-due', {}),
  stockNews: (symbol: string) => getJson<NewsSignal>(`/api/news/${symbol}`),
  stockResearch: (symbol: string) => getJson<ResearchSignal>(`/api/research/${symbol}`),
  signalSourceConfiguration: () =>
    getJson<SignalSourceConfiguration>('/api/signals/configuration'),
  announcementIngestionStatus: () =>
    getJson<OfficialAnnouncementIngestionStatus>('/api/research/announcements/ingestion/status'),
  runAnnouncementIngestion: () =>
    postJson<SignalIngestionRun>('/api/research/announcements/ingestion/run', {}),
  recentAnnouncements: (symbol: string) =>
    getJson<OfficialAnnouncement[]>(`/api/research/announcements/${encodeURIComponent(symbol)}`),
  ingestManualAnnouncement: (body: ManualAnnouncementRequest) =>
    postJson<OfficialAnnouncement>('/api/research/announcements', body),
  agentSummary: () => getJson<AgentMonitorItem[]>('/api/agents/summary'),
  listUsers: () => getJson<UserProfile[]>('/api/admin/users'),
  listSettings: () => getJson<AppSetting[]>('/api/admin/settings'),
  updateSetting: (key: string, value: string) =>
    postJson<AppSetting>(`/api/admin/settings/${encodeURIComponent(key)}`, { value }, 'PUT'),
  createUser: (body: { name: string; email: string; mobile: string; role: 'ADMIN' | 'VIEWER'; passkey: string }) =>
    postJson<UserProfile>('/api/admin/users', body),
  updateUserStatus: (userId: string, status: 'ACTIVE' | 'INACTIVE') =>
    postJson<UserProfile>(`/api/admin/users/${userId}/status`, { status }),
  resetUserPasskey: (userId: string, passkey: string) =>
    postJson<UserProfile>(`/api/admin/users/${userId}/passkey`, { passkey }),
};

function delay(ms: number) {
  return new Promise((resolve) => window.setTimeout(resolve, ms));
}

export async function waitForScanJob(jobId: string, onUpdate: (status: ScanJobStatus) => void): Promise<ScanResult> {
  for (;;) {
    const status = await api.scanJobStatus(jobId);
    onUpdate(status);
    if (status.status === 'completed' && status.result) {
      return status.result;
    }
    if (status.status === 'failed') {
      throw new Error(status.error ?? 'Scan job failed.');
    }
    await delay(1500);
  }
}
