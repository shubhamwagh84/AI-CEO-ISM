import { Navigate, Route, Routes } from 'react-router-dom';
import { ProtectedRoute } from './auth/ProtectedRoute';
import { AppShell } from './components/AppShell';
import { AiAgentPage } from './pages/AiAgentPage';
import { DailyNewsPage } from './pages/DailyNewsPage';
import { LoginPage } from './pages/LoginPage';
import { MarketPage } from './pages/MarketPage';
import { MarketMoversPage } from './pages/MarketMoversPage';
import { NewsPage } from './pages/NewsPage';
import { OiAnalysisPage } from './pages/OiAnalysisPage';
import { OpportunitiesPage } from './pages/OpportunitiesPage';
import { PositionsPage } from './pages/PositionsPage';
import { SettingsPage } from './pages/SettingsPage';
import { StockDetailPage } from './pages/StockDetailPage';
import { StockFinderPage } from './pages/StockFinderPage';

export function App() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route element={<ProtectedRoute />}>
        <Route element={<AppShell />}>
          <Route path="/" element={<Navigate to="/opportunities" replace />} />
          <Route path="/opportunities" element={<OpportunitiesPage />} />
          <Route path="/positions" element={<PositionsPage />} />
          <Route path="/market" element={<MarketPage />} />
          <Route path="/market-movers" element={<MarketMoversPage />} />
          <Route path="/news" element={<NewsPage />} />
          <Route path="/dailyNews" element={<DailyNewsPage />} />
          <Route path="/ai-agent" element={<AiAgentPage />} />
          <Route path="/oi-analysis" element={<OiAnalysisPage />} />
          <Route path="/stocks/:symbol" element={<StockDetailPage />} />
          <Route path="/stock-finder" element={<StockFinderPage />} />
          <Route path="/settings" element={<SettingsPage />} />
        </Route>
      </Route>
    </Routes>
  );
}
