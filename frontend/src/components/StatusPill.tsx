type StatusPillProps = {
  label: string;
  tone?: 'buy' | 'sell' | 'watch' | 'avoid' | 'neutral';
};

export function StatusPill({ label, tone = 'neutral' }: StatusPillProps) {
  return <span className={`status-pill ${tone}`}>{label}</span>;
}
