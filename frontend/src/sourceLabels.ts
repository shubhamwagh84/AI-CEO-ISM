import type { PillTone } from './types';

export function sourceLabel(sourceStatus: string) {
  const normalized = sourceStatus.toLowerCase();
  if (normalized === 'live') {
    return 'Live Zerodha + candle indicators';
  }
  if (normalized === 'live-quote') {
    return 'Live Zerodha quote/OHLC';
  }
  if (normalized === 'live-external') {
    return 'Live external provider';
  }
  if (normalized === 'partial') {
    return 'Partial source data';
  }
  if (normalized === 'configured') {
    return 'Verified configured data';
  }
  if (normalized === 'not-applicable') {
    return 'Not applicable';
  }
  if (normalized === 'test-data') {
    return 'Test data';
  }
  if (normalized === 'public-rss') {
    return 'Public RSS';
  }
  if (normalized === 'stale-public-rss') {
    return 'Stale public RSS';
  }
  if (normalized === 'public-social') {
    return 'Public social';
  }
  if (normalized === 'stale-public-social') {
    return 'Stale public social';
  }
  if (normalized === 'official-link') {
    return 'Official links';
  }
  if (normalized === 'official-ingested') {
    return 'Official ingested';
  }
  if (normalized === 'public-rss/official-link') {
    return 'RSS + official links';
  }
  if (normalized === 'official-ingested/public-rss') {
    return 'Official + RSS';
  }
  if (normalized === 'deterministic') {
    return 'Deterministic engine';
  }
  if (normalized === 'unavailable') {
    return 'Unavailable';
  }
  return sourceStatus;
}

export function sourceTone(sourceStatus: string): PillTone {
  const normalized = sourceStatus.toLowerCase();
  if (normalized === 'live') return 'buy';
  if (normalized === 'live-quote') return 'watch';
  if (normalized === 'live-external') return 'buy';
  if (normalized === 'partial') return 'watch';
  if (normalized === 'configured') return 'watch';
  if (normalized === 'not-applicable') return 'neutral';
  if (normalized === 'public-rss') return 'watch';
  if (normalized === 'stale-public-rss') return 'avoid';
  if (normalized === 'public-social') return 'watch';
  if (normalized === 'stale-public-social') return 'avoid';
  if (normalized === 'official-link') return 'watch';
  if (normalized === 'official-ingested') return 'buy';
  if (normalized === 'public-rss/official-link') return 'watch';
  if (normalized === 'official-ingested/public-rss') return 'watch';
  if (normalized === 'test-data') return 'watch';
  if (normalized === 'deterministic') return 'neutral';
  if (normalized === 'stale') return 'watch';
  if (normalized === 'unavailable') return 'sell';
  return 'neutral';
}
