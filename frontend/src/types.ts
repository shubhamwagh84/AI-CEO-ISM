export type PillTone = 'buy' | 'sell' | 'watch' | 'avoid' | 'neutral';

export type AgentSummary = {
  agentName: string;
  signal: string;
  score: number;
  sourceStatus: string;
  summary: string;
  evidence: string[];
  warnings: string[];
  sourceItems?: SourceItem[];
  lastUpdated: string;
};

export type AgentMonitorItem = {
  agentName: string;
  status: string;
  sourceStatus: string;
  latestRunTime: string | null;
  averageScore: number;
  latestSignal: string;
  latestSummary: string;
  relatedStockCount: number;
  totalOutputs: number;
  warningCount: number;
};

export type MarketContext = {
  marketBias: string;
  riskEnvironment: string;
  preferredSide: string;
  niftyChangePercent: number;
  bankNiftyChangePercent: number;
  indiaVix: number;
  breadth: string;
  advances: number;
  declines: number;
  unchanged: number;
  leadingSectors: string[];
  laggingSectors: string[];
  sourceStatus: string;
  lastUpdated: string;
};

export type MarketMoverCategoryCode = 'top-gainers' | 'top-losers' | 'volume-shockers' | 'top-volume';

export type MarketMoverItem = {
  rank: number;
  companyName: string;
  stockUrl: string;
  marketPrice: string;
  marketPriceValue: number | null;
  changeText: string;
  changePercent: number | null;
  volume: string;
  volumeValue: number | null;
  matchedSymbol: string | null;
  matchedExchange: string | null;
  sourceStatus: string;
};

export type MarketMoverCategoryResult = {
  category: MarketMoverCategoryCode;
  label: string;
  sourceName: string;
  sourceUrl: string;
  sourceStatus: string;
  message: string;
  fetchedAt: string;
  items: MarketMoverItem[];
};

export type MarketMoversResponse = {
  sourceName: string;
  sourceStatus: string;
  message: string;
  fetchedAt: string;
  categories: MarketMoverCategoryResult[];
};

export type MarketDataProviderStatus = {
  activeProvider: string;
  activeStatus: string;
  zerodhaStatus: string;
  zerodhaConfigured: boolean;
  zerodhaSessionActive: boolean;
  zerodhaLoginReady: boolean;
  zerodhaRedirectUrl: string;
  generatedFallbackEnabled: boolean;
  productionReady: boolean;
  productionWarnings: string[];
  message: string;
  lastHealthCheck: string;
};

export type AiProviderStatus = {
  provider: string;
  model: string;
  available: boolean;
  enabledAgents: string[];
  message: string;
  lastChecked: string;
};

export type AiAgentRun = {
  id: number;
  scanId: string | null;
  symbol: string | null;
  agentName: string;
  provider: string;
  model: string;
  status: string;
  promptVersion: string;
  inputSummary: string;
  outputSummary: string;
  errorMessage: string | null;
  createdAt: string;
};

export type AppSetting = {
  key: string;
  label: string;
  value: string;
  valueType: string;
  description: string;
  editable: boolean;
  updatedAt: string;
};

export type InstitutionalDealType = 'BULK_DEAL' | 'BLOCK_DEAL' | 'FNO_STOCK';

export type InstitutionalDealItem = {
  rowIndex: number;
  symbol: string;
  rawPayload: string;
};

export type InstitutionalFlowInputItem = {
  rowIndex: number;
  category: string;
  tradeDate: string | null;
  buyValue: number;
  sellValue: number;
  netValue: number;
  rawPayload: string;
};

export type InstitutionalDealUploadResponse = {
  dealType: InstitutionalDealType;
  uploadedAt: string | null;
  recordCount: number;
  uniqueSymbolCount: number;
  symbols: string[];
  symbolsCsv: string;
  records: InstitutionalDealItem[];
};

export type InstitutionalFlowUploadResponse = {
  uploadedAt: string | null;
  recordCount: number;
  fiiNetValueCrore: number;
  diiNetValueCrore: number;
  totalNetValueCrore: number;
  records: InstitutionalFlowInputItem[];
};

export type ProductionReadinessStatus = {
  status: string;
  productionMode: boolean;
  marketDataProvider: string;
  aiProvider: string;
  localPropertySecretsAllowed: boolean;
  warnings: string[];
  checkedAt: string;
};

export type ScanVerification = {
  status: string;
  scanId: string | null;
  resultCount: number;
  orchestrationStepCount: number;
  aiRunCount: number;
  checks: string[];
  warnings: string[];
  checkedAt: string;
};

export type ScanModeInfo = {
  code: 'INTRADAY' | 'LONG_TERM' | 'FUTURE_TREND';
  label: string;
  status: string;
  description: string;
};

export type ScanModesResponse = {
  modes: ScanModeInfo[];
  updatedAt: string;
};

export type LiveScanTestRun = {
  limit: number;
  status: string;
  scanId: string | null;
  resultCount: number;
  stocksScanned: number;
  durationMs: number;
  error: string | null;
};

