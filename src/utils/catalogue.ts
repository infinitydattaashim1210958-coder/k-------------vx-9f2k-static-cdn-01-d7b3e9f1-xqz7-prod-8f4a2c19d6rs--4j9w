export interface CatalogueCategory {
  id: string;
  name: string;
  description?: string | null;
  coverUrl?: string | null;
}

export interface CatalogueBook {
  id: string;
  title: string;
  authors: string[];
  description?: string | null;
  categoryIds: string[];
  language?: string;
  coverUrl?: string | null;
  releaseTag?: string;
  assetName?: string;
  downloadUrl: string;
  fileSize: number;
  sha256: string;
  pageCount?: number | null;
  publishedAt?: string;
  featured?: boolean;
  tags?: string[];
}

export interface CatalogueData {
  schemaVersion: number;
  catalogueVersion: string;
  lastUpdated: string;
  categories: CatalogueCategory[];
  books: CatalogueBook[];
}

export interface MatrixRow {
  section: string;
  featureName: string;
  artefactSources: string;
  cloudShelfModule: string;
  strategy: string;
  status: string;
}

export interface BookValidationInput {
  id: string;
  title: string;
  authorsRaw: string;
  description: string;
  categoryId: string;
  language: string;
  releaseTag: string;
  assetName: string;
  downloadUrl: string;
  fileSize: string;
  sha256: string;
  pageCount: string;
  publishedAt: string;
  featured: boolean;
  tagsRaw: string;
}

export interface BookValidationResult {
  valid: boolean;
  errors: Record<string, string>;
  normalized?: CatalogueBook;
  jsonSnippet?: string;
}

export const ALLOWED_CATALOGUE_HOSTS = new Set([
  'github.com',
  'raw.githubusercontent.com',
  'objects.githubusercontent.com',
  'release-assets.githubusercontent.com',
]);

export function formatBytes(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes <= 0) return '0 B';
  if (bytes < 1024) return `${bytes} B`;
  const kb = bytes / 1024;
  if (kb < 1024) return `${kb.toFixed(1)} KB`;
  const mb = kb / 1024;
  return `${mb.toFixed(2)} MB`;
}

export function filterCatalogueBooks(
  books: CatalogueBook[],
  query: string,
  categoryFilter: string
): CatalogueBook[] {
  const q = query.trim().toLowerCase();
  return books.filter((book) => {
    const matchesCategory =
      categoryFilter === 'all' ||
      (categoryFilter === 'featured' && Boolean(book.featured)) ||
      book.categoryIds.includes(categoryFilter);

    if (!matchesCategory) return false;
    if (!q) return true;

    const haystack = [
      book.id,
      book.title,
      ...book.authors,
      book.description ?? '',
      ...book.categoryIds,
      ...(book.tags ?? []),
    ]
      .join(' ')
      .toLowerCase();
    return haystack.includes(q);
  });
}

export function validateCatalogueBook(
  input: BookValidationInput,
  existingIds: string[]
): BookValidationResult {
  const errors: Record<string, string> = {};
  const id = input.id.trim();
  const title = input.title.trim();
  const authors = input.authorsRaw
    .split(',')
    .map((s) => s.trim())
    .filter(Boolean);
  const downloadUrl = input.downloadUrl.trim();
  const sha256 = input.sha256.trim().toLowerCase();
  const sizeNum = Number(input.fileSize.trim());
  const pageCountNum = input.pageCount.trim() ? Number(input.pageCount.trim()) : null;

  if (!/^[a-z0-9][a-z0-9-_]{1,63}$/.test(id)) {
    errors.id = 'Use 2-64 lowercase letters, digits, hyphens, or underscores.';
  } else if (existingIds.includes(id)) {
    errors.id = `Book ID "${id}" already exists in catalogue.json.`;
  }

  if (!title) {
    errors.title = 'Title is required.';
  }

  if (authors.length === 0) {
    errors.authorsRaw = 'Enter at least one author.';
  }

  try {
    const parsed = new URL(downloadUrl);
    if (parsed.protocol !== 'https:') {
      errors.downloadUrl = 'Download URL must use HTTPS.';
    } else if (!ALLOWED_CATALOGUE_HOSTS.has(parsed.hostname.toLowerCase())) {
      errors.downloadUrl = `Host "${parsed.hostname}" is outside CloudShelfConfig.ALLOWED_HOSTS.`;
    }
  } catch {
    errors.downloadUrl = 'Enter a valid HTTPS URL.';
  }

  if (!/^[a-f0-9]{64}$/.test(sha256)) {
    errors.sha256 = 'SHA-256 must be exactly 64 hexadecimal characters.';
  }

  if (!Number.isInteger(sizeNum) || sizeNum <= 0) {
    errors.fileSize = 'File size must be a positive integer in bytes.';
  }

  if (pageCountNum !== null && (!Number.isInteger(pageCountNum) || pageCountNum <= 0)) {
    errors.pageCount = 'Page count must be a positive integer when provided.';
  }

  if (Object.keys(errors).length > 0) {
    return { valid: false, errors };
  }

  const tags = input.tagsRaw
    .split(',')
    .map((s) => s.trim())
    .filter(Boolean);

  const normalized: CatalogueBook = {
    id,
    title,
    authors,
    description: input.description.trim() || null,
    categoryIds: [input.categoryId.trim() || 'general'],
    language: input.language.trim() || 'en',
    coverUrl: null,
    releaseTag: input.releaseTag.trim() || '2.0.0',
    assetName: input.assetName.trim() || `${id}.pdf`,
    downloadUrl,
    fileSize: sizeNum,
    sha256,
    pageCount: pageCountNum,
    publishedAt: input.publishedAt.trim() || new Date().toISOString().slice(0, 10),
    featured: input.featured,
    tags,
  };

  return {
    valid: true,
    errors: {},
    normalized,
    jsonSnippet: JSON.stringify(normalized, null, 2),
  };
}

export function parseMatrixMarkdown(markdown: string): MatrixRow[] {
  const rows: MatrixRow[] = [];
  let currentSection = 'Overview';
  const lines = markdown.split(/\r?\n/);

  for (const line of lines) {
    const trimmed = line.trim();
    if (trimmed.startsWith('## ')) {
      currentSection = trimmed.slice(3).trim();
      continue;
    }
    if (!trimmed.startsWith('|')) continue;

    const cells = trimmed
      .slice(1, trimmed.endsWith('|') ? -1 : undefined)
      .split('|')
      .map((c) => c.trim().replace(/`/g, '').replace(/\*\*/g, ''));

    if (cells.length < 10) continue;
    const first = cells[0];
    if (first === 'Feature name' || /^-+$/.test(first)) continue;

    rows.push({
      section: currentSection,
      featureName: cells[0],
      artefactSources: cells[1],
      cloudShelfModule: cells[2],
      strategy: cells[4],
      status: cells[9],
    });
  }

  return rows;
}
