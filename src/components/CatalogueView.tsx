import { useMemo, useState } from 'react';
import { BookOpen, Copy, Check, Search } from 'lucide-react';
import {
  filterCatalogueBooks,
  formatBytes,
  type CatalogueBook,
  type CatalogueData,
} from '../utils/catalogue';

interface CatalogueViewProps {
  catalogue: CatalogueData;
  onOpenValidator: () => void;
}

export function CatalogueView({ catalogue, onOpenValidator }: CatalogueViewProps) {
  const [query, setQuery] = useState('');
  const [filterMode, setFilterMode] = useState('all');
  const [selectedBookId, setSelectedBookId] = useState<string>(catalogue.books[0]?.id ?? '');
  const [copiedHash, setCopiedHash] = useState(false);

  const categories = useMemo(() => {
    const ids = new Set<string>();
    catalogue.categories.forEach((c) => ids.add(c.id));
    catalogue.books.forEach((b) => b.categoryIds.forEach((id) => ids.add(id)));
    return Array.from(ids);
  }, [catalogue]);

  const filteredBooks = useMemo(
    () => filterCatalogueBooks(catalogue.books, query, filterMode),
    [catalogue.books, query, filterMode]
  );

  const selectedBook: CatalogueBook | undefined =
    filteredBooks.find((b) => b.id === selectedBookId) ?? filteredBooks[0];

  const handleCopySha = async (sha: string) => {
    try {
      await navigator.clipboard.writeText(sha);
      setCopiedHash(true);
      window.setTimeout(() => setCopiedHash(false), 1800);
    } catch {
      setCopiedHash(false);
    }
  };

  return (
    <div className="space-y-6">
      {/* Toolbar */}
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div className="relative flex-1 max-w-md">
          <Search
            className="pointer-events-none absolute left-3 top-1/2 -translate-y-1/2 h-4 w-4 text-slate-400"
            aria-hidden="true"
          />
          <label htmlFor="catalogue-search" className="sr-only">
            Search books by title, author, or tag
          </label>
          <input
            id="catalogue-search"
            type="search"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Filter by title, author, or tag..."
            className="w-full rounded-lg border border-slate-200 bg-white py-2 pl-9 pr-3 text-sm text-slate-900 placeholder:text-slate-400 focus:border-blue-600 focus:outline-none"
          />
        </div>

        <div className="flex items-center gap-1 rounded-lg bg-slate-100 p-1 overflow-x-auto">
          <button
            type="button"
            onClick={() => setFilterMode('all')}
            className={`whitespace-nowrap shrink-0 rounded-md px-3 py-1.5 text-xs font-medium transition-colors ${
              filterMode === 'all'
                ? 'bg-white text-slate-900 shadow-xs'
                : 'text-slate-600 hover:text-slate-900'
            }`}
          >
            All Books
          </button>
          <button
            type="button"
            onClick={() => setFilterMode('featured')}
            className={`whitespace-nowrap shrink-0 rounded-md px-3 py-1.5 text-xs font-medium transition-colors ${
              filterMode === 'featured'
                ? 'bg-white text-slate-900 shadow-xs'
                : 'text-slate-600 hover:text-slate-900'
            }`}
          >
            Featured
          </button>
          {categories.slice(0, 3).map((cat) => (
            <button
              key={cat}
              type="button"
              onClick={() => setFilterMode(cat)}
              className={`whitespace-nowrap shrink-0 rounded-md px-3 py-1.5 text-xs font-medium transition-colors ${
                filterMode === cat
                  ? 'bg-white text-slate-900 shadow-xs'
                  : 'text-slate-600 hover:text-slate-900'
              }`}
            >
              {cat}
            </button>
          ))}
        </div>
      </div>

      {/* Main Split: Book Table + Inspector */}
      {filteredBooks.length === 0 ? (
        <div className="rounded-xl border border-slate-200 bg-white p-10 text-center">
          <BookOpen className="mx-auto h-8 w-8 text-slate-400" aria-hidden="true" />
          <h2 className="mt-3 text-base font-semibold text-slate-900">
            No matching books in catalogue.json
          </h2>
          <p className="mt-1 text-sm text-slate-500">
            Clear your search query or validate a new release entry to add to the repository.
          </p>
          <div className="mt-4 flex justify-center gap-3">
            {query || filterMode !== 'all' ? (
              <button
                type="button"
                onClick={() => {
                  setQuery('');
                  setFilterMode('all');
                }}
                className="rounded-lg border border-slate-200 bg-white px-4 py-2 text-xs font-medium text-slate-700 hover:bg-slate-50 whitespace-nowrap shrink-0"
              >
                Reset Filter
              </button>
            ) : null}
            <button
              type="button"
              onClick={onOpenValidator}
              className="rounded-lg bg-blue-600 px-4 py-2 text-xs font-medium text-white hover:bg-blue-700 whitespace-nowrap shrink-0"
            >
              Add Catalogue Entry
            </button>
          </div>
        </div>
      ) : (
        <div className="grid grid-cols-1 gap-6 lg:grid-cols-12 items-start">
          {/* Book Table */}
          <div className="lg:col-span-7 overflow-hidden rounded-xl border border-slate-200 bg-white">
            <div className="border-b border-slate-200 px-4 py-3 flex items-center justify-between">
              <h2 className="text-sm font-semibold text-slate-900">
                Catalogue Books
              </h2>
              <span className="text-xs text-slate-500 tabular-nums">
                {filteredBooks.length} of {catalogue.books.length} entries · v{catalogue.catalogueVersion}
              </span>
            </div>
            <div className="divide-y divide-slate-100">
              {filteredBooks.map((book) => {
                const isSelected = selectedBook?.id === book.id;
                return (
                  <button
                    key={book.id}
                    type="button"
                    onClick={() => setSelectedBookId(book.id)}
                    className={`w-full text-left px-4 py-3.5 transition-colors flex items-start justify-between gap-4 ${
                      isSelected ? 'bg-blue-50/70' : 'hover:bg-slate-50'
                    }`}
                  >
                    <div className="min-w-0">
                      <p className="text-sm font-semibold text-slate-900 truncate">
                        {book.title}
                      </p>
                      <p className="mt-0.5 text-xs text-slate-600 truncate">
                        {book.authors.join(', ')} · {book.categoryIds.join(', ')} · {book.language ?? 'en'}
                      </p>
                      {book.tags && book.tags.length > 0 && (
                        <p className="mt-1 text-xs text-slate-400 truncate">
                          {book.tags.join(' · ')}
                        </p>
                      )}
                    </div>
                    <div className="text-right shrink-0">
                      <p className="text-xs font-medium text-slate-800 tabular-nums">
                        {formatBytes(book.fileSize)}
                      </p>
                      <p className="mt-0.5 text-xs text-slate-500 tabular-nums">
                        {book.pageCount ? `${book.pageCount} pages` : 'PDF'}
                      </p>
                    </div>
                  </button>
                );
              })}
            </div>
          </div>

          {/* Inspector Panel */}
          {selectedBook && (
            <aside className="lg:col-span-5 rounded-xl border border-slate-200 bg-white p-5 space-y-4">
              <div>
                <p className="text-xs font-medium text-blue-600">
                  Release {selectedBook.releaseTag ?? 'latest'} · {selectedBook.publishedAt ?? 'Unscheduled'}
                </p>
                <h3 className="mt-1 text-lg font-semibold text-slate-900">
                  {selectedBook.title}
                </h3>
                <p className="mt-1 text-sm text-slate-600">
                  {selectedBook.authors.join(', ')}
                </p>
              </div>

              {selectedBook.description && (
                <p className="text-sm leading-relaxed text-slate-700">
                  {selectedBook.description}
                </p>
              )}

              <dl className="grid grid-cols-2 gap-x-4 gap-y-3 border-t border-slate-100 pt-4 text-xs">
                <div>
                  <dt className="text-slate-500">Book Identifier</dt>
                  <dd className="mt-0.5 font-mono text-slate-900 break-all">{selectedBook.id}</dd>
                </div>
                <div>
                  <dt className="text-slate-500">Asset Filename</dt>
                  <dd className="mt-0.5 font-mono text-slate-900 break-all">
                    {selectedBook.assetName ?? `${selectedBook.id}.pdf`}
                  </dd>
                </div>
                <div>
                  <dt className="text-slate-500">Payload Size</dt>
                  <dd className="mt-0.5 text-slate-900 tabular-nums">
                    {formatBytes(selectedBook.fileSize)} ({selectedBook.fileSize.toLocaleString()} B)
                  </dd>
                </div>
                <div>
                  <dt className="text-slate-500">Page Count</dt>
                  <dd className="mt-0.5 text-slate-900 tabular-nums">
                    {selectedBook.pageCount ?? 'Unspecified'}
                  </dd>
                </div>
              </dl>

              <div className="border-t border-slate-100 pt-4">
                <div className="flex items-center justify-between">
                  <span className="text-xs font-medium text-slate-500">SHA-256 Digest</span>
                  <button
                    type="button"
                    onClick={() => handleCopySha(selectedBook.sha256)}
                    className="inline-flex items-center gap-1 text-xs font-medium text-blue-600 hover:text-blue-700 whitespace-nowrap shrink-0"
                  >
                    {copiedHash ? (
                      <>
                        <Check className="h-3.5 w-3.5" aria-hidden="true" />
                        Copied
                      </>
                    ) : (
                      <>
                        <Copy className="h-3.5 w-3.5" aria-hidden="true" />
                        Copy Digest
                      </>
                    )}
                  </button>
                </div>
                <p className="mt-1.5 rounded-lg bg-slate-50 border border-slate-200 p-2.5 font-mono text-xs text-slate-800 break-all">
                  {selectedBook.sha256}
                </p>
              </div>

              <div className="border-t border-slate-100 pt-4">
                <span className="text-xs font-medium text-slate-500">Release Download Endpoint</span>
                <p className="mt-1 font-mono text-xs text-slate-600 break-all">
                  {selectedBook.downloadUrl}
                </p>
              </div>
            </aside>
          )}
        </div>
      )}
    </div>
  );
}
