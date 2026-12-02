import test from 'node:test';
import assert from 'node:assert/strict';
import {
  filterCatalogueBooks,
  formatBytes,
  parseMatrixMarkdown,
  validateCatalogueBook,
  type CatalogueBook,
} from './catalogue';

const sampleBooks: CatalogueBook[] = [
  {
    id: 'book-alpha',
    title: 'Distributed Systems Guide',
    authors: ['A. Reader'],
    description: 'Notes on consensus',
    categoryIds: ['engineering'],
    language: 'en',
    downloadUrl: 'https://github.com/org/repo/releases/download/1.0/alpha.pdf',
    fileSize: 2_097_152,
    sha256: 'a'.repeat(64),
    pageCount: 120,
    featured: true,
    tags: ['systems', 'pdf'],
  },
  {
    id: 'book-beta',
    title: 'Field Botany',
    authors: ['B. Botanist'],
    description: 'Illustrated atlas',
    categoryIds: ['science'],
    language: 'en',
    downloadUrl: 'https://github.com/org/repo/releases/download/1.0/beta.pdf',
    fileSize: 1_048_576,
    sha256: 'b'.repeat(64),
    pageCount: 84,
    featured: false,
    tags: ['botany'],
  },
];

test('formatBytes formats bytes, KB, and MB deterministically', () => {
  assert.equal(formatBytes(0), '0 B');
  assert.equal(formatBytes(512), '512 B');
  assert.equal(formatBytes(2048), '2.0 KB');
  assert.equal(formatBytes(2_097_152), '2.00 MB');
});

test('filterCatalogueBooks filters by search query and category', () => {
  assert.equal(filterCatalogueBooks(sampleBooks, '', 'all').length, 2);
  assert.equal(filterCatalogueBooks(sampleBooks, '', 'featured').length, 1);
  assert.equal(filterCatalogueBooks(sampleBooks, 'botany', 'all')[0].id, 'book-beta');
  assert.equal(filterCatalogueBooks(sampleBooks, 'botany', 'engineering').length, 0);
});

test('validateCatalogueBook rejects untrusted hosts, duplicate IDs, and bad hashes', () => {
  const invalid = validateCatalogueBook(
    {
      id: 'book-alpha',
      title: '',
      authorsRaw: '',
      description: '',
      categoryId: 'general',
      language: 'en',
      releaseTag: '1.0',
      assetName: 'alpha.pdf',
      downloadUrl: 'http://evil.example.com/alpha.pdf',
      fileSize: '-5',
      sha256: 'short',
      pageCount: '',
      publishedAt: '2026-12-01',
      featured: false,
      tagsRaw: '',
    },
    ['book-alpha']
  );

  assert.equal(invalid.valid, false);
  assert.ok(invalid.errors.id);
  assert.ok(invalid.errors.title);
  assert.ok(invalid.errors.authorsRaw);
  assert.ok(invalid.errors.downloadUrl);
  assert.ok(invalid.errors.sha256);
  assert.ok(invalid.errors.fileSize);
});

test('validateCatalogueBook accepts valid GitHub Release entry', () => {
  const valid = validateCatalogueBook(
    {
      id: 'new-manual-01',
      title: 'CloudShelf Field Manual',
      authorsRaw: 'CloudShelf Team',
      description: 'Reference guide',
      categoryId: 'general',
      language: 'en',
      releaseTag: '2.0.0',
      assetName: 'manual.pdf',
      downloadUrl: 'https://github.com/infinity/repo/releases/download/2.0.0/manual.pdf',
      fileSize: '4096000',
      sha256: 'c'.repeat(64),
      pageCount: '64',
      publishedAt: '2026-12-02',
      featured: true,
      tagsRaw: 'manual, guide',
    },
    ['book-alpha']
  );

  assert.equal(valid.valid, true);
  assert.equal(valid.normalized?.id, 'new-manual-01');
  assert.equal(valid.normalized?.pageCount, 64);
  assert.deepEqual(valid.normalized?.tags, ['manual', 'guide']);
});

test('parseMatrixMarkdown extracts feature rows by section', () => {
  const md = `
## 1. Core Features
| Feature name | Artefact source files | CloudShelf destination modules | Existing CloudShelf equivalent | Integration strategy | Required dependencies | Database changes | Permission requirements | Testing requirements | Implementation status |
|---|---|---|---|---|---|---|---|---|---|
| Offline Vault | N/A | \`core/security/\` | \`OfflineVaultManager.kt\` | Already implemented | \`work\` | None | None | Tests | **Preserved** |
`;
  const rows = parseMatrixMarkdown(md);
  assert.equal(rows.length, 1);
  assert.equal(rows[0].section, '1. Core Features');
  assert.equal(rows[0].featureName, 'Offline Vault');
  assert.equal(rows[0].status, 'Preserved');
});
