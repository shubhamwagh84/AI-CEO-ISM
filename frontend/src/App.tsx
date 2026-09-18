import { Navigate, Route, Routes } from 'react-router-dom';
import { ProtectedRoute } from './auth/ProtectedRoute';
import { AppShell } from './components/AppShell';
import { LoginPage } from './pages/LoginPage';
import { MarketMoversPage } from './pages/MarketMoversPage';
import { MarketDepthPage } from './pages/MarketDepthPage';
import { OiSpurtsPage } from './pages/OiSpurtsPage';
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
          <Route path="/" element={<Navigate to="/opportunities" replace />} />
          <Route path="/opportunities" element={<OpportunitiesPage />} />
          <Route path="/positions" element={<PositionsPage />} />
          <Route path="/market-movers" element={<MarketMoversPage />} />
          <Route path="/depth-book" element={<MarketDepthPage />} />
          <Route path="/oi-spurts" element={<OiSpurtsPage />} />
          <Route path="/stocks/:symbol" element={<StockDetailPage />} />
          <Route path="/settings" element={<SettingsPage />} />
        </Route>
      </Route>
    </Routes>
  );
}
