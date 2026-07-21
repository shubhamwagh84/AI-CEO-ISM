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
  timestamp: string | null;
  lastQuantity?: number | null;
  averagePrice?: number | null;
  buyQuantity?: number | null;
  sellQuantity?: number | null;
  netChange?: number | null;
  lowerCircuitLimit?: number | null;
  upperCircuitLimit?: number | null;
  lastTradeTime?: string | null;
  depthBuy?: ZerodhaDepthLevel[];
  depthSell?: ZerodhaDepthLevel[];
};

export type ZerodhaDepthLevel = {
  price: number | null;
  quantity: number | null;
  orders: number | null;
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

export type NewsDashboardRow = {
  id: string;
  symbol: string;
  companyName: string;
  sector: string;
  headline: string;
  sourceName: string;
  sourceUrl: string;
  publishedAt: string;
  freshness: string;
  sourceStatus: string;
  newsType: string;
  newsTypeLabel: string;
  impact: string;
  signal: string;
  confidence: number;
  expertView: string;
  summary: string;
  keyPoints: string[];
  risks: string[];
  section: string;
};

export type NewsStockChip = {
  symbol: string;
  companyName: string;
  sector: string;
  newsCount: number;
  topSignal: string;
  topConfidence: number;
  latestHeadline: string;
};

export type NewsDashboardSection = {
  code: string;
  label: string;
  summary: string;
  rows: NewsDashboardRow[];
};

export type NewsTypeSummary = {
  code: string;
  label: string;
  count: number;
  latestSymbol: string;
  latestHeadline: string;
  latestPublishedAt: string | null;
};

export type NewsDashboardResponse = {
  generatedAt: string;
  sourceStatus: string;
  summary: string;
  stocksChecked: number;
  totalNewsCount: number;
  newsTypes: NewsTypeSummary[];
  stocks: NewsStockChip[];
  sections: NewsDashboardSection[];
  rows: NewsDashboardRow[];
};

export type TrendingNewsSourceGroup = {
  code: string;
  label: string;
  summary: string;
  count: number;
  symbols: string[];
};

export type MarketNewsRecommendation = {
  symbol: string;
  companyName: string;
  sector: string;
  shortSummary: string;
  newsType: string;
  marketSentiment: string;
  intradayImpact: string;
  suggestedAction: string;
  confidence: number;
  aiReason: string;
  sourceCount: number;
  latestPublishedAt: string;
  sourceUrl: string;
};

export type MarketNewsRecommendationResponse = {
  generatedAt: string;
  sourceStatus: string;
  summary: string;
  newsItemsAnalyzed: number;
  rows: MarketNewsRecommendation[];
};

export type StockNewsAiBrief = {
  symbol: string;
  companyName: string;
  sector: string;
  sourceCount: number;
  sourceNames: string[];
  bulletSummary: string[];
  positiveBulletSummary?: string[];
  negativeBulletSummary?: string[];
  whyPriceCanFallToday: string;
  whyPriceCanGainToday: string;
  previousTradingDayMove: string;
  previousTradingDayReason: string;
  prediction: string;
  finalSummary: string;
  shortHeadline: string;
  confidence: number;
  latestPublishedAt: string;
  sourceStatus: string;
  sourceUrls: string[];
};

export type TrendingNewsDashboardResponse = {
  generatedAt: string;
  sourceStatus: string;
  summary: string;
  uniqueSymbolCount: number;
  symbols: string[];
  sourceGroups: TrendingNewsSourceGroup[];
  aiBriefs: StockNewsAiBrief[];
  dashboard: NewsDashboardResponse;
  recommendations: MarketNewsRecommendationResponse;
};

export type DailyNewsItem = {
  pulseId: string;
  title: string;
  url: string;
  description: string;
  publisher: string;
  publishedAtText: string;
  ageText: string;
  publishedAt: string | null;
  firstSeenAt: string;
  lastSeenAt: string;
  aiStatus: string;
};

export type DailyNewsResponse = {
  sourceName: string;
  sourceUrl: string;
  sourceStatus: string;
  message: string;
  fetchedAt: string | null;
  totalCount: number;
  historyCount: number;
  items: DailyNewsItem[];
};

export type DailyNewsImpactedStock = {
  symbol: string;
  companyName: string;
  impact: string;
  confidence: number;
  reason: string;
};

export type DailyNewsSimilarEvent = {
  event: string;
  stocks: string;
  marketReaction: string;
  lesson: string;
};

export type DailyNewsAiAnalysis = {
  pulseId: string;
  status: string;
  provider: string;
  model: string;
  promptVersion: string;
  marketRelevant: boolean;
  relevanceCategory: string;
  relevanceReason: string;
  positivePercent: number;
  negativePercent: number;
  neutralPercent: number;
  sentimentLabel: string;
  marketImpact: string;
  summary: string;
  tradingView: string;
  pastSimilarNewsView: string;
  impactedStocks: DailyNewsImpactedStock[];
  keyDrivers: string[];
  risks: string[];
  similarPastEvents: DailyNewsSimilarEvent[];
  confidence: number;
  articleTextAvailable: boolean;
  errorMessage: string | null;
  requestedAt: string | null;
  completedAt: string | null;
};

export type OiTrendAiResponse = {
  symbol: string;
  verdict: string;
  opportunity: string;
  summary: string;
  reasons: string[];
  risks: string[];
  confidence: number;
  sourceStatus: string;
  generatedAt: string;
};

export type OiAnalysisRow = {
  symbol: string;
  latestOi: number;
  previousOi: number;
  changeInOi: number;
  changePercent: number;
  volume: number | null;
  futuresValue: number | null;
  optionsValue: number | null;
  premiumValue: number | null;
  totalValue: number | null;
  underlyingValue: number | null;
};

export type OiAnalysisSnapshot = {
  savedForDate: string;
  savedAt: string | null;
  rowCount: number;
  rows: OiAnalysisRow[];
};

export type AiIntradayStockPick = {
  rank: number;
  symbol: string;
  companyName: string;
  side: string;
  action: string;
  whyTrending: string;
  intradayReason: string;
  trendContinuation: string;
  entryTiming: string;
  normalisationPoint: string;
  confidence: number;
  currentPrice: number | null;
  changePercent: number | null;
  volume: number | null;
  oiChangePercent: number | null;
  sources: string[];
  evidence: string[];
  risks: string[];
};

export type AiIntradaySourceSummary = {
  source: string;
  status: string;
  itemCount: number;
  updatedAt: string | null;
  note: string;
};

export type AiIntradayStockInvestigation = {
  rank: number;
  symbol: string;
  companyName: string;
  sections: string[];
  investigationQuestion: string;
  aiReturned: string;
  whyTrending: string;
  newsAndSectorImpact: string;
  todayMoveRead: string;
  bubbleCheck: string;
  finalSummary: string;
  verdict: string;
  positivePercent: number;
  negativePercent: number;
  confidence: number;
  evidence: string[];
  risks: string[];
};

export type AiIntradayAgentResponse = {
  generatedAt: string;
  mode: string;
  query: string;
  sourceStatus: string;
  summary: string;
  marketRead: string;
  dataFreshness: string;
  analysisQuestion: string | null;
  positiveAiSummary: string | null;
  negativeAiSummary: string | null;
  stockInvestigations: AiIntradayStockInvestigation[];
  chiefReviewSummary: string | null;
  positive: AiIntradayStockPick[];
  negative: AiIntradayStockPick[];
  rejected: AiIntradayStockPick[];
  sources: AiIntradaySourceSummary[];
  warnings: string[];
};

export type AiIntradayAgentHistoryItem = {
  id: number;
  savedAt: string;
  report: AiIntradayAgentResponse;
};

export type AiIntradayAgentHistoryResponse = {
  latest: AiIntradayAgentHistoryItem | null;
  history: AiIntradayAgentHistoryItem[];
};

export type AiAgentSourceFilters = {
  includeNifty: boolean;
  includeBulkDeals: boolean;
  includeBlockDeals: boolean;
  includeFnoStocks: boolean;
  includeTopGainers: boolean;
  includeTopLosers: boolean;
  includeVolumeShockers: boolean;
  includeTopVolume: boolean;
  includeOiStocks: boolean;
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

export type ScanUniverseFilters = {
  universeLimit: number;
  topLimit: number;
  customSymbols: string;
  oiSymbols?: string;
  includeNifty: boolean;
  includeBulkDeals: boolean;
  includeBlockDeals: boolean;
  includeFnoStocks: boolean;
  includeTopGainers: boolean;
  includeTopLosers: boolean;
  includeVolumeShockers: boolean;
  includeTopVolume: boolean;
  includeOiStocks: boolean;
};

export type ScreenerRow = {
  symbol: string;
  companyName: string;
  sector: string;
  exchange: string;
  currentPrice: number;
  previousClose: number;
  open: number;
  high: number;
  low: number;
  vwap: number;
  ema9: number;
  ema20: number;
  ema9Gap: number;
  ema9GapPercent: number;
  ema20Gap: number;
  ema20GapPercent: number;
  rsi: number;
  volume: number;
  relativeVolume: number;
};

export type ScreenerResult = {
  rows: ScreenerRow[];
  universeSize: number;
  analyzedCount: number;
  matchedCount: number;
  maxIndicatorFetchCount: number;
  summary: string;
};

export type ScreenerJobStatus = {
  jobId: string;
  status: 'queued' | 'running' | 'completed' | 'failed';
  message: string;
  progressPercent: number;
  resultLimit: number;
  result: ScreenerResult | null;
  error: string | null;
  createdAt: string;
  startedAt: string | null;
  completedAt: string | null;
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
  bullishProbability: BullishProbabilityBreakdown | null;
  intradayHealth: PositionIntradayHealth | null;
};

export type PositionIntradayHealth = {
  currentPrice: number;
  previousClose: number;
  open: number;
  high: number;
  low: number;
  quotePreviousClose: number | null;
  netChange: number | null;
  dayChangePercent: number;
  openGapPercent: number;
  dayRangePositionPercent: number;
  computedVwap: number;
  exchangeAveragePrice: number | null;
  vwapSanityGapPercent: number | null;
  distanceFromVwapPercent: number;
  ema9: number;
  ema20: number;
  rsi: number;
  emaTrendState: string;
  priceTrendState: string;
  atr: number | null;
  atrPercent: number | null;
  atrStopDistance: number | null;
  adx: number | null;
  plusDi: number | null;
  minusDi: number | null;
  trendStrengthLabel: string;
  volume: number;
  averageVolume: number;
  relativeVolume: number;
  volumeShockLabel: string;
  lastQuantity: number | null;
  buyQuantity: number | null;
  sellQuantity: number | null;
  bestBid: number | null;
  bestBidQuantity: number | null;
  bestBidOrders: number | null;
  bestAsk: number | null;
  bestAskQuantity: number | null;
  bestAskOrders: number | null;
  spreadPercent: number | null;
  buyDepthQuantity: number | null;
  sellDepthQuantity: number | null;
  orderBookImbalancePercent: number | null;
  orderBookSignal: string;
  orderBookConfidence: string;
  lowerCircuitLimit: number | null;
  upperCircuitLimit: number | null;
  distanceFromLowerCircuitPercent: number | null;
  distanceFromUpperCircuitPercent: number | null;
  openInterest: number | null;
  openInterestDayHigh: number | null;
  openInterestDayLow: number | null;
  previousOpenInterest: number | null;
  openInterestChange: number | null;
  openInterestChangePercent: number | null;
  futuresBuildUp: string | null;
  quoteTimestamp: string | null;
  lastTradeTime: string | null;
  quoteFreshness: string;
  warnings: string[];
};

export type BullishProbabilityBreakdown = {
  trendScore: number;
  trendNotes: string[];
  momentumScore: number;
  momentumNotes: string[];
  strengthScore: number;
  strengthNotes: string[];
  gapScore: number;
  gapNotes: string[];
  totalScore: number;
  band: string;
  dynamicNotes: string[];
  previousScore: number | null;
  scoreTrend: string;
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
