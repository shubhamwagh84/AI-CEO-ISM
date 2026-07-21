import type { AiAgentSourceFilters, AiIntradayAgentHistoryResponse, AiIntradayAgentResponse, DailyNewsAiAnalysis, DailyNewsResponse, InstitutionalDealType, InstitutionalDealUploadResponse, InstitutionalFlowUploadResponse, LoginResponse, MarketContext, MarketDataProviderStatus, MarketMoverCategoryCode, MarketMoverCategoryResult, MarketMoversResponse, MarketNewsRecommendationResponse, NewsDashboardResponse, NewsSignal, OiAnalysisSnapshot, OiTrendAiResponse, OpenPositionItem, OpenPositionRequest, ResearchSignal, ScanJobStatus, ScanResult, ScanUniverseFilters, ScreenerJobStatus, ScreenerResult, SignalIngestionRun, StockCandlesResponse, StockHistoryResult, StockOpportunity, StockSearchItem, TrendingNewsDashboardResponse, UserProfile, ZerodhaLoginResponse, ZerodhaQuoteResponse } from './types';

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
  includeOiStocks?: boolean;
  oiSymbols?: string;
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
  marketDataProviderStatus: () => getJson<MarketDataProviderStatus>('/api/providers/market-data/status'),
  zerodhaLogin: () => getJson<ZerodhaLoginResponse>('/api/auth/zerodha/login'),
  clearZerodhaSession: () => postJson<MarketDataProviderStatus>('/api/providers/market-data/zerodha/session', {}, 'DELETE'),
  zerodhaQuote: (symbol = 'RELIANCE', exchange = 'NSE') =>
    getJson<ZerodhaQuoteResponse>(`/api/providers/market-data/zerodha/quote?symbol=${encodeURIComponent(symbol)}&exchange=${encodeURIComponent(exchange)}`),
  zerodhaCandles: (symbol = 'RELIANCE', exchange = 'NSE', interval = '5m') =>
    getJson<StockCandlesResponse>(`/api/providers/market-data/zerodha/candles?symbol=${encodeURIComponent(symbol)}&exchange=${encodeURIComponent(exchange)}&interval=${encodeURIComponent(interval)}`),
  latestScan: () => getJson<ScanResult>('/api/scan/results'),
  startScanJob: (commandOrOptions?: string | ScanStartOptions, limit?: number) => {
    const body = typeof commandOrOptions === 'object' && commandOrOptions !== null
      ? commandOrOptions
      : { command: commandOrOptions, limit };
    return postJson<ScanJobStatus>('/api/scan/intraday/jobs', body);
  },
  activeScanJob: () => getJson<ScanJobStatus>('/api/scan/jobs/active'),
  scanJobStatus: (jobId: string) => getJson<ScanJobStatus>(`/api/scan/jobs/${jobId}`),
  findScreenerStocks: (filters: ScanUniverseFilters) =>
    postJson<ScreenerResult>('/api/screener/find', {
      limit: filters.topLimit,
      universeLimit: filters.universeLimit,
      symbols: filters.customSymbols,
      includeNifty: filters.includeNifty,
      includeBulkDeals: filters.includeBulkDeals,
      includeBlockDeals: filters.includeBlockDeals,
      includeFnoStocks: filters.includeFnoStocks,
      includeTopGainers: filters.includeTopGainers,
      includeTopLosers: filters.includeTopLosers,
      includeVolumeShockers: filters.includeVolumeShockers,
      includeTopVolume: filters.includeTopVolume,
      includeOiStocks: filters.includeOiStocks,
      oiSymbols: filters.oiSymbols ?? '',
    }),
  startScreenerJob: (filters: ScanUniverseFilters) =>
    postJson<ScreenerJobStatus>('/api/screener/find/jobs', {
      limit: filters.topLimit,
      universeLimit: filters.universeLimit,
      symbols: filters.customSymbols,
      includeNifty: filters.includeNifty,
      includeBulkDeals: filters.includeBulkDeals,
      includeBlockDeals: filters.includeBlockDeals,
      includeFnoStocks: filters.includeFnoStocks,
      includeTopGainers: filters.includeTopGainers,
      includeTopLosers: filters.includeTopLosers,
      includeVolumeShockers: filters.includeVolumeShockers,
      includeTopVolume: filters.includeTopVolume,
      includeOiStocks: filters.includeOiStocks,
      oiSymbols: filters.oiSymbols ?? '',
    }),
  screenerJobStatus: (jobId: string) => getJson<ScreenerJobStatus>(`/api/screener/jobs/${jobId}`),
  activeScreenerJob: () => getJson<ScreenerJobStatus>('/api/screener/jobs/active'),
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
  latestInstitutionalFlow: () => getJson<InstitutionalFlowUploadResponse>('/api/institutional-deals/flow/latest'),
  uploadInstitutionalFlow: (rawJson: string) =>
    postJson<InstitutionalFlowUploadResponse>('/api/institutional-deals/flow/latest', { rawJson }),
  positions: (status = 'OPEN') => getJson<OpenPositionItem[]>(`/api/positions?status=${encodeURIComponent(status)}`),
  openPosition: (body: OpenPositionRequest) => postJson<OpenPositionItem>('/api/positions/open', body),
  closePosition: (positionId: number) => postJson<OpenPositionItem>(`/api/positions/${positionId}/close`, {}, 'POST'),
  reviewPositionsNow: () => postJson<{ status: string; updated: number }>('/api/positions/review-due', {}),
  analyzeOiTrend: (body: unknown) => postJson<OiTrendAiResponse>('/api/oi-analysis/ai', body),
  saveOiAnalysis: (body: unknown) => postJson<OiAnalysisSnapshot>('/api/oi-analysis/latest', body),
  latestOiAnalysis: () => getJson<OiAnalysisSnapshot>('/api/oi-analysis/latest'),
  aiAgentHistory: (limit = 20) => getJson<AiIntradayAgentHistoryResponse>(`/api/ai-agent/history?limit=${encodeURIComponent(limit)}`),
  analyzeIntradayAgent: (command = '', filters?: AiAgentSourceFilters) => postJson<AiIntradayAgentResponse>('/api/ai-agent/analyze', { command, ...(filters ?? {}) }),
  searchIntradayAgent: (command: string, filters?: AiAgentSourceFilters) => postJson<AiIntradayAgentResponse>('/api/ai-agent/search', { command, ...(filters ?? {}) }),
  newsDashboard: (limit = 25, symbols = '') =>
    getJson<NewsDashboardResponse>(`/api/news-dashboard?limit=${encodeURIComponent(limit)}${symbols.trim() ? `&symbols=${encodeURIComponent(symbols)}` : ''}`),
  trendingNewsDashboard: (limit = 80, symbols = '', oiSymbols = '', sources = 'all') =>
    postJson<TrendingNewsDashboardResponse>('/api/news/trending-dashboard', {
      limit,
      symbols,
      oiSymbols,
      sources,
    }),
  dailyNews: (refresh = false) =>
    getJson<DailyNewsResponse>(`/api/daily-news${refresh ? '?refresh=true' : ''}`),
  dailyNewsAnalysis: (pulseId: string) =>
    getJson<DailyNewsAiAnalysis>(`/api/daily-news/${encodeURIComponent(pulseId)}/analysis`),
  analyzeDailyNews: (pulseId: string, force = false) =>
    postJson<DailyNewsAiAnalysis>(`/api/daily-news/${encodeURIComponent(pulseId)}/analysis${force ? '?force=true' : ''}`, {}),
  rejectDailyNews: (pulseId: string) =>
    postJson<DailyNewsAiAnalysis>(`/api/daily-news/${encodeURIComponent(pulseId)}/reject`, {}),
  newsRecommendations: () => getJson<MarketNewsRecommendationResponse>('/api/news/recommendations'),
  ingestNews: () => getJson<SignalIngestionRun>('/api/news/ingest'),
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

export async function waitForScreenerJob(jobId: string, onUpdate: (status: ScreenerJobStatus) => void): Promise<ScreenerResult> {
  for (;;) {
    const status = await api.screenerJobStatus(jobId);
    onUpdate(status);
    if (status.status === 'completed' && status.result) {
      return status.result;
    }
    if (status.status === 'failed') {
      throw new Error(status.error ?? 'Stock Finder job failed.');
    }
    await delay(1000);
  }
}
