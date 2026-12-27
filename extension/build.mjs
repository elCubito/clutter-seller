// Bundles the extension into dist/, ready for "Load unpacked" in Chrome.
import { cp, rm } from 'node:fs/promises';
import { build } from 'esbuild';

await rm('dist', { recursive: true, force: true });
await cp('public', 'dist', { recursive: true });
await build({
  entryPoints: { popup: 'src/popup/popup.ts', content: 'src/content/content.ts' },
  bundle: true,
  format: 'iife',
  target: 'chrome120',
  outdir: 'dist',
  charset: 'utf8',
  logLevel: 'info',
});
