import type { BestStocksTodayResponse, InstitutionalDealType, InstitutionalDealUploadResponse, LoginResponse, MarketDataProviderStatus, MarketDepthResponse, MarketMoverCategoryCode, MarketMoverRankHistoryResponse, MarketMoversResponse, NewsSignal, OiSpurtRankHistoryResponse, OiSpurtsResponse, OpenPositionItem, OpenPositionRequest, PersistentMoversResponse, PositionChartResponse, PositionDailyVolumeProfile, ResearchSignal, ScanJobStatus, ScanResult, StockCandlesResponse, StockHistoryResult, StockOpportunity, StockSearchItem, UserProfile, ZerodhaLoginResponse, ZerodhaQuoteResponse } from './types';

const jsonHeaders = {
  'Content-Type': 'application/json',
};

const API_BASE_URL = (import.meta as ImportMeta & { env?: { VITE_API_BASE_URL?: string } }).env?.VITE_API_BASE_URL?.trim() || 'http://127.0.0.1:8090';
let authToken: string | null = null;

export type ScanStartOptions = {
  command?: string;
  limit?: number;
  universeLimit?: number;
  symbols?: string;
  includeNifty?: boolean;
  includeFnoStocks?: boolean;
  includeTopGainers?: boolean;
  includeTopLosers?: boolean;
};

function apiUrl(path: string) {
  if (path.startsWith('http://') || path.startsWith('https://')) {
    return path;
  }
  return `${API_BASE_URL}${path}`;
}

function authHeaders(): HeadersInit {
  return authToken ? { Authorization: `Bearer ${authToken}` } : {};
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
  marketMovers: (refresh = false) =>
    getJson<MarketMoversResponse>(`/api/market-movers${refresh ? '?refresh=true' : ''}`),
  marketMoverRankHistory: (category: MarketMoverCategoryCode, symbol: string) =>
    getJson<MarketMoverRankHistoryResponse>(`/api/market-movers/${encodeURIComponent(category)}/rank-history?symbol=${encodeURIComponent(symbol)}`),
  persistentMarketMovers: (windowMinutes?: number | null) =>
    getJson<PersistentMoversResponse>(`/api/market-movers/persistent${windowMinutes ? `?windowMinutes=${encodeURIComponent(windowMinutes)}` : ''}`),
  oiSpurts: (refresh = false) =>
    getJson<OiSpurtsResponse>(`/api/oi-spurts${refresh ? '?refresh=true' : ''}`),
  oiSpurtRankHistory: (symbol: string) =>
    getJson<OiSpurtRankHistoryResponse>(`/api/oi-spurts/rank-history?symbol=${encodeURIComponent(symbol)}`),
  marketDataProviderStatus: () => getJson<MarketDataProviderStatus>('/api/providers/market-data/status'),
  zerodhaLogin: () => getJson<ZerodhaLoginResponse>('/api/auth/zerodha/login'),
  clearZerodhaSession: () => postJson<MarketDataProviderStatus>('/api/providers/market-data/zerodha/session', {}, 'DELETE'),
  zerodhaQuote: (symbol = 'RELIANCE', exchange = 'NSE') =>
    getJson<ZerodhaQuoteResponse>(`/api/providers/market-data/zerodha/quote?symbol=${encodeURIComponent(symbol)}&exchange=${encodeURIComponent(exchange)}`),
  zerodhaCandles: (symbol = 'RELIANCE', exchange = 'NSE', interval = '5m') =>
    getJson<StockCandlesResponse>(`/api/providers/market-data/zerodha/candles?symbol=${encodeURIComponent(symbol)}&exchange=${encodeURIComponent(exchange)}&interval=${encodeURIComponent(interval)}`),
  marketDepth: () => getJson<MarketDepthResponse>('/api/market-depth'),
  subscribeMarketDepth: (symbol: string) =>
    postJson<MarketDepthResponse>('/api/market-depth/subscription', { symbol }),
  disconnectMarketDepth: () => postJson<MarketDepthResponse>('/api/market-depth/subscription', {}, 'DELETE'),
  latestScan: () => getJson<ScanResult>('/api/scan/results'),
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
  latestInstitutionalDeals: (dealType: InstitutionalDealType) =>
    getJson<InstitutionalDealUploadResponse>(`/api/institutional-deals/latest?dealType=${encodeURIComponent(dealType)}`),
  uploadInstitutionalDeals: (dealType: InstitutionalDealType, rawJson: string) =>
    postJson<InstitutionalDealUploadResponse>('/api/institutional-deals/latest', { dealType, rawJson }),
  positions: (status = 'OPEN') => getJson<OpenPositionItem[]>(`/api/positions?status=${encodeURIComponent(status)}`),
  openPosition: (body: OpenPositionRequest) => postJson<OpenPositionItem>('/api/positions/open', body),
  closePosition: (positionId: number) => postJson<OpenPositionItem>(`/api/positions/${positionId}/close`, {}, 'POST'),
  positionChart: (positionId: number) => getJson<PositionChartResponse>(`/api/positions/${positionId}/chart`),
  positionDailyVolumeProfile: (positionId: number) => getJson<PositionDailyVolumeProfile>(`/api/positions/${positionId}/daily-volume-profile`),
  reviewPositionsNow: () => postJson<{ status: string; updated: number }>('/api/positions/review-due', {}),
  bestStocksToday: () => getJson<BestStocksTodayResponse>('/api/positions/best-stocks-today'),
  stockNews: (symbol: string) => getJson<NewsSignal>(`/api/news/${symbol}`),
  stockResearch: (symbol: string) => getJson<ResearchSignal>(`/api/research/${symbol}`),
  listUsers: () => getJson<UserProfile[]>('/api/admin/users'),
  createUser: (body: { name: string; email: string; mobile: string; role: 'ADMIN' | 'VIEWER'; passkey: string }) =>
    postJson<UserProfile>('/api/admin/users', body),
  updateUserStatus: (userId: string, status: 'ACTIVE' | 'INACTIVE') =>
    postJson<UserProfile>(`/api/admin/users/${userId}/status`, { status }),
  resetUserPasskey: (userId: string, passkey: string) =>
    postJson<UserProfile>(`/api/admin/users/${userId}/passkey`, { passkey }),
};

export function setApiAuthToken(token: string | null) {
  authToken = token;
}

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
