// TouchCat's offline adapter for the CatCursorNew editor. Android owns all
// navigation and controls. Only the actual source and texture canvases are shown.
(() => {
    const host = window.TouchCatStudio;
    if (!host) return;
    const style = document.createElement('style');
    // The WebView can be loaded before Compose has measured it. Let the viewport
    // size the canvas continuously, including after returning from DocumentsUI.
    style.textContent = `html,body{width:100%;height:100%;background:transparent!important;
        padding:0!important;margin:0!important;overflow:hidden;overscroll-behavior:none}
        body>main,body>header,body>footer{display:none!important}
        body>canvas{position:absolute;left:0;top:0;right:0;bottom:0;margin:auto;
        width:100%;height:100%;max-width:133.333333vh;max-height:75vw;touch-action:none;
        border:0;border-radius:0;box-shadow:none;background:transparent}
        body>canvas#atlas{max-width:150vh;max-height:66.666667vw}`;
    document.head.append(style);
    const canvases = [C,S,A];
    canvases.forEach(canvas => {
        document.body.append(canvas);
        canvas.removeAttribute('aria-label');
    });
    let stage = 0, pendingDraw = 0;
    function redraw() {
        if (pendingDraw || document.hidden) return;
        pendingDraw = requestAnimationFrame(() => {
            pendingDraw = 0;
            if (stage === 0) editorDraw();
            else if (stage === 1) drawStyled();
            else if (stage === 2 && baked) ax.putImageData(new ImageData(baked.data, baked.width, baked.height), 0, 0);
        });
    }
    function showStage(next) {
        stage = next;
        canvases.forEach((canvas,i) => { canvas.hidden = i !== stage; });
        redraw();
    }
    window.addEventListener('resize', redraw);
    document.addEventListener('visibilitychange', redraw);
    showStage(0);
    let lastState, sentSkin, sentEyes, generation = 0, scheduled = false;
    function publish() {
        scheduled = false;
        const valid = !!baked && !dirty && !$('save').disabled && !openingImage;
        const eyes = [hex(finalEye(0)),hex(finalEye(1))];
        const error = $('status').classList.contains('warn') && !valid;
        const changed = valid && (baked !== sentSkin || eyes.join('') !== sentEyes);
        if (changed) {
            sentSkin = baked;
            sentEyes = eyes.join('');
            generation++;
        }
        const state = JSON.stringify({source:!!source, opening:!!openingImage, valid, generation, error, sampleId, mode, marks,
            op:ed.op, undo:ed.past.length>0, redo:ed.future.length>0, brush:+$('brushSize').value,
            mask:$('maskMode').value, strength:+$('strength').value, levels:+$('levels').value,
            sharpness:+$('sharpness').value, removeFeatures, enhance, eyes, zoom:Math.round(ed.zoom*100)});
        if (state !== lastState) { lastState = state; host.state(state); }
        if (changed) {
            const id = generation;
            const reader = new FileReader();
            reader.onload = () => {
                if (id === generation) host.preview(id, String(reader.result).split(',')[1]);
            };
            reader.readAsDataURL(new Blob([skinBytes()]));
        }
    }
    function schedule() {
        if (!scheduled) { scheduled = true; requestAnimationFrame(publish); }
    }
    const observer = new MutationObserver(schedule);
    for (const id of ['status','save','undo','redo','zoomValue','eyeStatus','showmarks','hint']) {
        observer.observe($(id), {attributes:true, childList:true, subtree:true});
    }
    async function openPhoto() {
        const t = beginOpeningImage('Photo');
        try {
            const uri = 'data:image/png;base64,' + host.takePhoto();
            await useImage(await loadImage(uri), 'Photo', -1, t);
        } catch (_) { await failedOpeningImage(t, ''); host.failed(); }
    }
    let lastRange = '', lastTime = 0;
    window.coatCommand = (key, value) => {
        if (key === 'stage') { showStage(Number(value)); return; }
        if (key === 'photo') { openPhoto(); return; }
        if (key === 'sample') { example(+value); return; }
        if (!source || openingImage) return;
        if (key === 'mode') editorMode(value);
        else if (key === 'maskMode') { $(key).value = value; $(key).onchange(); }
        else if (key === 'brushSize') { $(key).value = value; $(key).oninput(); }
        else if (['strength','sharpness','levels','eye0','eye1'].includes(key)) {
            const now = performance.now();
            if (key === 'levels' || key !== lastRange || now - lastTime > 450) histPush(snapshotEd());
            lastRange = key; lastTime = now;
            if (key.startsWith('eye')) {
                const i = +key[3];
                manual[i] = value === 'auto' ? null : rgb(value);
                refreshEyes();
            } else {
                $(key).value = value;
                if (key === 'levels') $(key).onchange(); else $(key).oninput();
            }
        } else if (['undo','redo','reset','addSel','subSel','fitView','blankSel','autoSel','clearpart',
                    'showmarks','withoutFeatures','enhance','eyeAuto','generate'].includes(key)) {
            lastRange = '';
            $(key).click();
        }
        schedule();
    };
    schedule();
})();
