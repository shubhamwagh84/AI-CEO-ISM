import { Navigate, Route, Routes } from 'react-router-dom';
import { ProtectedRoute } from './auth/ProtectedRoute';
import { AppShell } from './components/AppShell';
import { AgentsPage } from './pages/AgentsPage';
import { DashboardPage } from './pages/DashboardPage';
import { HistoryPage } from './pages/HistoryPage';
import { InstitutionalDealsPage } from './pages/InstitutionalDealsPage';
import { LoginPage } from './pages/LoginPage';
import { MarketPage } from './pages/MarketPage';
import { MarketMoversPage } from './pages/MarketMoversPage';
import { OpportunitiesPage } from './pages/OpportunitiesPage';
import { PositionsPage } from './pages/PositionsPage';
import { SettingsPage } from './pages/SettingsPage';
import { StockDetailPage } from './pages/StockDetailPage';

export function App() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route element={<ProtectedRoute />}>
        <Route element={<AppShell />}>
          <Route path="/" element={<Navigate to="/dashboard" replace />} />
          <Route path="/dashboard" element={<DashboardPage />} />
          <Route path="/opportunities" element={<OpportunitiesPage />} />
          <Route path="/positions" element={<PositionsPage />} />
          <Route path="/market" element={<MarketPage />} />
          <Route path="/market-movers" element={<MarketMoversPage />} />
          <Route path="/institutional-deals" element={<InstitutionalDealsPage />} />
          <Route path="/history" element={<HistoryPage />} />
          <Route path="/agents" element={<AgentsPage />} />
          <Route path="/stocks/:symbol" element={<StockDetailPage />} />
          <Route path="/settings" element={<SettingsPage />} />
        </Route>
      </Route>
    </Routes>
  );
}
