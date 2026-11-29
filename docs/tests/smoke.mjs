import { readFileSync, existsSync } from 'node:fs';
import { Script } from 'node:vm';
import assert from 'node:assert/strict';
const html = readFileSync(new URL('../index.html', import.meta.url), 'utf8');
const manifest = JSON.parse(readFileSync(new URL('../manifest.webmanifest', import.meta.url), 'utf8'));
const sw = readFileSync(new URL('../sw.js', import.meta.url), 'utf8');
const start = html.indexOf('<script>');
const end = html.indexOf('</script>', start);
assert.ok(start >= 0 && end > start, 'Application JavaScript block exists');
new Script(html.slice(start + 8, end), { filename: 'docs/index.html:inline-script' });
for (const id of ['home','speak','words','progress','settings','messages','entry','send','mic','wordform','wordlist','llmurl','sburl','sync','autoSpeak','voiceChoice']) {
  assert.ok(html.includes('id="' + id + '"'), 'Required UI element: ' + id);
}
assert.equal(manifest.name, 'ENGLISH Ω — Emma English Coach');
assert.equal(manifest.display, 'standalone');
assert.ok(manifest.icons?.length, 'Install icons declared');
for (const icon of manifest.icons) {
  const local = new URL('../' + icon.src.replace('./', ''), import.meta.url);
  assert.ok(existsSync(local), 'Manifest icon exists: ' + icon.src);
}
assert.ok(sw.includes('install') && sw.includes('fetch'), 'Service worker install and fetch handlers exist');
console.log('ENGLISH Ω PWA smoke tests passed.');
