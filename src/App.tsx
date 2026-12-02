import { useEffect, useState } from 'react';
import {
  BookOpen,
  FileCheck2,
  Layers,
  RefreshCw,
  ShieldCheck,
} from 'lucide-react';
import { CatalogueView } from './components/CatalogueView';
import { MatrixView } from './components/MatrixView';
import { ValidatorView } from './components/ValidatorView';
import { ArchitectureView } from './components/ArchitectureView';
import type { CatalogueData, MatrixRow } from './utils/catalogue';

type SectionKey = 'catalogue' | 'matrix' | 'validator' | 'architecture';

interface OverviewResponse {
  catalogue: CatalogueData;
  matrix: MatrixRow[];
  stats: {
    kotlinFiles: number;
    rustFiles: number;
    xmlFiles: number;
    totalBooks: number;
    matrixFeatures: number;
  };
}

const NAV_ITEMS: { key: SectionKey; label: string; icon: typeof BookOpen }[] = [
  { key: 'catalogue', label: 'Catalogue Library', icon: BookOpen },
  { key: 'matrix', label: 'Integration Matrix', icon: Layers },
  { key: 'validator', label: 'Entry Validator', icon: FileCheck2 },
  { key: 'architecture', label: 'Build & Security', icon: ShieldCheck },
];

export function App() {
  const [activeSection, setActiveSection] = useState<SectionKey>('catalogue');
  const [overview, setOverview] = useState<OverviewResponse | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const loadOverview = async () => {
    setIsLoading(true);
    setError(null);
    try {
      const res = await fetch('/api/overview');
      if (!res.ok) {
        throw new Error(`HTTP ${res.status}`);
      }
      const data = (await res.json()) as OverviewResponse;
      setOverview(data);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to load CloudShelf repository data');
    } finally {
      setIsLoading(false);
    }
  };

  useEffect(() => {
    void loadOverview();
  }, []);

  const currentNav = NAV_ITEMS.find((item) => item.key === activeSection) ?? NAV_ITEMS[0];

  return (
    <div className="min-h-screen bg-slate-50 text-slate-900 flex flex-col lg:flex-row">
      {/* Sidebar */}
      <aside className="w-full lg:w-64 shrink-0 border-b lg:border-b-0 lg:border-r border-slate-200 bg-white">
        <div className="px-5 py-4 border-b border-slate-200">
          <span className="text-lg font-bold tracking-tight text-slate-900 whitespace-nowrap">
            CloudShelf
          </span>
        </div>

        <nav
          aria-label="Primary sections"
          className="flex lg:flex-col gap-1 p-3 overflow-x-auto"
        >
          {NAV_ITEMS.map((item) => {
            const Icon = item.icon;
            const active = activeSection === item.key;
            return (
              <button
                key={item.key}
                type="button"
                onClick={() => setActiveSection(item.key)}
                className={`flex items-center gap-2.5 rounded-lg px-3 py-2 text-sm font-medium transition-colors whitespace-nowrap shrink-0 ${
                  active
                    ? 'bg-blue-50 text-blue-700'
                    : 'text-slate-600 hover:bg-slate-50 hover:text-slate-900'
                }`}
              >
                <Icon className="h-4 w-4 shrink-0" aria-hidden="true" />
                <span>{item.label}</span>
              </button>
            );
          })}
        </nav>

        {overview && (
          <div className="hidden lg:block border-t border-slate-200 px-5 py-4 space-y-2 text-xs text-slate-600">
            <div className="flex justify-between">
              <span>Kotlin Sources</span>
              <span className="font-mono font-medium text-slate-900 tabular-nums">
                {overview.stats.kotlinFiles}
              </span>
            </div>
            <div className="flex justify-between">
              <span>Rust Modules</span>
              <span className="font-mono font-medium text-slate-900 tabular-nums">
                {overview.stats.rustFiles}
              </span>
            </div>
            <div className="flex justify-between">
              <span>Catalogue Entries</span>
              <span className="font-mono font-medium text-slate-900 tabular-nums">
                {overview.stats.totalBooks}
              </span>
            </div>
            <div className="flex justify-between">
              <span>Matrix Features</span>
              <span className="font-mono font-medium text-slate-900 tabular-nums">
                {overview.stats.matrixFeatures}
              </span>
            </div>
          </div>
        )}
      </aside>

      {/* Main Content */}
      <div className="flex-1 min-w-0 flex flex-col">
        <header className="border-b border-slate-200 bg-white px-6 py-4 flex items-center justify-between gap-6">
          <div className="min-w-0">
            <p className="text-xs text-slate-500">
              CloudShelf / {currentNav.label}
            </p>
            <h1 className="text-lg font-semibold text-slate-900 truncate">
              {currentNav.label}
            </h1>
          </div>

          <button
            type="button"
            onClick={() => void loadOverview()}
            className="inline-flex items-center gap-2 rounded-lg border border-slate-200 bg-white px-4 py-2 text-xs font-medium text-slate-800 hover:bg-slate-50 transition-colors whitespace-nowrap shrink-0"
          >
            <RefreshCw className="h-3.5 w-3.5" aria-hidden="true" />
            <span>Refresh Data</span>
          </button>
        </header>

        <main className="flex-1 p-6 max-w-6xl w-full mx-auto">
          {isLoading ? (
            <div className="space-y-4">
              <div className="h-12 rounded-xl border border-slate-200 bg-white animate-pulse" />
              <div className="h-64 rounded-xl border border-slate-200 bg-white animate-pulse" />
            </div>
          ) : error || !overview ? (
            <div className="rounded-xl border border-red-200 bg-white p-6 space-y-3">
              <h2 className="text-base font-semibold text-red-700">
                Failed to load CloudShelf repository data
              </h2>
              <p className="text-sm text-slate-600">{error ?? 'Unknown error'}</p>
              <button
                type="button"
                onClick={() => void loadOverview()}
                className="rounded-lg bg-blue-600 px-4 py-2 text-xs font-medium text-white hover:bg-blue-700"
              >
                Retry
              </button>
            </div>
          ) : (
            <>
              {activeSection === 'catalogue' && (
                <CatalogueView
                  catalogue={overview.catalogue}
                  onOpenValidator={() => setActiveSection('validator')}
                />
              )}
              {activeSection === 'matrix' && <MatrixView rows={overview.matrix} />}
              {activeSection === 'validator' && (
                <ValidatorView existingIds={overview.catalogue.books.map((b) => b.id)} />
              )}
              {activeSection === 'architecture' && <ArchitectureView />}
            </>
          )}
        </main>
      </div>
    </div>
  );
}

export default App;
