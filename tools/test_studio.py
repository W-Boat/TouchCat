"""Offline photo studio smoke test. Run with Python Playwright and its Chromium installed."""

from pathlib import Path
from playwright.sync_api import sync_playwright


ASSETS = Path(__file__).resolve().parents[1] / 'app/src/main/assets'
BRIDGE = '''() => {
    window.confirmed = [];
    window.failures = 0;
    window.TouchCatStudio = {
        state: json => window.state = JSON.parse(json),
        frame: (stage, token, data) => window.frameData = {stage, token, size:data.length},
        preview: (id, data) => window.skin = {id, size:data.length, header:atob(data.slice(0, 24)).slice(0, 8)},
        takePhoto: () => window.photo,
        confirm: id => window.confirmed.push(id),
        failed: () => ++window.failures
    };
}'''


def exercise(page):
    errors = []
    page.on('pageerror', lambda e: errors.append(str(e)))
    page.route('**/*', lambda route: route.abort())
    js = page.evaluate
    js(BRIDGE)
    page.set_content((ASSETS / 'PhotoCoatStudio.html').read_text('utf-8').replace(
        '/* TOUCHCAT_MOBILE */', (ASSETS / 'CoatCanvas.js').read_text('utf-8')))

    def command(key, value=''):
        js('args => window.coatCommand(...args)', [key, str(value)])

    def wait(condition):
        try:
            # Playwright's wait_for_function uses eval, disallowed by the editor's CSP.
            js('''() => new Promise((resolve, reject) => {
                const deadline = performance.now() + 12000;
                function poll() {
                    if (''' + condition + ''') return resolve();
                    if (performance.now() > deadline) return reject(Error('Studio timeout'));
                    setTimeout(poll, 40);
                }
                poll();
            })''')
        except Exception:
            print(errors, js('[window.state, window.skin, window.frameData, document.getElementById("status").textContent]'))
            raise

    def valid():
        wait('window.state?.valid && !dirty && window.skin?.id === window.state.generation')
        output = js('window.skin')
        assert output['size'] == 393260 and output['header'] == 'CATUV101'
        return output['id']

    def blank(sample):
        wait(f'window.state.sampleId === {sample} && !window.state.opening && window.state.empty && '
             'window.frameData?.token === window.state.sourceToken && window.frameData.stage === 0')
        assert js('!window.state.undo && !window.state.redo && !window.state.valid && !window.state.error && '
                  'window.state.zoom === 100 && mode === "brush" && ed.op === "add" && !ed.ops.length && '
                  '!ed.mask.some(Boolean) && !ed.ink.some(Boolean) && !ed.selected && !baked && !analysis')

    def draw(mode):
        command('mode', mode)
        for part in ['down,1,0.32,0.28', 'move,1,0.51,0.55', 'up,1,0.65,0.78']:
            command('touch', part)

    first = valid()
    command('apply', first)
    assert js('window.confirmed') == [first]
    draw('body')
    command('eye0', '#0044ff')
    command('subSel')
    draw('brush')
    js("$('zoomIn').click()")
    assert js('ed.ops.length && ed.past.length && ed.zoom > 1')
    command('sample', 1)
    blank(1)
    command('apply', first)
    command('undo')
    assert js('window.confirmed') == [first]
    assert js('!manual[0] && !boxes.bodyBox && !ed.past.length')
    command('autoSel')
    second = valid()
    assert second > first
    command('undo')
    wait('window.state.empty && window.state.redo && !ed.selected')
    command('redo')
    assert valid() > second
    command('blankSel')
    wait('window.state.empty && window.state.undo && !window.state.valid')
    draw('brush')
    valid()
    print('Sample replacement, empty apply, automatic selection, undo, redo and repaint passed')

    # Simulate the exact base64 PNG that the private Android bridge supplies.
    js('''() => {
        const canvas = document.createElement('canvas');
        canvas.width = 400; canvas.height = 300;
        const g = canvas.getContext('2d');
        g.fillStyle = '#dff0fa'; g.fillRect(0,0,400,300);
        g.fillStyle = '#b03d10'; g.fillRect(80,40,240,220);
        window.photo = canvas.toDataURL().split(',')[1];
    }''')
    command('coat', 14)
    command('photo')
    blank(-1)
    masks = set()
    for coat in (2, 10, 14, 15, 16, 17):
        command('coat', coat)
        draw('catface')
        area = js('ed.selected')
        assert area > 500 and area not in masks
        masks.add(area)
        command('coat', 12)
        assert js('ed.selected') == area
        command('blankSel')
        assert js('!ed.selected')
    command('maskMode', 'crop')
    valid()
    draw('body')
    before = valid()
    snapshot = '[ed.selected, ed.past.length, boxes.bodyBox, source.width, source.height]'
    previous = js(snapshot)
    js("window.photo = 'broken'")
    command('photo')
    wait('window.failures === 1')
    assert valid() > before and js(snapshot) == previous
    command('apply', before)
    assert js('window.confirmed') == [first]
    print('PNG, six face masks, species changes, failed import and stale preview rejection passed')

    # Replace the photo with queued edits and two overlapping loads.
    js("() => {coatCommand('strength','42'); coatCommand('sample','0'); coatCommand('sample','2')}")
    blank(2)
    command('autoSel')
    command('generate')
    wait('!!coatRun || window.state.valid')
    command('sample', 0)
    blank(0)
    wait('!coatRun && !coatNext && !ed.timer')
    blank(0)
    assert not errors, errors
    assert js('window.failures') == 1
    print('Rapid changes and cancellation of pending textures passed')


if __name__ == '__main__':
    with sync_playwright() as runtime:
        browser = runtime.chromium.launch(headless=True)
        try:
            exercise(browser.new_page(offline=True))
        finally:
            browser.close()
