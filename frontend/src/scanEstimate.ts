const DEFAULT_SCAN_LIMIT = 50;

export function scanLimitFromCommand(command: string) {
  const normalized = command.trim().toLowerCase();
  const match = normalized.match(/\b(?:top|to)\s+(\d{1,4})\b/);
  if (!match) {
    return DEFAULT_SCAN_LIMIT;
  }
  return Math.max(1, Number.parseInt(match[1], 10));
}

export function scanEstimateText(limit: number) {
  if (limit >= 500) {
    return 'Large scan: around 12-18 minutes with live Zerodha data.';
  }
  if (limit >= 100) {
    return 'Large scan: around 3-6 minutes with live Zerodha data.';
  }
  if (limit >= 50) {
    return 'Medium scan: around 1-2 minutes with live Zerodha data.';
  }
  return 'Quick scan: usually under a minute with live Zerodha data.';
}

export function scanEstimateTone(limit: number) {
  if (limit >= 100) {
    return 'large';
  }
  if (limit >= 50) {
    return 'medium';
  }
  return 'quick';
}
