import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import { runInNewContext } from 'node:vm';

const js = readFileSync(new URL('../src/app.js', import.meta.url), 'utf8');
const appearance = js.slice(js.indexOf('const CC_SOLIDS = ['), js.indexOf('const WALL_SOLIDS = ['));
assert.ok(appearance.includes('function ccSet('));

function page({ shared = '', local = '', bridged = true } = {}) {
  const state = { shared, local };
  const localStorage = {
    getItem: key => key === 'ph_cc' ? state.local : null,
    setItem: (key, value) => { if (key === 'ph_cc') state.local = value; }
  };
  const vm = {
    localStorage,
    nativeBridge: () => bridged ? { getPref: () => state.shared } : null,
    nativePrefPush: (key, value) => { if (bridged && key === 'ph_cc') state.shared = value; },
    perfStart: () => 0,
    L: (_, english) => english,
    requestAnimationFrame: () => {},
  };
  runInNewContext(appearance + '\nccApply = () => {};', vm);
  return { state, get: () => JSON.parse(JSON.stringify(vm.ccGet())), set: vm.ccSet };
}

test('migrates a pre-existing WebView selection into the native store', () => {
  const app = page({ local: '{"k":"grad","id":"lagoon"}' });
  assert.deepEqual(app.get(), { k: 'grad', id: 'lagoon' });
  assert.equal(app.state.shared, app.state.local);
});

test('native Auto is not overwritten by a stale WebView selection', () => {
  const app = page({ local: '{"k":"solid","v":"#315FF4"}', shared: '{"k":"auto"}' });
  assert.deepEqual(app.get(), { k: 'auto' });
  assert.equal(app.state.local, '{"k":"auto"}');
});

test('native custom gradients and web edits round-trip without the worker', () => {
  const gradient = { k: 'grad', stops: ['#315FF4', '#9932CB'], rot: 224 };
  const app = page({ shared: JSON.stringify(gradient) });
  assert.deepEqual(app.get(), gradient);
  app.set({ k: 'solid', v: '#077D92' });
  assert.deepEqual(JSON.parse(app.state.shared), { k: 'solid', v: '#077D92' });
});

test('standalone browsers still use localStorage and ignore malformed values', () => {
  const web = page({ local: '{"k":"grad","stops":["red","#315FF4"]}', bridged: false });
  assert.deepEqual(web.get(), { k: 'auto' });
  web.set({ k: 'grad', id: 'sea' });
  assert.deepEqual(web.get(), { k: 'grad', id: 'sea' });
  assert.equal(web.state.shared, '');
});
