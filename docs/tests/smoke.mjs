import { readFileSync, existsSync } from 'node:fs';
import { Script } from 'node:vm';
import assert from 'node:assert/strict';
import { fileURLToPath } from 'node:url';
import { resolve } from 'node:path';

const root = resolve(fileURLToPath(new URL('../..', import.meta.url)));
const docsDir = resolve(root, 'docs');
const androidPwaDir = resolve(root, 'app/src/main/assets/english_omega_pwa');
const read = (path) => readFileSync(path, 'utf8');
const html = read(resolve(docsDir, 'index.html'));
const manifestText = read(resolve(docsDir, 'manifest.webmanifest'));
const manifest = JSON.parse(manifestText);
const sw = read(resolve(docsDir, 'sw.js'));

function validateInlineScript(source, label) {
  const start = source.indexOf('<script>');
  const end = source.indexOf('</script>', start);
  assert.ok(start >= 0 && end > start, label + ': application JavaScript block exists');
  new Script(source.slice(start + 8, end), { filename: label + ':inline-script' });
}

validateInlineScript(html, 'docs/index.html');
for (const [file, expected] of [
  ['index.html', html],
  ['manifest.webmanifest', manifestText],
  ['sw.js', sw]
]) {
  const embedded = read(resolve(androidPwaDir, file));
  assert.equal(embedded, expected, 'Android embedded PWA must match docs/' + file);
}
validateInlineScript(read(resolve(androidPwaDir, 'index.html')), 'Android embedded PWA');
for (const id of ['home','speak','words','progress','settings','messages','entry','send','mic','wordform','wordlist','llmurl','sburl','sync','autoSpeak','voiceChoice']) {
  assert.ok(html.includes('id="' + id + '"'), 'Required UI element: ' + id);
}
assert.equal(manifest.name, 'ENGLISH Ω — Emma English Coach');
assert.equal(manifest.display, 'standalone');
assert.ok(manifest.icons?.length, 'Install icons declared');
for (const icon of manifest.icons) {
  const local = resolve(docsDir, icon.src.replace(/^\.\//, ''));
  assert.ok(existsSync(local), 'Manifest icon exists: ' + icon.src);
}
assert.ok(sw.includes('install') && sw.includes('fetch'), 'Service worker install and fetch handlers exist');
console.log('ENGLISH Ω PWA and Android embedded-copy smoke tests passed.');
