export function ArchitectureView() {
  const modules = [
    {
      name: 'Android Application (com.cloudshelf.reader)',
      path: 'android-app/app/',
      summary:
        'Jetpack Compose + Hilt + Room v3 application covering PDF reading/editing, AcroForm & PKCS#12 signatures, Word/Spreadsheets/Presentations, Notes & Mind Maps, To-Do lists, AAC Voice Memos, Photo Studio, Quick Preview, and 4 home-screen widgets.',
    },
    {
      name: 'Rust Native Document Engine (libartefact.so)',
      path: 'engine/mobile/',
      summary:
        'UniFFI 0.32.2 workspace bundling PdfCraft, WordCraft, DeckCraft, GridCraft, LightCraft, and Ocrs OCR models (.rten) with compile-time Kotlin stub support via -Pcloudshelf.skipRust=true.',
    },
    {
      name: 'Liquid Glass UI Module (:backdrop)',
      path: 'android-app/backdrop/',
      summary:
        'Adapted Kyant AndroidLiquidGlass library adjusted for minSdk 26 and Kotlin 2.0.21 with RenderEffect blur, AGSL lens shaders, and Sapphire Aurora palette.',
    },
    {
      name: 'Encrypted Offline Vault (CSPDF1)',
      path: 'android-app/.../core/security/',
      summary:
        'Per-book AES-256-GCM chunked streaming encryption inside noBackupFilesDir, wrapped by Android Keystore master keys with SHA-256 verification before storage.',
    },
  ];

  return (
    <div className="space-y-6">
      <div className="rounded-xl border border-slate-200 bg-white divide-y divide-slate-100">
        <div className="px-5 py-4">
          <h2 className="text-base font-semibold text-slate-900">
            CloudShelf Android & Rust Workspace Overview
          </h2>
          <p className="mt-1 text-xs text-slate-500">
            Native APK builds, Kotlin unit tests, Android Lint, and Cargo tests run in GitHub Actions (.github/workflows/android-ci.yml).
          </p>
        </div>
        {modules.map((mod) => (
          <div key={mod.name} className="px-5 py-4 space-y-1">
            <div className="flex flex-col gap-1 sm:flex-row sm:items-center sm:justify-between">
              <h3 className="text-sm font-semibold text-slate-900">{mod.name}</h3>
              <span className="font-mono text-xs text-slate-500">{mod.path}</span>
            </div>
            <p className="text-sm text-slate-600">{mod.summary}</p>
          </div>
        ))}
      </div>

      <div className="rounded-xl border border-slate-200 bg-white p-5 space-y-3">
        <h3 className="text-sm font-semibold text-slate-900">Build Commands</h3>
        <div className="space-y-2 font-mono text-xs text-slate-800">
          <div className="rounded-lg border border-slate-200 bg-slate-50 p-3">
            cd android-app &amp;&amp; ./gradlew testDebugUnitTest -Pcloudshelf.skipRust=true
          </div>
          <div className="rounded-lg border border-slate-200 bg-slate-50 p-3">
            cd android-app &amp;&amp; ./gradlew assembleDebug
          </div>
          <div className="rounded-lg border border-slate-200 bg-slate-50 p-3">
            cd engine &amp;&amp; cargo test --locked -p artefact-mobile
          </div>
        </div>
      </div>
    </div>
  );
}
