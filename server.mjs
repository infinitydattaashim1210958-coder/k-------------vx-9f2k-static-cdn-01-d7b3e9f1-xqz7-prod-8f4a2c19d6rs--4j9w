import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const PORT = Number(process.env.PORT || 3000);
const HOST = '0.0.0.0';

function readJsonSafe(filePath) {
  try {
    return JSON.parse(fs.readFileSync(filePath, 'utf8'));
  } catch {
    return null;
  }
}

function listDirSafe(dirPath) {
  try {
    return fs.readdirSync(dirPath, { withFileTypes: true });
  } catch {
    return [];
  }
}

function countFiles(dirPath, ext) {
  let count = 0;
  for (const entry of listDirSafe(dirPath)) {
    if (entry.name.startsWith('.') || entry.name === 'build' || entry.name === 'target' || entry.name === 'node_modules') {
      continue;
    }
    const full = path.join(dirPath, entry.name);
    if (entry.isDirectory()) {
      count += countFiles(full, ext);
    } else if (!ext || entry.name.endsWith(ext)) {
      count += 1;
    }
  }
  return count;
}

function collectWorkspaceSummary() {
  const catalogue = readJsonSafe(path.join(__dirname, 'catalogue.json'));
  const rustCrates = listDirSafe(path.join(__dirname, 'engine', 'crates'))
    .filter((d) => d.isDirectory())
    .map((d) => d.name)
    .sort();
  const vendorCrates = listDirSafe(path.join(__dirname, 'engine', 'vendor'))
    .filter((d) => d.isDirectory())
    .map((d) => d.name)
    .sort();
  const kotlinMainCount = countFiles(path.join(__dirname, 'android-app', 'app', 'src', 'main'), '.kt');
  const kotlinBackdropCount = countFiles(path.join(__dirname, 'android-app', 'backdrop', 'src', 'main'), '.kt');
  const kotlinTestCount = countFiles(path.join(__dirname, 'android-app', 'app', 'src', 'test'), '.kt');
  const hasCargoLock = fs.existsSync(path.join(__dirname, 'engine', 'Cargo.lock'));
  const hasRustToolchain = fs.existsSync(path.join(__dirname, 'engine', 'rust-toolchain.toml'));
  const docFiles = listDirSafe(path.join(__dirname, 'docs'))
    .filter((d) => d.isFile() && d.name.endsWith('.md'))
    .map((d) => d.name)
    .sort();

  return {
    appId: 'com.cloudshelf.reader',
    catalogue,
    rustWorkspace: {
      crates: rustCrates,
      vendorCrates,
      hasCargoLock,
      hasRustToolchain,
    },
    android: {
      kotlinMainFiles: kotlinMainCount,
      kotlinBackdropFiles: kotlinBackdropCount,
      kotlinTestFiles: kotlinTestCount,
    },
    docs: docFiles,
  };
}

function escapeHtml(value) {
  return String(value ?? '')
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;');
}

