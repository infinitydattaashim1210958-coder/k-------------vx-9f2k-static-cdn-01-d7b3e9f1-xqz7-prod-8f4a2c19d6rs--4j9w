import { useState, type FormEvent } from 'react';
import { Check, Copy } from 'lucide-react';
import type { BookValidationInput, BookValidationResult } from '../utils/catalogue';

interface ValidatorViewProps {
  existingIds: string[];
}

const INITIAL_FORM: BookValidationInput = {
  id: '',
  title: '',
  authorsRaw: '',
  description: '',
  categoryId: 'general',
  language: 'en',
  releaseTag: '2.0.0',
  assetName: '',
  downloadUrl: '',
  fileSize: '',
  sha256: '',
  pageCount: '',
  publishedAt: '2026-12-02',
  featured: false,
  tagsRaw: '',
};

export function ValidatorView({ existingIds }: ValidatorViewProps) {
  const [form, setForm] = useState<BookValidationInput>(INITIAL_FORM);
  const [result, setResult] = useState<BookValidationResult | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [copiedJson, setCopiedJson] = useState(false);

  const updateField = <K extends keyof BookValidationInput>(key: K, value: BookValidationInput[K]) => {
    setForm((prev) => ({ ...prev, [key]: value }));
  };

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setIsSubmitting(true);
    try {
      const response = await fetch('/api/catalogue/validate', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(form),
      });
      const data = (await response.json()) as BookValidationResult;
      setResult(data);
    } catch {
      setResult({
        valid: false,
        errors: { form: 'Could not reach validation endpoint.' },
      });
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleCopyJson = async () => {
    if (!result?.jsonSnippet) return;
    try {
      await navigator.clipboard.writeText(result.jsonSnippet);
      setCopiedJson(true);
      window.setTimeout(() => setCopiedJson(false), 1800);
    } catch {
      setCopiedJson(false);
    }
  };

  return (
    <div className="grid grid-cols-1 gap-6 lg:grid-cols-12 items-start">
      <form
        onSubmit={handleSubmit}
        noValidate
        className="lg:col-span-7 rounded-xl border border-slate-200 bg-white p-6 space-y-4"
      >
        <div>
          <h2 className="text-base font-semibold text-slate-900">
            Catalogue Entry Validator
          </h2>
          <p className="mt-1 text-xs text-slate-500">
            Verifies ID uniqueness against {existingIds.length} existing books, HTTPS host allowlist, byte size, and SHA-256 digest format before committing to catalogue.json.
          </p>
        </div>

        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
          <div>
            <label htmlFor="book-id" className="block text-xs font-medium text-slate-700">
              Book ID
            </label>
            <input
              id="book-id"
              type="text"
              value={form.id}
              onChange={(e) => updateField('id', e.target.value)}
              placeholder="e.g. physics-handbook-01"
              className="mt-1 w-full rounded-lg border border-slate-200 px-3 py-2 text-sm font-mono focus:border-blue-600 focus:outline-none"
            />
            {result?.errors.id && (
              <p className="mt-1 text-xs text-red-600">{result.errors.id}</p>
            )}
          </div>

          <div>
            <label htmlFor="book-title" className="block text-xs font-medium text-slate-700">
              Title
            </label>
            <input
              id="book-title"
              type="text"
              value={form.title}
              onChange={(e) => updateField('title', e.target.value)}
              placeholder="Document title"
              className="mt-1 w-full rounded-lg border border-slate-200 px-3 py-2 text-sm focus:border-blue-600 focus:outline-none"
            />
            {result?.errors.title && (
              <p className="mt-1 text-xs text-red-600">{result.errors.title}</p>
            )}
          </div>

          <div>
            <label htmlFor="book-authors" className="block text-xs font-medium text-slate-700">
              Authors (comma-separated)
            </label>
            <input
              id="book-authors"
              type="text"
              value={form.authorsRaw}
              onChange={(e) => updateField('authorsRaw', e.target.value)}
              placeholder="Author Name"
              className="mt-1 w-full rounded-lg border border-slate-200 px-3 py-2 text-sm focus:border-blue-600 focus:outline-none"
            />
            {result?.errors.authorsRaw && (
              <p className="mt-1 text-xs text-red-600">{result.errors.authorsRaw}</p>
            )}
          </div>

          <div>
            <label htmlFor="book-category" className="block text-xs font-medium text-slate-700">
              Category ID
            </label>
            <input
              id="book-category"
              type="text"
              value={form.categoryId}
              onChange={(e) => updateField('categoryId', e.target.value)}
              className="mt-1 w-full rounded-lg border border-slate-200 px-3 py-2 text-sm focus:border-blue-600 focus:outline-none"
            />
          </div>
        </div>

        <div>
          <label htmlFor="book-url" className="block text-xs font-medium text-slate-700">
            Release Download URL (HTTPS GitHub Release asset)
          </label>
          <input
            id="book-url"
            type="url"
            value={form.downloadUrl}
            onChange={(e) => updateField('downloadUrl', e.target.value)}
            placeholder="https://github.com/OWNER/REPO/releases/download/2.0.0/book.pdf"
            className="mt-1 w-full rounded-lg border border-slate-200 px-3 py-2 text-sm font-mono focus:border-blue-600 focus:outline-none"
          />
          {result?.errors.downloadUrl && (
            <p className="mt-1 text-xs text-red-600">{result.errors.downloadUrl}</p>
          )}
        </div>

        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
          <div>
            <label htmlFor="book-size" className="block text-xs font-medium text-slate-700">
              File Size (bytes)
            </label>
            <input
              id="book-size"
              type="number"
              value={form.fileSize}
              onChange={(e) => updateField('fileSize', e.target.value)}
              placeholder="6119278"
              className="mt-1 w-full rounded-lg border border-slate-200 px-3 py-2 text-sm font-mono tabular-nums focus:border-blue-600 focus:outline-none"
            />
            {result?.errors.fileSize && (
              <p className="mt-1 text-xs text-red-600">{result.errors.fileSize}</p>
            )}
          </div>

          <div>
            <label htmlFor="book-pages" className="block text-xs font-medium text-slate-700">
              Page Count (optional)
            </label>
            <input
              id="book-pages"
              type="number"
              value={form.pageCount}
              onChange={(e) => updateField('pageCount', e.target.value)}
              placeholder="120"
              className="mt-1 w-full rounded-lg border border-slate-200 px-3 py-2 text-sm font-mono tabular-nums focus:border-blue-600 focus:outline-none"
            />
            {result?.errors.pageCount && (
              <p className="mt-1 text-xs text-red-600">{result.errors.pageCount}</p>
            )}
          </div>
        </div>

        <div>
          <label htmlFor="book-sha" className="block text-xs font-medium text-slate-700">
            SHA-256 Digest (64 hex chars)
          </label>
          <input
            id="book-sha"
            type="text"
            value={form.sha256}
            onChange={(e) => updateField('sha256', e.target.value)}
            placeholder="64-character lowercase SHA-256 hex digest"
            className="mt-1 w-full rounded-lg border border-slate-200 px-3 py-2 text-sm font-mono focus:border-blue-600 focus:outline-none"
          />
          {result?.errors.sha256 && (
            <p className="mt-1 text-xs text-red-600">{result.errors.sha256}</p>
          )}
        </div>

        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
          <div>
            <label htmlFor="book-tags" className="block text-xs font-medium text-slate-700">
              Tags (comma-separated)
            </label>
            <input
              id="book-tags"
              type="text"
              value={form.tagsRaw}
              onChange={(e) => updateField('tagsRaw', e.target.value)}
              placeholder="reference, engineering"
              className="mt-1 w-full rounded-lg border border-slate-200 px-3 py-2 text-sm focus:border-blue-600 focus:outline-none"
            />
          </div>
          <div className="flex items-end pb-2">
            <label className="inline-flex items-center gap-2 text-sm text-slate-700">
              <input
                type="checkbox"
                checked={form.featured}
                onChange={(e) => updateField('featured', e.target.checked)}
                className="h-4 w-4 rounded border-slate-300 text-blue-600"
              />
              Featured on Home screen
            </label>
          </div>
        </div>

        {result?.errors.form && (
          <p className="text-xs text-red-600">{result.errors.form}</p>
        )}

        <div className="flex items-center justify-end gap-3 pt-2">
          <button
            type="button"
            onClick={() => {
              setForm(INITIAL_FORM);
              setResult(null);
            }}
            className="rounded-lg border border-slate-200 bg-white px-4 py-2 text-xs font-medium text-slate-700 hover:bg-slate-50 whitespace-nowrap shrink-0"
          >
            Reset
          </button>
          <button
            type="submit"
            disabled={isSubmitting}
            className="rounded-lg bg-blue-600 px-4 py-2 text-xs font-medium text-white hover:bg-blue-700 disabled:opacity-60 whitespace-nowrap shrink-0"
          >
            {isSubmitting ? 'Validating...' : 'Validate Entry'}
          </button>
        </div>
      </form>

      {/* Output Card */}
      <div className="lg:col-span-5 rounded-xl border border-slate-200 bg-white p-5 space-y-4">
        <div className="flex items-center justify-between">
          <h3 className="text-sm font-semibold text-slate-900">Generated catalogue.json Entry</h3>
          {result?.valid && result.jsonSnippet && (
            <button
              type="button"
              onClick={handleCopyJson}
              className="inline-flex items-center gap-1 text-xs font-medium text-blue-600 hover:text-blue-700 whitespace-nowrap shrink-0"
            >
              {copiedJson ? (
                <>
                  <Check className="h-3.5 w-3.5" aria-hidden="true" />
                  Copied
                </>
              ) : (
                <>
                  <Copy className="h-3.5 w-3.5" aria-hidden="true" />
                  Copy JSON
                </>
              )}
            </button>
          )}
        </div>

        {!result ? (
          <p className="text-sm text-slate-500">
            Fill in the release fields and click Validate Entry to generate a schema-compliant JSON object ready for catalogue.json.
          </p>
        ) : result.valid ? (
          <>
            <p className="text-xs font-medium text-emerald-700">
              Valid catalogue.json entry (all security checks passed)
            </p>
            <pre className="overflow-x-auto rounded-lg border border-slate-200 bg-slate-50 p-3 font-mono text-xs text-slate-800">
              {result.jsonSnippet}
            </pre>
          </>
        ) : (
          <p className="text-xs font-medium text-red-700">
            Validation failed. Fix the highlighted fields and retry.
          </p>
        )}
      </div>
    </div>
  );
}
