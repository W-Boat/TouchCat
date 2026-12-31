// TouchCat's offline adapter for the CatCursorNew editor. Android owns all
// navigation, controls, touch input and presentation. The DOM stays offscreen.
(() => {
    const host = window.TouchCatStudio;
    if (!host) return;
    document.querySelector('main').hidden = true;
    const canvases = [C,S,A];
    let stage = 0, sending = false, again = false;
    // Read the bitmap itself, independent of WebView layout and compositing. Keep
    // one encode in flight and coalesce drag updates to the latest painted state.
    function sendFrame() {
        if (stage < 0 || !source || openingImage) return;
        if (sending) { again = true; return; }
        sending = true;
        setTimeout(async () => {
            again = false;
            const index = stage, token = sourceToken, canvas = canvases[index];
            try {
                if (!canvas || openingImage || (index !== 0 && (!baked || dirty))) return;
                const format = index === 2 ? 'image/png' : 'image/jpeg';
                const blob = await new Promise(resolve => canvas.toBlob(resolve, format, .95));
                const data = blob ? await new Promise((resolve,reject) => {
                    const reader = new FileReader();
                    reader.onload = () => resolve(reader.result);
                    reader.onerror = reject;
                    reader.readAsDataURL(blob);
                }) : canvas.toDataURL(format, .95);
                if (token === sourceToken && index === stage) host.frame(index,token,data.split(',')[1]);
            } catch (_) { host.failed(); }
            finally {
                sending = false;
                if (again) sendFrame();
            }
        }, 0);
    }
    window.coatDrawing = () => { if (stage === 0) sendFrame(); };
    function showStage(next) {
        stage = next;
        sendFrame();
    }
    function touch(value) {
        if (value === 'cancel') {
            ed.touches.clear(); ed.g = ed.pinch = ed.hover = null; ed.noTap = false;
            if (source) editorDraw();
            return;
        }
        if (stage !== 0 || !source || openingImage) return;
        const [action,id,x,y] = value.split(',');
        const e = {pointerType:'touch', pointerId:+id, button:0, preventDefault(){},
                   coatPoint:[+x*C.width,+y*C.height]};
        if (action === 'down') editorStart(e);
        else if (action === 'move') editorMove(e);
        else if (action === 'up') { editorEnd(e); ed.hover = null; }
    }
    let lastState, sentSkin, sentEyes, generation = 0, scheduled = false;
    function publish() {
        scheduled = false;
        const empty = !!source && !!ed.mask && !ed.selected;
        const valid = !empty && !!baked && !dirty && !$('save').disabled && !openingImage;
        const eyes = [hex(finalEye(0)),hex(finalEye(1))];
        const error = $('status').classList.contains('warn') && !valid && !empty;
        const changed = valid && (baked !== sentSkin || eyes.join('') !== sentEyes);
        if (changed) {
            sentSkin = baked;
            sentEyes = eyes.join('');
            generation++;
        }
        const state = JSON.stringify({source:!!source, sourceToken, opening:!!openingImage, empty, valid, generation, error, sampleId, mode, marks,
            op:ed.op, undo:ed.past.length>0, redo:ed.future.length>0, brush:+$('brushSize').value,
            mask:$('maskMode').value, strength:+$('strength').value, levels:+$('levels').value,
            sharpness:+$('sharpness').value, removeFeatures, enhance, eyes, zoom:Math.round(ed.zoom*100)});
        if (state !== lastState) { lastState = state; host.state(state); }
        if (changed) {
            sendFrame();
            const id = generation, token = sourceToken;
            const reader = new FileReader();
            reader.onload = () => {
                if (id === generation && token === sourceToken && !dirty) host.preview(id, String(reader.result).split(',')[1]);
            };
            reader.readAsDataURL(new Blob([skinBytes()]));
        }
    }
    function schedule() {
        if (!scheduled) { scheduled = true; setTimeout(publish, 0); }
    }
    const observer = new MutationObserver(schedule);
    for (const id of ['status','save','undo','redo','zoomValue','eyeStatus','showmarks','hint','selMeter']) {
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
        if (key === 'coat') { ed.coat = Number(value); return; }
        if (key === 'stage') { showStage(Number(value)); return; }
        if (key === 'touch') { touch(value); return; }
        if (key === 'photo') { lastRange = ''; openPhoto(); return; }
        if (key === 'sample') { lastRange = ''; example(+value); return; }
        if (!source || openingImage) return;
        if (key === 'apply') {
            if (+value === generation && baked && ed.selected && !dirty && !ed.g && !$('save').disabled) host.confirm(generation);
            return;
        }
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