export type LiveScanTestResponse = {
  status: string;
  startedAt: string;
  completedAt: string;
  runs: LiveScanTestRun[];
};

export type ZerodhaLoginResponse = {
  configured: boolean;
  loginUrl: string;
  message: string;
};

export type ZerodhaQuoteResponse = {
  provider: string;
  exchange: string;
  symbol: string;
  instrumentKey: string;
  instrumentToken: number | null;
  status: string;
  message: string;
  sourceStatus: string;
  lastPrice: number | null;
  open: number | null;
  high: number | null;
  low: number | null;
  close: number | null;
  volume: number | null;
  openInterest?: number | null;
  openInterestDayHigh?: number | null;
  openInterestDayLow?: number | null;
  timestamp: string;
};

export type ZerodhaInstrumentSyncResponse = {
  status: string;
  exchange: string;
  syncedCount: number;
  message: string;
  syncedAt: string | null;
};

export type SourceItem = {
  title: string;
  sourceName: string;
  sourceUrl: string;
  publishedAt: string;
  sourceStatus: string;
  freshness: string;
  summary: string;
};

export type OfficialAnnouncement = {
  id: string;
  symbol: string;
  title: string;
  sourceName: string;
  sourceUrl: string;
  publishedAt: string;
  category: string;
  summary: string;
  sourceStatus: string;
  freshness: string;
  ingestedAt: string;
};

export type ManualAnnouncementRequest = {
  symbol: string;
  title: string;
  sourceName: string;
  sourceUrl: string;
  publishedAt?: string | null;
  category: string;
  summary: string;
  sourceStatus?: string;
};

export type NewsSignal = {
  symbol: string;
  sourceStatus: string;
  sentiment: string;
  summary: string;
  freshness: string;
  lastUpdated: string;
  items: SourceItem[];
};

export type ResearchSignal = {
  symbol: string;
  sourceStatus: string;
  researchBias: string;
  summary: string;
  freshness: string;
  lastUpdated: string;
  items: SourceItem[];
};

export type SignalIngestionRun = {
  runId: string;
  sourceType: string;
  triggerType: string;
  status: string;
  startedAt: string;
  completedAt: string | null;
  symbolsChecked: number;
  announcementsIngested: number;
  message: string;
  error: string | null;
};

export type OfficialAnnouncementIngestionStatus = {
  enabled: boolean;
  fixedDelayMinutes: number;
  configuredSymbols: string[];
  running: boolean;
  latestRun: SignalIngestionRun | null;
  recentRuns: SignalIngestionRun[];
};

export type SignalSourceConfiguration = {
  newsRssConfigured: boolean;
  researchRssConfigured: boolean;
  socialRssConfigured: boolean;
  announcementRssConfigured: boolean;
  announcementFreshnessHours: number;
  announcementIngestionEnabled: boolean;
  announcementIngestionDelayMinutes: number;
  announcementIngestionSymbols: string[];
  newsMaxSourceChecks: number;
  researchMaxSourceChecks: number;
  socialMaxSourceChecks: number;
  readinessMessage: string;
};

export type StockCandle = {
  time: string;
  open: number;
  high: number;
  low: number;
  close: number;
  volume: number;
};

export type StockCandlesResponse = {
  symbol: string;
  interval: string;
  sourceStatus: string;
  lastUpdated: string;
  candles: StockCandle[];
};

export type StockOpportunity = {
  rank: number;
  symbol: string;
  companyName: string;
  sector: string;
  exchange: string;
  action: 'BUY' | 'SELL' | 'WATCH' | 'AVOID';
  currentPrice: number;
  entryPrice: number;
  target1: number;
  target2: number;
  stopLoss: number;
  riskRewardRatio: number;
  positionSizeSuggestion: string;
  riskLevel: string;
  confidence: number;
  reason: string;
  qaStatus: string;
  sourceStatus: string;
  candidateSources: string[];
  candidateReasons: string[];
  lastUpdated: string;
  agentSummaries: AgentSummary[];
};

export type StockSearchItem = {
  symbol: string;
  companyName: string;
  sector: string;
  exchange: string;
};

export type ScanResult = {
  scanId: string | null;
  status: string;
  metadata: ScanMetadata;
  stocksScanned: number;
  dataProvider: string;
  marketContext: MarketContext | null;
  opportunities: StockOpportunity[];
  lastUpdated: string | null;
  discoveryAudits?: CandidateDiscoveryAudit[];
  universeAudit?: ScanUniverseAudit | null;
  orchestrationSteps?: ScanOrchestrationStep[];
  ceoSummary?: string | null;
  disclaimer: string;
};

export type ScanUniverseStock = {
  symbol: string;
  companyName: string;
  direction: string | null;
  changePercent: string | null;
  sourceName: string;
  exchange: string;
  exchangeSymbol: string;
  zerodhaSymbol: string | null;
  status: string;
  detail: string;
};

