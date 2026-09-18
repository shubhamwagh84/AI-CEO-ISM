import { createContext, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';
import { api, setApiAuthToken } from '../api';
import type { UserProfile } from '../types';

type AuthContextValue = {
  token: string | null;
  user: UserProfile | null;
  loading: boolean;
  login: (identity: string, passkey: string) => Promise<void>;
  logout: () => void;
};

const AuthContext = createContext<AuthContextValue | undefined>(undefined);
const AUTH_TOKEN_STORAGE_KEY = 'ai-ceo-ism-auth-token';

export function AuthProvider({ children }: { children: ReactNode }) {
  const [token, setToken] = useState<string | null>(() => window.localStorage.getItem(AUTH_TOKEN_STORAGE_KEY));
  const [user, setUser] = useState<UserProfile | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    setApiAuthToken(token);
    if (!token) {
      window.localStorage.removeItem(AUTH_TOKEN_STORAGE_KEY);
      return;
    }

    window.localStorage.setItem(AUTH_TOKEN_STORAGE_KEY, token);
    setLoading(true);
    api
      .me(token)
      .then((profile) => {
        setUser(profile);
      })
      .catch(() => {
        window.localStorage.removeItem(AUTH_TOKEN_STORAGE_KEY);
        setToken(null);
        setUser(null);
      })
      .finally(() => setLoading(false));
  }, [token]);

  const value = useMemo<AuthContextValue>(
    () => ({
      token,
      user,
      loading,
      login: async (identity: string, passkey: string) => {
        const response = await api.login(identity, passkey);
        window.localStorage.setItem(AUTH_TOKEN_STORAGE_KEY, response.token);
        setApiAuthToken(response.token);
        setToken(response.token);
        setUser(response.user);
      },
      logout: () => {
        window.localStorage.removeItem(AUTH_TOKEN_STORAGE_KEY);
        setApiAuthToken(null);
        setToken(null);
        setUser(null);
      },
    }),
    [loading, token, user],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error('useAuth must be used inside AuthProvider');
  }
  return context;
}
