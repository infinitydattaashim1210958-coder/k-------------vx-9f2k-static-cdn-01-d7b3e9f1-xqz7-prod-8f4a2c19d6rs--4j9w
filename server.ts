import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import express from 'express';
import {
  parseMatrixMarkdown,
  validateCatalogueBook,
  type BookValidationInput,
  type CatalogueData,
} from './src/utils/catalogue.ts';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const PORT = Number(process.env.PORT || 3000);
const isProduction = process.env.NODE_ENV === 'production';

function countFilesInDir(dirPath: string, exts: string[]): number {
  if (!fs.existsSync(dirPath)) return 0;
  let total = 0;
  const stack = [dirPath];
  while (stack.length > 0) {
    const current = stack.pop()!;
    const entries = fs.readdirSync(current, { withFileTypes: true });
    for (const entry of entries) {
      if (entry.name === 'build' || entry.name === '.gradle' || entry.name === 'target') {
        continue;
      }
      const full = path.join(current, entry.name);
      if (entry.isDirectory()) {
        stack.push(full);
      } else if (exts.some((ext) => entry.name.endsWith(ext))) {
        total++;
      }
    }
  }
  return total;
}

function readCatalogue(): CatalogueData {
  const filePath = path.join(__dirname, 'catalogue.json');
  const raw = fs.readFileSync(filePath, 'utf-8');
  return JSON.parse(raw) as CatalogueData;
}

function readMatrix() {
  const matrixPath = path.join(__dirname, 'docs', 'ARTEFACT_INTEGRATION_MATRIX.md');
  if (!fs.existsSync(matrixPath)) return [];
  return parseMatrixMarkdown(fs.readFileSync(matrixPath, 'utf-8'));
}

async function createServer() {
  const app = express();
  app.use(express.json({ limit: '256kb' }));

  app.get('/api/health', (_req, res) => {
    res.json({ ok: true, service: 'cloudshelf-companion' });
  });

  app.get('/api/overview', (_req, res) => {
    try {
      const catalogue = readCatalogue();
      const matrix = readMatrix();
      const kotlinFiles = countFilesInDir(path.join(__dirname, 'android-app'), ['.kt']);
      const rustFiles = countFilesInDir(path.join(__dirname, 'engine'), ['.rs']);
      const xmlFiles = countFilesInDir(path.join(__dirname, 'android-app', 'app', 'src', 'main', 'res'), ['.xml']);

      res.json({
        catalogue,
        matrix,
        stats: {
          kotlinFiles,
          rustFiles,
          xmlFiles,
          totalBooks: catalogue.books.length,
          matrixFeatures: matrix.length,
        },
      });
    } catch (err) {
      const message = err instanceof Error ? err.message : 'Failed to load repository overview';
      res.status(500).json({ error: message });
    }
  });

  app.post('/api/catalogue/validate', (req, res) => {
    try {
      const catalogue = readCatalogue();
      const existingIds = catalogue.books.map((b) => b.id);
      const input = req.body as BookValidationInput;
      const result = validateCatalogueBook(input, existingIds);
      res.json(result);
    } catch (err) {
      const message = err instanceof Error ? err.message : 'Validation failed';
      res.status(400).json({ valid: false, errors: { form: message } });
    }
  });

  if (!isProduction) {
    const { createServer: createViteServer } = await import('vite');
    const vite = await createViteServer({
      server: { middlewareMode: true, hmr: false },
      appType: 'spa',
    });
    app.use(vite.middlewares);
  } else {
    const distDir = path.join(__dirname, 'dist');
    app.use(express.static(distDir));
    app.get('/{*splat}', (_req, res) => {
      res.sendFile(path.join(distDir, 'index.html'));
    });
  }

  app.listen(PORT, '0.0.0.0', () => {
    console.log(`CloudShelf companion server listening on http://0.0.0.0:${PORT}`);
  });
}

createServer().catch((err) => {
  console.error('Failed to start server:', err);
  process.exit(1);
});