export type ScanUniverseAudit = {
  fetchedCount: number;
  zerodhaMappedCount: number;
  zerodhaUnavailableCount: number;
  candidateCount: number;
  analyzedCount: number;
  notSelectedCount: number;
  skippedCount: number;
  rankedCount: number;
  fetchedStocks: ScanUniverseStock[];
  zerodhaMappedStocks: ScanUniverseStock[];
  zerodhaUnavailableStocks: ScanUniverseStock[];
  analyzedStocks: ScanUniverseStock[];
  notSelectedStocks: ScanUniverseStock[];
  skippedStocks: ScanUniverseStock[];
  rankedStocks: ScanUniverseStock[];
};

export type ScanOrchestrationStep = {
  orderIndex: number;
  agentName: string;
  status: string;
  summary: string;
};

export type CandidateDiscoveryAudit = {
  collectorName: string;
  sourceType: string;
  stocksAvailable: number;
  stocksChecked: number;
  promotedCount: number;
  capped: boolean;
  sourceStatus: string;
  message: string;
};

export type ScanJobStatus = {
  jobId: string;
  status: 'queued' | 'running' | 'completed' | 'failed';
  message: string;
  progressPercent: number;
  command: string;
  resultLimit: number;
  scanId: string | null;
  result: ScanResult | null;
  error: string | null;
  createdAt: string;
  startedAt: string | null;
  completedAt: string | null;
};

export type ScanHistoryItem = {
  scanId: string;
  command: string;
  resultLimit: number;
  resultCount: number;
  stocksScanned: number;
  dataProvider: string;
  marketBias: string;
  riskEnvironment: string;
  buyCount: number;
  sellCount: number;
  watchCount: number;
  avoidCount: number;
  lastUpdated: string;
};

export type ScanMetadata = {
  command: string | null;
  scanType: 'INTRADAY' | 'LONG_TERM' | 'FUTURE_TREND';
  horizon: string;
  agentPipeline: string;
  resultType: string;
  evaluationType: string;
  resultLimit: number;
};

export type StockHistoryAppearance = {
  scanId: string;
  scanTime: string;
  command: string;
  rank: number;
  symbol: string;
  companyName: string;
  sector: string;
  action: 'BUY' | 'SELL' | 'WATCH' | 'AVOID';
  currentPrice: number;
  confidence: number;
  riskLevel: string;
  qaStatus: string;
  reason: string;
};

export type StockHistoryResult = {
  symbol: string;
  companyName: string;
  sector: string;
  appearances: number;
  latestAction: 'BUY' | 'SELL' | 'WATCH' | 'AVOID' | '-';
  latestConfidence: number;
  averageConfidence: number;
  bestConfidence: number;
  actionSplit: Record<'BUY' | 'SELL' | 'WATCH' | 'AVOID', number>;
  latestScanTime: string | null;
  recentAppearances: StockHistoryAppearance[];
};

export type StockHistorySummaryItem = {
  symbol: string;
  companyName: string;
  sector: string;
  appearances: number;
  latestAction: 'BUY' | 'SELL' | 'WATCH' | 'AVOID';
  latestConfidence: number;
  averageConfidence: number;
  bestConfidence: number;
  actionSplit: Record<'BUY' | 'SELL' | 'WATCH' | 'AVOID', number>;
  latestScanTime: string;
};

export type OpenPositionRequest = {
  scanId?: string | null;
  symbol: string;
  companyName: string;
  sector: string;
  exchange: string;
  side: 'BUY' | 'SELL';
  entryPrice?: number | null;
  target1?: number | null;
  target2?: number | null;
  stopLoss?: number | null;
  quantity?: number | null;
  originAction: 'BUY' | 'SELL' | 'WATCH' | 'AVOID';
  originRank: number;
  originConfidence: number;
};

export type OpenPositionItem = {
  id: number;
  scanId: string | null;
  symbol: string;
  companyName: string;
  sector: string;
  exchange: string;
  side: 'BUY' | 'SELL';
  status: 'OPEN' | 'CLOSED';
  quantity: number;
  originAction: 'BUY' | 'SELL' | 'WATCH' | 'AVOID';
  originRank: number;
  originConfidence: number;
  entryPrice: number;
  target1: number;
  target2: number;
  stopLoss: number;
  currentPrice: number | null;
  pnlPercent: number | null;
  suggestionAction: string;
  suggestionStrength: string;
  suggestionSummary: string;
  reviewEvidence: string[];
  reviewWarnings: string[];
  sourceStatus: string;
  reviewCount: number;
  openedAt: string;
  lastReviewedAt: string | null;
  nextReviewAt: string | null;
  closedAt: string | null;
  lastError: string | null;
};

export type UserProfile = {
  id: string;
  name: string;
  email: string;
  mobile: string;
  role: 'ADMIN' | 'VIEWER';
  status: 'ACTIVE' | 'INACTIVE';
  lastLoginAt: string | null;
};

export type LoginResponse = {
  token: string;
  user: UserProfile;
};