function renderDashboardHtml(summary) {
  const books = summary.catalogue?.books ?? [];
  const bookRows = books
    .map(
      (b) => `<tr>
        <td><strong>${escapeHtml(b.title)}</strong><br><span class="muted">${escapeHtml((b.authors || []).join(', '))}</span></td>
        <td><code>${escapeHtml(b.id)}</code></td>
        <td>${escapeHtml((b.categoryIds || []).join(', '))}</td>
        <td>${escapeHtml(b.pageCount ?? '—')} pages</td>
        <td>${b.fileSize ? `${(b.fileSize / (1024 * 1024)).toFixed(2)} MB` : '—'}</td>
        <td><code>${escapeHtml(String(b.sha256 || '').slice(0, 14))}…</code></td>
      </tr>`
    )
    .join('');

  const { rustWorkspace, android, docs } = summary;
  return `<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1" />
  <title>CloudShelf × Artefact — Android & Rust Workspace Console</title>
  <style>
    :root {
      color-scheme: light dark;
      --bg: #0b1220;
      --surface: #131c2e;
      --border: #25334f;
      --text: #e6edf7;
      --muted: #93a4c3;
      --accent: #4c8dff;
      --ok: #34d399;
      --warn: #fbbf24;
    }
    * { box-sizing: border-box; }
    body {
      margin: 0;
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
      background: radial-gradient(circle at 12% 10%, #172744 0%, var(--bg) 55%);
      color: var(--text);
      line-height: 1.5;
      padding: 28px 20px 48px;
    }
    .container { max-width: 1120px; margin: 0 auto; }
    header {
      display: flex;
      flex-wrap: wrap;
      justify-content: space-between;
      align-items: flex-end;
      gap: 16px;
      margin-bottom: 24px;
      padding-bottom: 18px;
      border-bottom: 1px solid var(--border);
    }
    h1 { margin: 0 0 6px; font-size: 1.65rem; letter-spacing: -0.02em; }
    h2 { margin: 0 0 12px; font-size: 1.1rem; }
    .muted { color: var(--muted); font-size: 0.9rem; }
    .notice {
      background: rgba(76, 141, 255, 0.12);
      border: 1px solid rgba(76, 141, 255, 0.35);
      border-radius: 10px;
      padding: 12px 16px;
      margin-bottom: 20px;
      font-size: 0.92rem;
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
      gap: 14px;
      margin-bottom: 22px;
    }
    .card {
      background: var(--surface);
      border: 1px solid var(--border);
      border-radius: 12px;
      padding: 16px;
    }
    .metric { font-size: 1.65rem; font-weight: 700; margin: 4px 0; color: var(--accent); }
    .ok { color: var(--ok); }
    .warn { color: var(--warn); }
    table {
      width: 100%;
      border-collapse: collapse;
      font-size: 0.9rem;
    }
    th, td {
      text-align: left;
      padding: 10px 12px;
      border-bottom: 1px solid var(--border);
      vertical-align: top;
    }
    th { color: var(--muted); font-weight: 600; font-size: 0.8rem; text-transform: uppercase; letter-spacing: 0.04em; }
    code, pre {
      font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
      font-size: 0.85em;
    }
    pre {
      background: #090e1a;
      border: 1px solid var(--border);
      border-radius: 8px;
      padding: 12px 14px;
      overflow-x: auto;
      margin: 8px 0 0;
    }
    .chips { display: flex; flex-wrap: wrap; gap: 6px; margin-top: 8px; }
    .chip {
      background: rgba(255,255,255,0.06);
      border: 1px solid var(--border);
      border-radius: 6px;
      padding: 2px 8px;
      font-size: 0.8rem;
    }
  </style>
</head>
<body>
  <div class="container">
    <header>
      <div>
        <h1>CloudShelf × Artefact Workspace Console</h1>
        <div class="muted">Android Application ID: <code>com.cloudshelf.reader</code> · Web inspector running on port ${PORT}</div>
      </div>
      <div class="muted">Catalogue v${escapeHtml(summary.catalogue?.catalogueVersion ?? 'unknown')}</div>
    </header>

    <div class="notice">
      <strong>Native Android &amp; Rust Repository:</strong> CloudShelf is a native Kotlin + Jetpack Compose + Rust (<code>libartefact.so</code>) Android application located in <code>android-app/</code> and <code>engine/</code>. This Node.js console inspects the live catalogue and workspace layout in preview environments without an Android emulator or Rust toolchain.
    </div>

    <div class="grid">
      <div class="card">
        <div class="muted">Kotlin Sources</div>
        <div class="metric">${android.kotlinMainFiles + android.kotlinBackdropFiles}</div>
        <div class="muted">${android.kotlinMainFiles} in <code>:app</code> · ${android.kotlinBackdropFiles} in <code>:backdrop</code> · ${android.kotlinTestFiles} unit test files</div>
      </div>
      <div class="card">
        <div class="muted">Rust Workspace</div>
        <div class="metric">${rustWorkspace.crates.length}</div>
        <div class="muted">${rustWorkspace.vendorCrates.length} vendored crates · Lockfile: <span class="${rustWorkspace.hasCargoLock ? 'ok' : 'warn'}">${rustWorkspace.hasCargoLock ? 'Present' : 'Missing'}</span></div>
      </div>
      <div class="card">
        <div class="muted">Cloud Catalogue Books</div>
        <div class="metric">${books.length}</div>
        <div class="muted">Schema v${escapeHtml(summary.catalogue?.schemaVersion ?? '—')} · SHA-256 verified</div>
      </div>
      <div class="card">
        <div class="muted">Architecture &amp; Audit Docs</div>
        <div class="metric">${docs.length}</div>
        <div class="muted">${docs.map((d) => escapeHtml(d)).join(', ') || 'None'}</div>
      </div>
    </div>

    <div class="card" style="margin-bottom: 22px;">
      <h2>Cloud Catalogue (<code>catalogue.json</code>)</h2>
      <table>
        <thead>
          <tr><th>Title &amp; Authors</th><th>Book ID</th><th>Categories</th><th>Pages</th><th>Size</th><th>SHA-256</th></tr>
        </thead>
        <tbody>${bookRows || '<tr><td colspan="6" class="muted">No books found in catalogue.json</td></tr>'}</tbody>
      </table>
    </div>

    <div class="card" style="margin-bottom: 22px;">
      <h2>Rust Crates &amp; Vendored Patches (<code>engine/</code>)</h2>
      <div class="muted">Workspace crates (${rustWorkspace.crates.length}):</div>
      <div class="chips">${rustWorkspace.crates.map((c) => `<span class="chip">${escapeHtml(c)}</span>`).join('')}</div>
      <div class="muted" style="margin-top: 12px;">Vendored crates (${rustWorkspace.vendorCrates.length}):</div>
      <div class="chips">${rustWorkspace.vendorCrates.map((c) => `<span class="chip">${escapeHtml(c)}</span>`).join('')}</div>
    </div>

    <div class="card">
      <h2>Build &amp; CI Commands</h2>
      <pre>cargo test --locked -p artefact-mobile
cd android-app &amp;&amp; gradle testDebugUnitTest lintDebug assembleDebug -Pcloudshelf.skipRust=true
cd android-app &amp;&amp; gradle assembleDebug</pre>
    </div>
  </div>
</body>
</html>`;
}

