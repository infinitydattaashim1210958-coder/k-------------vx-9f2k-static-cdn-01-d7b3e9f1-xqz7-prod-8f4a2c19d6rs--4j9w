import { useMemo, useState } from 'react';
import { Search } from 'lucide-react';
import type { MatrixRow } from '../utils/catalogue';

interface MatrixViewProps {
  rows: MatrixRow[];
}

export function MatrixView({ rows }: MatrixViewProps) {
  const [query, setQuery] = useState('');
  const [sectionFilter, setSectionFilter] = useState('all');

  const sections = useMemo(
    () => Array.from(new Set(rows.map((r) => r.section))),
    [rows]
  );

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    return rows.filter((row) => {
      if (sectionFilter !== 'all' && row.section !== sectionFilter) return false;
      if (!q) return true;
      return (
        row.featureName.toLowerCase().includes(q) ||
        row.cloudShelfModule.toLowerCase().includes(q) ||
        row.strategy.toLowerCase().includes(q) ||
        row.status.toLowerCase().includes(q)
      );
    });
  }, [rows, query, sectionFilter]);

  return (
    <div className="space-y-5">
      <div className="flex flex-col gap-3 md:flex-row md:items-center md:justify-between">
        <div className="relative flex-1 max-w-md">
          <Search
            className="pointer-events-none absolute left-3 top-1/2 -translate-y-1/2 h-4 w-4 text-slate-400"
            aria-hidden="true"
          />
          <label htmlFor="matrix-search" className="sr-only">
            Filter integration features
          </label>
          <input
            id="matrix-search"
            type="search"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Filter feature, destination module, or status..."
            className="w-full rounded-lg border border-slate-200 bg-white py-2 pl-9 pr-3 text-sm text-slate-900 placeholder:text-slate-400 focus:border-blue-600 focus:outline-none"
          />
        </div>

        <div className="flex items-center gap-2">
          <label htmlFor="section-select" className="text-xs font-medium text-slate-600 whitespace-nowrap">
            Feature Group
          </label>
          <select
            id="section-select"
            value={sectionFilter}
            onChange={(e) => setSectionFilter(e.target.value)}
            className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs font-medium text-slate-800 focus:border-blue-600 focus:outline-none"
          >
            <option value="all">All Groups ({rows.length})</option>
            {sections.map((sec) => (
              <option key={sec} value={sec}>
                {sec}
              </option>
            ))}
          </select>
        </div>
      </div>

      <div className="overflow-x-auto rounded-xl border border-slate-200 bg-white">
        <table className="w-full min-w-[680px] md:min-w-0 table-fixed divide-y divide-slate-200 text-left text-xs">
          <thead className="bg-slate-50 text-slate-600">
            <tr>
              <th scope="col" className="w-[24%] px-4 py-3 font-semibold">Feature</th>
              <th scope="col" className="w-[27%] px-4 py-3 font-semibold">CloudShelf Module</th>
              <th scope="col" className="w-[33%] px-4 py-3 font-semibold">Integration Strategy</th>
              <th scope="col" className="w-[16%] px-4 py-3 font-semibold text-right">Status</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-100">
            {filtered.length === 0 ? (
              <tr>
                <td colSpan={4} className="px-4 py-8 text-center text-sm text-slate-500">
                  No integration features match your current filter.
                </td>
              </tr>
            ) : (
              filtered.map((row) => (
                <tr key={`${row.section}-${row.featureName}`} className="hover:bg-slate-50/70">
                  <td className="px-4 py-3 align-top break-words">
                    <p className="font-semibold text-slate-900">{row.featureName}</p>
                    <p className="mt-0.5 text-slate-500">{row.section}</p>
                  </td>
                  <td className="px-4 py-3 align-top font-mono text-slate-700 break-all">
                    {row.cloudShelfModule}
                  </td>
                  <td className="px-4 py-3 align-top text-slate-600 break-words">
                    {row.strategy}
                  </td>
                  <td className="px-4 py-3 align-top text-right font-medium text-slate-800 break-words">
                    {row.status}
                  </td>
                </tr>
              ))
            )}
          </tbody>
        </table>
      </div>
    </div>
  );
}
