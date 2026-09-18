import { Activity, BookOpen, BriefcaseBusiness, LineChart, LogOut, Settings, ShieldCheck, Target, Zap } from 'lucide-react';
import { NavLink, Outlet, useNavigate } from 'react-router-dom';
import { useAuth } from '../auth/AuthContext';

const navItems = [
  { to: '/opportunities', label: 'Opportunities', icon: Target },
  { to: '/positions', label: 'Positions', icon: BriefcaseBusiness },
  { to: '/market-movers', label: 'Movers', icon: Zap },
  { to: '/depth-book', label: 'Depth Book', icon: BookOpen },
  { to: '/oi-spurts', label: 'OI Spurts', icon: LineChart },
  { to: '/settings', label: 'Settings', icon: Settings },
];

export function AppShell() {
  const { user, logout } = useAuth();
  const navigate = useNavigate();

  function handleLogout() {
    logout();
    navigate('/login');
  }

  return (
    <div className="app-shell">
      <aside className="sidebar">
        <div className="brand">
          <div className="brand-mark">
            <Activity size={22} />
          </div>
          <div>
            <strong>AI CEO ISM</strong>
            <span>Intraday Scanner</span>
          </div>
        </div>

        <nav className="nav">
          {navItems.map((item) => {
            const Icon = item.icon;
            return (
              <NavLink key={item.to} to={item.to} className={({ isActive }) => `nav-link ${isActive ? 'active' : ''}`}>
                <Icon size={18} />
                {item.label}
              </NavLink>
            );
          })}
        </nav>

        <div className="user-panel">
          <strong>{user?.name}</strong>
          <span>{user?.role}</span>
          <button onClick={handleLogout} title="Logout">
            <LogOut size={16} />
            Logout
          </button>
        </div>

        <div className="sidebar-note">
          <ShieldCheck size={18} />
          <span>Analysis only. No automatic trading.</span>
        </div>
      </aside>

      <main className="main-content">
        <Outlet />
      </main>
    </div>
  );
}