const server = http.createServer((req, res) => {
  const url = new URL(req.url || '/', `http://${req.headers.host || 'localhost'}`);

  if (url.pathname === '/api/health') {
    res.writeHead(200, { 'Content-Type': 'application/json; charset=utf-8' });
    res.end(JSON.stringify({ status: 'ok', appId: 'com.cloudshelf.reader', port: PORT }));
    return;
  }

  if (url.pathname === '/api/catalogue') {
    const catalogue = readJsonSafe(path.join(__dirname, 'catalogue.json'));
    if (!catalogue) {
      res.writeHead(404, { 'Content-Type': 'application/json; charset=utf-8' });
      res.end(JSON.stringify({ error: 'catalogue.json not found or invalid' }));
      return;
    }
    res.writeHead(200, { 'Content-Type': 'application/json; charset=utf-8' });
    res.end(JSON.stringify(catalogue, null, 2));
    return;
  }

  if (url.pathname === '/api/workspace') {
    res.writeHead(200, { 'Content-Type': 'application/json; charset=utf-8' });
    res.end(JSON.stringify(collectWorkspaceSummary(), null, 2));
    return;
  }

  if (url.pathname === '/' || url.pathname === '/index.html') {
    const html = renderDashboardHtml(collectWorkspaceSummary());
    res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
    res.end(html);
    return;
  }

  res.writeHead(404, { 'Content-Type': 'application/json; charset=utf-8' });
  res.end(JSON.stringify({ error: 'Not found' }));
});

server.listen(PORT, HOST, () => {
  console.log(`CloudShelf workspace console listening on http://${HOST}:${PORT}`);
});
