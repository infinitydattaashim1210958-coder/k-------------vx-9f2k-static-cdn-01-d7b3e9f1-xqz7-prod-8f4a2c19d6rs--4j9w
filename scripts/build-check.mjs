import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const rootDir = path.resolve(__dirname, '..');
const errors = [];

// 1. Validate catalogue.json
const cataloguePath = path.join(rootDir, 'catalogue.json');
try {
  const raw = fs.readFileSync(cataloguePath, 'utf8');
  const parsed = JSON.parse(raw);
  if (typeof parsed.schemaVersion !== 'number') {
    errors.push('catalogue.json missing numeric schemaVersion');
  }
  if (!Array.isArray(parsed.books)) {
    errors.push('catalogue.json missing books array');
  }
} catch (err) {
  errors.push(`catalogue.json invalid: ${err.message}`);
}

// 2. Validate Rust workspace member & vendor paths in engine/Cargo.toml
const cargoTomlPath = path.join(rootDir, 'engine', 'Cargo.toml');
if (fs.existsSync(cargoTomlPath)) {
  const cargoToml = fs.readFileSync(cargoTomlPath, 'utf8');
  const membersMatch = cargoToml.match(/members\s*=\s*\[([^\]]*)\]/s);
  if (membersMatch) {
    for (const m of membersMatch[1].matchAll(/"([^"]+)"/g)) {
      const memberDir = path.join(rootDir, 'engine', m[1]);
      if (!fs.existsSync(memberDir)) {
        errors.push(`Missing Rust workspace member directory: engine/${m[1]}`);
      }
    }
  }
  for (const p of cargoToml.matchAll(/path\s*=\s*"([^"]+)"/g)) {
    const depDir = path.join(rootDir, 'engine', p[1]);
    if (!fs.existsSync(depDir)) {
      errors.push(`Missing Rust path dependency directory: engine/${p[1]}`);
    }
  }
} else {
  errors.push('Missing engine/Cargo.toml');
}

// 3. Validate essential Android project files
const requiredFiles = [
  'android-app/settings.gradle.kts',
  'android-app/app/build.gradle.kts',
  'android-app/backdrop/build.gradle.kts',
  'android-app/app/src/main/AndroidManifest.xml',
  'server.mjs',
];
for (const rel of requiredFiles) {
  if (!fs.existsSync(path.join(rootDir, rel))) {
    errors.push(`Missing required file: ${rel}`);
  }
}

if (errors.length > 0) {
  console.error('Build check failed:\n- ' + errors.join('\n- '));
  process.exit(1);
}

console.log('CloudShelf workspace integrity check passed.');
