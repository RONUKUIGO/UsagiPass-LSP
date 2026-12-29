// node tools/test-gestures.mjs — synthetic events only, no WebView, network or system clipboard.
import { readFileSync } from 'node:fs';
const file = new URL('../lsp/app/src/main/java/me/yun/usagipass/QrCopy.java', import.meta.url);
const source = readFileSync(file, 'utf8');
// BEGIN TEST
const js = source.split('String QR_JS = """')[1].split('"""')[0].trim();
const install = new Function('window', 'document', 'location', 'navigator', 'performance',
    'URLSearchParams', 'setTimeout', 'return ' + js);

const cases = [
    ['same image', 1], ['same canvas', 1], ['adjacent images', 0], ['single tap', 0],
    ['380 ms', 1], ['381 ms', 0], ['60 px horizontal', 0], ['60 px vertical', 0],
    ['cancel', 0], ['page change', 0], ['non-target between taps', 0], ['two fingers', 0],
    ['untrusted', 0], ['iframe', 0], ['foreign origin', 0], ['origin changed', 0],
    ['fragment', 0], ['other route', 0], ['invalid value', 0], ['no clipboard', 0],
    ['permission denied', 1], ['desktop double click', 1], ['touch plus double click', 1],
    ['adjacent plus double click', 0], ['ordinary element', 0]
];

for (const [name, expected] of cases) {
    let now = 1000, attempts = 0;
    const listeners = {}, notices = [];
    function on(key, listener) {
        if (listeners[key]) throw Error('duplicate listener: ' + key);
        listeners[key] = listener;
    }
    const win = {addEventListener: on};
    win.top = name === 'iframe' ? {} : win;
    const doc = {
        addEventListener: on,
        createElement: () => ({style: {}, setAttribute() {}, remove() {}}),
        body: {appendChild: node => notices.push(node.textContent)}
    };
    const loc = {origin: 'https://up.turou.fun', pathname: '/', hash: ''};
    if (name === 'foreign origin') loc.origin += '.invalid';
    if (name === 'fragment') loc.hash = '#other';
    if (name === 'other route') loc.pathname = '/other';
    const nav = name === 'no clipboard' ? {} : {clipboard: {writeText() {
        attempts++;
        return name === 'permission denied' ? Promise.reject(Error()) : Promise.resolve();
    }}};
    class TestParams {
        get() { return name === 'invalid value' ? 'bad' : 'MAIDTEST'; }
    }
    const clock = {now: () => now};
    for (let i = 0; i < 2; i++) install(win, doc, loc, nav, clock, TestParams, () => {});
    const image = {tagName: name === 'same canvas' ? 'CANVAS' : name === 'ordinary element' ? 'DIV' : 'IMG'};
    function event(target = image, x = 0, y = 0) {
        return {target, isTrusted: name !== 'untrusted', cancelable: true,
            preventDefault() {}, stopPropagation() {}, touches: [],
            changedTouches: [{clientX: x, clientY: y}]};
    }
    if (name === 'desktop double click') {
        listeners.dblclick(event());
    } else {
        const first = event();
        if (name === 'two fingers') first.touches.push({});
        listeners.touchend?.(first);
        now += name === '380 ms' ? 380 : name === '381 ms' ? 381 : 200;
        if (name === 'cancel') listeners.touchcancel();
        if (name === 'page change') listeners.pagehide();
        if (name === 'origin changed') loc.origin += '.invalid';
        if (name === 'non-target between taps') listeners.touchend(event({tagName: 'DIV'}));
        const second = event(name.startsWith('adjacent') ? {...image} : image,
            name === '60 px horizontal' ? 60 : 40, name === '60 px vertical' ? 60 : 0);
        if (name !== 'single tap') listeners.touchend?.(second);
        if (name.endsWith('plus double click')) listeners.dblclick(second);
    }
    await Promise.resolve();
    const denied = ['permission denied', 'no clipboard'].includes(name);
    const message = denied ? '当前浏览器未允许复制' : expected ? '已复制登录 ID' : '';
    if (attempts !== expected || notices.join('|') !== message) throw Error('FAILED: ' + name);
}
console.log(cases.length + ' gesture checks passed');
