import { ExternalLink, Settings } from 'lucide-react';
import { Link } from 'react-router-dom';
import { api } from '../api';

type ScanErrorActionsProps = {
  error: string;
};

export function ScanErrorActions({ error }: ScanErrorActionsProps) {
  if (!error) {
    return null;
  }
  const zerodhaError = error.toLowerCase().includes('zerodha') || error.toLowerCase().includes('kite');
  if (!zerodhaError) {
    return null;
  }

  async function openZerodhaLogin() {
    const response = await api.zerodhaLogin();
    if (response.loginUrl) {
      window.open(response.loginUrl, '_blank', 'noopener,noreferrer');
    }
  }

  return (
    <div className="error-action-row">
      <Link className="secondary-button" to="/settings">
        <Settings size={16} />
        Open Settings
      </Link>
      <button className="secondary-button" type="button" onClick={openZerodhaLogin}>
        <ExternalLink size={16} />
        Zerodha Login
      </button>
    </div>
  );
}
