"""Run only on the disposable API 35 CI emulator. Exercise the signed package, with no test hooks."""
import json, os, pathlib, re, struct, subprocess, sys, time, xml.etree.ElementTree as ET
from PIL import Image

out = pathlib.Path('reports')
out.mkdir(exist_ok=True)
pkg = 'io.github.wboat.touchcat'

def adb(*args):
    return subprocess.check_output(['adb', *map(str, args)], timeout=35)

def sh(*args):
    return adb('shell', *args).decode().strip()

def capture(name, delay=1.5):
    time.sleep(delay)
    (out / (name + '.png')).write_bytes(adb('exec-out', 'screencap', '-p'))

def selection_edge(name):
    # The fixture's first line has a teal native selection highlight. Only retry
    # when the OS itself did not extend the word, independently of the overlay.
    with Image.open(out / (name + '.png')) as screen:
        line = screen.convert('RGB').crop((0,540,1080,610))
        return max((i % line.width for i,(r,g,b) in enumerate(line.getdata())
                    if 115 < r < 201 and 185 < g < 224 and g-r > 31 and abs(g-b) < 23),default=0)

def capture_selection():
    # A single PNG encode can outlast the entire ball animation on a busy runner.
    # Capture raw frames on-device after one gesture, before transferring any data.
    samples = [f'/data/local/tmp/selection-{i}.raw' for i in range(7)]
    # A stationary long press has no MOVE stream. Keep the reader free to answer
    # the character-location query while Android opens its text selection toolbar.
    elapsed = sh('input touchscreen motionevent DOWN 265 559; sleep .76; '
                 'input touchscreen motionevent UP 265 559; ' +
                 '; sleep .13; '.join('cat /proc/uptime; screencap ' + f for f in samples))
    print('Selection capture times', elapsed.splitlines(), flush=True)
    used = False
    for frame, path in enumerate(samples):
        screen = raw_screen(path)
        screen.save(out / f'selection-frame-{frame}.png')
        area = screen.crop((0,680,1080,985))
        gold = sum(1 for r,g,b in area.getdata() if r >= 165 and 31 < r-g < 51 and g-b > 76 and 105 < g < 211)
        edge = selection_edge(f'selection-frame-{frame}')
        print('Selection sample', frame, 'edge', edge, 'yarn', gold, flush=True)
        if not used and gold > 600 and 350 <= edge <= 450:
            screen.save(out / 'reader-selection.png')
            used = True
    if not used:
        print(sh('logcat','-d','-t','350','-s','Choreographer:I','InputDispatcher:W',
                 'AccessibilityInteractionClient:W','TextClassifier:W')[-1600:], flush=True)
    assert used, 'No yarn in any first-word selection frame'

def ball(name):
    with Image.open(out/('reader-'+name+'.png')) as image:
        xs = [i % image.width for i,(r,g,b) in enumerate(image.convert('RGB').getdata())
              if r >= 165 and 31 < r-g < 51 and g-b > 76 and 105 < g < 211]
    return len(xs), sum(xs)//max(1,len(xs))

def guest_selection():
    # Only the ball can be tracked by colour with multiple orange pets on screen.
    # Use CheckMotion's exact colour bounds, movement and release thresholds.
    start, end, release = map(ball, ('selection','range','release'))
    print('Selection with visitors',start,end,release,flush=True)
    assert start[0] > 600 and end[0] > 600 and end[1] - start[1] > 130 and release[0] < 400

def capture_range(attempt, first, initial_x):
    # The shell's swipe command can flood a software-rendered emulator with MOVE
    # events. Drag the actual handle in steps, sampling at the end of the drag
    # before lifting, then take the same four release samples in the same shell.
    paths = [f'/data/local/tmp/range-{i}.raw' for i in range(5)]
    step = (950 + attempt * 250) / 5000
    drag = ['input touchscreen motionevent DOWN 414 620']
    for x in (490, 590, 690, 790, 882):
        drag.append(f'sleep {step:.2f}; input touchscreen motionevent MOVE {x} 615')
    drag.extend([f'cat /proc/uptime; screencap {paths[0]}', 'input touchscreen motionevent UP 882 615', 'sleep .12'])
    elapsed = sh('; '.join(drag) + '; ' + '; sleep .18; '.join('cat /proc/uptime; screencap '+p for p in paths[1:]))
    print('Range capture times', elapsed.splitlines(), flush=True)
    edge = 0
    for i,path in enumerate(paths):
        name = f'range-{attempt}-{i}'
        frame = raw_screen(path)
        frame.save(out/f'reader-{name}.png')
        right = selection_edge('reader-'+name)
        edge = max(edge,right)
        pixels,x = ball(name)
        print('Range sample',attempt,i,right,pixels,x,flush=True)
        if right-first>150 and pixels>600 and x-initial_x>130:
            frame.save(out/'reader-range.png')
            return right
    assert edge-first<=150, 'Yarn did not move with the extended native selection'
    return edge

def reader_selection():
    capture_selection()
    first = selection_edge('reader-selection')
    assert 350 <= first <= 450, 'Reader did not select the first word'
    initial_x = ball('selection')[1]
    # Only retry if Android itself did not extend the selection.
    for attempt in range(3):
        time.sleep(1)
        edge = capture_range(attempt,first,initial_x)
        print('Reader selection edges',first,edge,flush=True)
        if edge-first>150: break
    assert edge-first>150, 'Reader did not extend its native selection'
    capture('reader-release',2.25)

def find(label, scroll=False, description_only=False):
    tree = ET.Element('hierarchy')
    for attempt in range(11 if scroll else 6):
        time.sleep(.7)
        # A null root can leave the previous screen's XML in place, e.g. while
        # the IME is opening. Never tap a control from the stale hierarchy.
        if '/sdcard/ui.xml' not in sh('uiautomator', 'dump', '/sdcard/ui.xml'):
            continue
        tree = ET.fromstring(sh('cat', '/sdcard/ui.xml'))
        # Do not dismiss an ANR from the app under test. The AVD's launcher can
        # stall on first boot when changing the display density. 'Wait' opens
        # the same dialog again and may eat the tap that would open a menu.
        if any(n.get('text') == "Quickstep isn't responding" for n in tree.iter('node')):
            close = next(n for n in tree.iter('node') if n.get('text') == 'Close app')
            x,y,r,b = map(int, re.findall(r'\d+',close.get('bounds')))
            print('Closing unresponsive emulator launcher',flush=True)
            sh('input','tap',(x+r)//2,(y+b)//2)
            time.sleep(2)
            if label=='Follow across apps (Beta)':
                # The menu may have been closed by the system dialog. Inspect it
                # again before taking any further action, while still in setup.
                sh('uiautomator','dump','/sdcard/ui.xml')
                fresh = ET.fromstring(sh('cat','/sdcard/ui.xml'))
                labels = {n.get('text') for n in fresh.iter('node')}
                if 'Follow mode' in labels and label not in labels: tap('Follow mode')
            continue
        if any(n.get('text') == 'Viewing full screen' for n in tree.iter('node')):
            got = next(n for n in tree.iter('node') if n.get('text') == 'Got it')
            x,y,r,b = map(int, re.findall(r'\d+',got.get('bounds')))
            sh('input','tap',(x+r)//2,(y+b)//2)
            continue
        for node in tree.iter('node'):
            desc = node.get('content-desc', '')
            # DocumentsUI's grid uses a single description with the name, size and
            # date. Never select the separate preview action or a partial filename.
            file_tile = (node.get('package', '').endswith('.documentsui') and
                         label.endswith(('.png', '.json')) and desc.startswith(label + ', '))
            if file_tile or desc == label or (not description_only and node.get('text','').casefold() == label.casefold()):
                x,y,r,b = map(int, re.findall(r'\d+',node.get('bounds')))
                if r > x and b-y > 18 and b < 2110:
                    return (x+r)//2, (y+b)//2
        if scroll and attempt: sh('input','swipe',800,1670,800,820,350)
    print([n.get('text') or n.get('content-desc') for n in tree.iter('node') if n.get('text') or n.get('content-desc')])
    raise AssertionError(label)

def tap(label, scroll=False, description_only=False):
    xy = find(label,scroll,description_only)
    print(label,xy,flush=True)
    sh('input','tap',*xy)

def cross_app_start():
    # While disconnected the home switch opens setup, even after a previous
    # start. Locate its fixed bottom action before enabling accessibility:
    # UIAutomator would otherwise suspend the service we are testing.
    tap('Floating pet')
    find('Accessibility service')
    return find('Start floating pet')

def restart_settings():
    sh('settings','put','secure','enabled_accessibility_services','null')
    sh('am','force-stop',pkg)
    sh('am','start','-W','-n',pkg+'/.MainActivity')
    time.sleep(2)

def adjust_preview(name, end):
    # The expanded slider is the first slider on this screen. Verify the displayed
    # percentage changes, even if the regular appearance section is also visible.
    def slider():
        time.sleep(.8)
        sh('uiautomator', 'dump', '/sdcard/ui.xml')
        nodes = list(ET.fromstring(sh('cat','/sdcard/ui.xml')).iter('node'))
        items = [n for n in nodes if n.get('content-desc','').startswith(name) and
                 '%' in n.get('content-desc','') and n.get('bounds')]
        if not items:
            items = [n for n in nodes if n.get('class') == 'android.widget.SeekBar']
        assert items, [(n.get('text'),n.get('content-desc')) for n in nodes]
        x,y,r,b = map(int, re.findall(r'\d+', items[0].get('bounds')))
        assert y < 1150 and r-x > 420, (name, x,y,r,b)
        pct = next(n.get('text') for n in nodes if re.fullmatch(r'\d+%',n.get('text','')))
        return x,(y+b)//2,r,pct
    left,y,right,before = slider()
    sh('input','swipe',(left+right)//2,y,round(left+(right-left)*end),y,370)
    after = slider()[3]
    print('Preview',name,before,after,flush=True)
    assert after != before and 10 <= int(after[:-1]) <= 180

def diagnostics():
    restart_settings()
    tap('Settings')
    tap('React to blank areas', True)
    tap('Follow diagnostics', True)
    tap('Show pointer', True)
    tap('Home')
    toggle = cross_app_start()
    sh('settings','put','secure','enabled_accessibility_services',pkg+'/.overlay.ScrollFollowService')
    sh('settings','put','secure','accessibility_enabled',1)
    time.sleep(3)
    sh('input','tap',*toggle)
    capture('debug-home')
    sh('am','force-stop','io.github.wboat.followfixture')
    sh('am','start','-W','-n','io.github.wboat.followfixture/.Reader')
    time.sleep(3)
    windows = sh('dumpsys','window','windows')
    assert 'TouchCat diagnostics' in windows, 'No separate diagnostics window'
    sh('input tap 820 250; sleep .3; screencap /data/local/tmp/marker-0.raw; '
       'sleep .45; screencap /data/local/tmp/marker-1.raw; sleep .45; screencap /data/local/tmp/marker-2.raw')
    for i in range(3):
        frame = raw_screen(f'/data/local/tmp/marker-{i}.raw')
        frame.save(out/f'debug-sample-{i}.png')
        pixels = frame.crop((605,140,1040,410))
        green = sum(g-r>52 and g-b>26 for r,g,b in pixels.getdata())
        print('Debug target marker pixels', green, flush=True)
        if green>850:
            frame.save(out/'debug-button.png')
            break
    else:
        raise AssertionError('No accessibility target at upper control')
    sh('input','tap',874,1855)
    capture('debug-slider',.45)
    sh('input','tap',250,1620)
    capture('debug-lower',.8)
    time.sleep(.8)
    sh('input','tap',545,1490)
    capture('debug-blank',.5)
    time.sleep(.75)
    sh('input','swipe',265,559,265,559,760)
    capture('debug-selection',.38)
    sh('input','keyevent','BACK')
    time.sleep(.75)
    sh('input','swipe',765,1700,765,480,800)
    capture('debug-scroll',.38)
    assert sh('settings','get','secure','touch_exploration_enabled') != '1'
    if 'follow' in sys.argv:
        sh('am','force-stop','io.github.wboat.followfixture')
        sh('am','start','-W','-n','io.github.wboat.followfixture/.Reader')
        time.sleep(1.2)
        with subprocess.Popen(['adb','shell','screenrecord','--size','720x1440','--bit-rate','3500000',
                               '--time-limit','17','/sdcard/diagnostics.mp4']) as video:
            time.sleep(1)
            sh('input','tap',820,250)
            time.sleep(1.65)
            sh('input','tap',250,1620)
            time.sleep(1.8)
            sh('input','tap',545,1490)
            time.sleep(1.7)
            sh('input','swipe',265,559,265,559,760)
            time.sleep(.7)
            sh('input','swipe',414,620,843,615,725)
            time.sleep(1.25)
            sh('input','keyevent','BACK')
            time.sleep(.65)
            sh('input','swipe',775,1690,775,470,1350)
            time.sleep(.75)
            sh('input','swipe',775,470,775,1730,1350)
            assert video.wait(timeout=24) == 0
            adb('pull','/sdcard/diagnostics.mp4',out/'diagnostics.mp4')

def recents(excluded):
    time.sleep(.8)
    intents = [line for line in sh('dumpsys','activity','recents').splitlines()
               if 'flg=' in line and 'cmp=' + pkg + '/' in line]
    print('Recents intent', intents[:1], flush=True)
    assert intents and bool(int(re.search(r'flg=(0x[0-9a-f]+)',intents[0]).group(1),16) & 0x800000) == excluded

def raw_screen(path):
    raw = adb('exec-out','cat',path)
    w,h,fmt=struct.unpack_from('<III',raw)
    assert (w,h)==(1080,2160) and fmt in (1,2) and len(raw)-w*h*4 in (12,16)
    return Image.frombytes('RGBA',(w,h),raw[-w*h*4:]).convert('RGB')

def swipe_live(name, x, y, end_y):
    # The emulator can spend seconds compressing a PNG. Capture raw pixels between
    # two checks for finger-down, then encode on the host after input completes.
    sh(f'input swipe {x} {y} {x} {end_y} 4200 & drag=$!; sleep 1.70; '
       'kill -0 "$drag" && screencap /data/local/tmp/during.raw && kill -0 "$drag" && wait "$drag"')
    raw_screen('/data/local/tmp/during.raw').save(out/(name+'-during.png'))
    capture(name+'-end',.78)

def installed_wallpaper(wide=False, record=False):
    # Only the ephemeral CI emulator has a disposable home screen. Some system
    # images omit the picker altogether. Record that distinction in the logs.
    assert os.environ.get('GITHUB_ACTIONS') == 'true' and sh('getprop','ro.hardware') in ('ranchu', 'goldfish')
    action = 'android.service.wallpaper.CHANGE_LIVE_WALLPAPER'
    picker = sh('cmd','package','resolve-activity','--brief','-a',action)
    print('Wallpaper picker', picker, flush=True)
    if not picker or 'No activity' in picker:
        assert not wide and not record, 'Missing live wallpaper chooser'
        print('Wallpaper picker unavailable on this image',flush=True)
        return
    sh('input','swipe',750,420,750,1900,260)
    tap('Choose live wallpaper',True)
    capture('12-wallpaper-chooser',2)
    def applied():
        return any('CatWallpaper' in line and pkg in line and 'Component' in line
                   for line in sh('dumpsys','wallpaper').splitlines())
    for step in range(4):
        if applied(): break
        sh('uiautomator','dump','/sdcard/ui.xml')
        tree = ET.fromstring(sh('cat','/sdcard/ui.xml'))
        options = [(n.get('text') or n.get('content-desc') or '',n) for n in tree.iter('node')]
        print('Wallpaper chooser',step,[s for s,_ in options if s][:15],flush=True)
        item = next((n for label in ('home screen','set wallpaper','apply','set','home screen and lock screen')
                     for text,n in options if text.strip().lower()==label and n.get('enabled')=='true'),None)
        if item is None:
            capture('12-wallpaper-other-picker',.25)
            assert not wide and not record, 'Unrecognized wallpaper picker'
            print('Wallpaper picker requires manual confirmation on this image',flush=True)
            return
        x,y,r,b = map(int,re.findall(r'\d+',item.get('bounds')))
        sh('input','tap',(x+r)//2,(y+b)//2)
        time.sleep(2)
    assert applied(), 'Live wallpaper not installed'
    if record:
        # Some images leave the chooser above the launcher after applying.
        sh('input','keyevent','HOME')
        time.sleep(3)
        sh('input','keyevent','HOME')
        capture('launcher',2)
        focus = sh('dumpsys','window')
        assert any('mCurrentFocus=' in line and 'launcher' in line.lower() for line in focus.splitlines())
        return
    def launcher(name):
        # The launcher can show its transition snapshot until the first frame
        # reaches SurfaceFlinger. Wait for actual photo pixels on this visit.
        start = time.monotonic()
        for attempt in range(8):
            capture(name,1.25 if not attempt else .65)
            with Image.open(out/(name+'.png')) as shot:
                patch = shot.convert('RGB').crop((180,500,900,1420)).resize((36,46))
                if wide:
                    good = sum(any(max(abs(a-b) for a,b in zip(rgb,color)) < 24 for color in STRIPES)
                               for rgb in patch.getdata())
                else:
                    good = sum(g-r>18 and g-b>25 for r,g,b in patch.getdata())
                if good > 420:
                    print('Wallpaper ready',name,round(time.monotonic()-start,2),'seconds',flush=True)
                    return
        raise AssertionError('First launcher visit never displayed the selected wallpaper: '+name)
    sh('input','keyevent','HOME')
    launcher('12-wallpaper-home')
    sh('am','start','-W','-n',pkg+'/.MainActivity')
    time.sleep(1)
    sh('input','swipe',750,420,750,1900,260)
    tap('Follow mode')
    tap('Drag the pet')
    capture('12-mode-changed',.8)
    sh('input','keyevent','HOME')
    launcher('12-wallpaper-retained')
    assert applied(), 'Switching mode replaced the live wallpaper'
    # The selected garden photo must fill the launcher in both captures. A
    # detached cat and a flat fallback wallpaper would lose the green lawn.
    for name in ('12-wallpaper-home','12-wallpaper-retained'):
        with Image.open(out/(name+'.png')) as shot:
            if wide:
                samples = shot.convert('RGB').crop((180,500,900,1420)).getdata()
                matched = sum(any(max(abs(a-b) for a,b in zip(rgb,color)) < 24 for color in STRIPES) for rgb in samples)
                print('Wallpaper panorama',name,matched,flush=True)
                assert matched > 200000, 'Panorama missing from launcher'
                continue
            lawn = sum(g-r>18 and g-b>25 for r,g,b in shot.convert('RGB').crop((180,500,900,1420)).getdata())
            print('Wallpaper garden',name,lawn,flush=True)
            assert lawn>120000, 'Missing custom wallpaper after returning home'

def name_character(title, name, erase=0):
    field = None
    for _ in range(4):
        time.sleep(.7)
        if '/sdcard/ui.xml' not in sh('uiautomator','dump','/sdcard/ui.xml'):
            continue
        tree = ET.fromstring(sh('cat','/sdcard/ui.xml'))
        field = next((n for n in tree.iter('node') if n.get('class') == 'android.widget.EditText'),None)
        if field is not None: break
    assert field is not None, 'No character name field'
    x,y,r,b = map(int,re.findall(r'\d+',field.get('bounds')))
    sh('input','tap',(x+r)//2,(y+b)//2)
    time.sleep(1.5)
    if erase:
        sh('input','keyevent','KEYCODE_MOVE_END')
        for _ in range(erase):
            sh('input','keyevent','KEYCODE_DEL')
            time.sleep(.25)
    # Give the IME a separate dispatch for every letter. Confirm the full string
    # before submitting; do not save partially entered data on a slow emulator.
    for char in name:
        sh('input','text',char)
        time.sleep(.35)
    find(name)
    if 'mInputShown=true' in sh('dumpsys','input_method'):
        sh('input','keyevent','BACK')
        time.sleep(1)
    tap(title,description_only=True)
    find('Manage '+name)

def upgrade():
    assert os.environ.get('GITHUB_ACTIONS') == 'true' and sh('getprop','ro.hardware') in ('ranchu','goldfish')
    adb('install','-g','artifacts/previous.apk')
    sh('wm','size','1080x2160')
    sh('wm','density','360')
    time.sleep(4)
    sh('am','start','-W','-n',pkg+'/.MainActivity')
    tap('Choose a cat')
    tap('Ginger',True)
    find('Ginger',True)
    tap('Follow mode')
    tap('Live wallpaper')
    find('Choose image or video',True)
    capture('old-ginger')
    tap('Toy',True)
    tap('Red dot')
    find('Red dot')
    capture('old-toy',.5)
    # Wait for the fresh install to settle before setting the old app's permissions.
    # Record both sides. The upgrade must never regrant anything to the new build.
    def grants(phase):
        overlay = sh('appops','get',pkg,'SYSTEM_ALERT_WINDOW')
        notification = bool(re.search(r'android.permission.POST_NOTIFICATIONS: granted=true',
                                     sh('dumpsys','package',pkg)))
        print('Upgrade permissions',phase,overlay,notification,flush=True)
        with (out/'permissions.jsonl').open('a') as f:
            print(json.dumps(dict(phase=phase,overlay=overlay,notifications=notification)),file=f)
        return 'allow' in overlay.lower() and notification
    sh('appops','set',pkg,'SYSTEM_ALERT_WINDOW','allow')
    sh('am','force-stop',pkg)
    assert grants('0.7.1'), 'Previous app did not have both permissions before update'
    adb('install','-r','artifacts/TouchCat.apk')
    assert 'versionName=1.0.0' in sh('dumpsys','package',pkg)
    time.sleep(2)
    retained = grants('1.0.0')
    sh('am','start','-W','-n',pkg+'/.MainActivity')
    find('Live wallpaper')
    tap('Appearance')
    find('Ginger',True)
    capture('upgraded-ginger')
    tap('Play')
    find('Red dot',True)
    capture('upgraded-toy',.5)
    restart_settings()
    tap('Appearance')
    tap('Appearance editor',True)
    find('Category')
    capture('editor-outfit',.5)
    tap('Library')
    find('Presets')
    capture('editor-library',.5)
    tap('Save current')
    name_character('Save current','Amber')
    tap('Manage Amber')
    tap('Rename')
    name_character('Rename','Cedar',5)
    tap('Manage Cedar')
    tap('Update saved character')
    tap('Update saved character',description_only=True)
    find('Manage Cedar')
    capture('saved-character',.5)
    pack = pathlib.Path('packs/TouchCat-Pets.json')
    remote = '/sdcard/Download/' + pack.name
    adb('push',pack,remote)
    sh('am','broadcast','-a','android.intent.action.MEDIA_SCANNER_SCAN_FILE','-d','file://' + remote)
    tap('Import')
    find('Show roots')
    sh('input','keyevent','BACK')
    find('Manage Cedar')
    tap('Manage Cedar')
    tap('Delete')
    tap('Delete saved character?',description_only=True)
    find('No saved characters')
    tap('Import')
    try:
        tap(pack.name)
    except AssertionError:
        tap('Show roots')
        tap('Downloads')
        tap(pack.name)
    find('Apply character',True)
    tap('Apply character')
    tap('Add to favorites')
    find('Remove from favorites')
    capture('imported-look',.8)
    tap('Export')
    tap('SAVE')
    time.sleep(2)
    exported = out/'export.json'
    adb('pull','/sdcard/Download/TouchCat.json',exported)
    saved = json.loads(exported.read_text())
    source = json.loads(pack.read_text())
    assert saved['favorites'] == [source['characters'][0]['id']]
    assert saved['characters'] == source['characters'] and saved['format'] == source['format']
    restart_settings()
    tap('Appearance')
    tap('Appearance editor',True)
    tap('Library')
    find('Remove from favorites',True)
    capture('reopened-library',.8)
    print('Signed update, system document import/export and persisted favorite verified',flush=True)
    tap('Effects')
    capture('editor-effect',1.2)
    tap('Body')
    capture('editor-body',1.2)
    assert retained, 'Android did not preserve both permissions on update'

if 'upgrade' in sys.argv:
    with (out/'rendering.txt').open('wb') as destination:
        log = subprocess.Popen(['adb','logcat','-v','threadtime','AndroidRuntime:E','DEBUG:E','libc:F',
                                'HWUI:W','OpenGLRenderer:W','*:S'],stdout=destination)
    try:
        upgrade()
    finally:
        log.terminate()
        log.wait(timeout=8)
        if b'\tdevice' in adb('devices'):
            capture('upgrade-last',.1)
            print(sh('logcat','-d','-s','AndroidRuntime:E')[-1800:])
            sh('uiautomator','dump','/sdcard/upgrade-ui.xml')
            adb('pull','/sdcard/upgrade-ui.xml',out/'upgrade-ui.xml')
    raise SystemExit(0)

if os.environ.get('GITHUB_ACTIONS') != 'true' or sh('getprop','ro.hardware') not in ('ranchu','goldfish'):
    raise RuntimeError('Only run on the disposable Actions emulator')

if sys.argv[1] in ('live','visits','follow'):
    adb('install','-r',pathlib.Path(os.environ['RUNNER_TEMP'])/'reader/fixture.apk')
adb('install','-r','-g','artifacts/TouchCat.apk')
sh('appops','set',pkg,'SYSTEM_ALERT_WINDOW','allow')
# Avoid triggering a launcher restart during the first home-screen animation.
time.sleep(8)
sh('wm','size','1080x2160')
sh('wm','density','360')
time.sleep(4)
sh('am','start','-W','-n',pkg+'/.MainActivity')

def session_state(label, running, visible, timeout=10):
    # Avoid UIAutomator during a live accessibility session. Measure the service
    # separately from the window: while disconnected only the service should remain.
    from tools.soak import parse_services, parse_windows
    start = time.monotonic()
    while True:
        services = sh('dumpsys','activity','services',pkg)
        windows = sh('dumpsys','window','windows')
        assert 'MANAGER SERVICES' in services and 'WINDOW MANAGER WINDOWS' in windows
        records = parse_services(services,pkg)['records']
        active = [s for s in records if pkg+'.overlay.CatService' in s['classes']]
        fg = any(s['foreground'] for s in active)
        count = parse_windows(windows,pkg)['titles'].count('TouchCat')
        elapsed = time.monotonic()-start
        state = dict(step=label, elapsed=round(elapsed,2), records=len(active), foreground=fg, windows=count)
        matched = (bool(active),fg,count) == (running,running,int(visible))
        if matched or elapsed >= timeout: break
        time.sleep(.5)
    print('Session',state,flush=True)
    with (out/'sessions.jsonl').open('a') as f:
        print(json.dumps(state),file=f)
    if not matched:
        print([line.strip()[:180] for line in (services+'\n'+windows).splitlines()
               if 'ServiceRecord{' in line or 'TouchCat' in line or 'package='+pkg in line][:15],flush=True)
        raise AssertionError(label)

def start_window(check_setup=False):
    tap('Floating pet')
    if check_setup:
        find('Basic permissions')
        capture('setup',.3)
        for row in ('Battery optimization', 'Background activity and auto-start'):
            tap(row,True)
            for _ in range(16):
                if any('mCurrentFocus=' in line and 'com.android.settings/' in line
                       for line in sh('dumpsys','window').splitlines()): break
                time.sleep(.5)
            else: raise AssertionError('Android settings did not open for ' + row)
            sh('input','keyevent','BACK')
            find('Start floating pet')
            session_state('returned from ' + row,False,False)
        tap('Lock TouchCat in Recents',True)
        find('Show TouchCat in Recents')
        capture('lock-help',.3)
        tap('Show TouchCat in Recents')
        recents(True)
        tap('Show TouchCat in Recents')
        recents(False)
        sh('input','keyevent','BACK')
    tap('Start floating pet')
    time.sleep(1)
    sh('input','keyevent','HOME')
    session_state('started',True,True)

def screen_cycle(mode, disconnect=None):
    assert os.environ.get('GITHUB_ACTIONS') == 'true' and sh('getprop','ro.hardware') in ('ranchu','goldfish')
    try:
        sh('input','keyevent','KEYCODE_SLEEP')
        session_state(mode + ' screen off',True,False)
        if disconnect:
            disconnect(False)
            time.sleep(17)  # Longer than the 15 s reconnect grace period when unlocked.
            session_state(mode + ' disconnected while asleep',True,False)
    finally:
        sh('input','keyevent','KEYCODE_WAKEUP')
        sh('wm','dismiss-keyguard')
    if disconnect:
        session_state(mode + ' awaiting connection on unlock',True,False)
        disconnect(True)
    session_state(mode + ' unlocked',True,True)
    capture(mode + '-unlocked',1)
    session_state(mode + ' single window',True,True)

def recovery():
    start_window(check_setup=True)
    screen_cycle('manual')
    sh('appops','set',pkg,'SYSTEM_ALERT_WINDOW','ignore')
    session_state('permission revoked',False,False)
    sh('appops','set',pkg,'SYSTEM_ALERT_WINDOW','allow')
    time.sleep(3)
    session_state('permission restored without a start request',False,False)
    restart_settings()
    tap('Follow mode')
    tap('Follow across apps (Beta)')
    tap('Close')
    toggle = cross_app_start()
    def connect(enabled):
        sh('settings','put','secure','enabled_accessibility_services',
           pkg+'/.overlay.ScrollFollowService' if enabled else 'null')
        sh('settings','put','secure','accessibility_enabled',int(enabled))
    connect(True)
    time.sleep(3)
    sh('input','tap',*toggle)
    time.sleep(1.5)
    sh('input','keyevent','HOME')
    session_state('linked',True,True)
    screen_cycle('cross-app',connect)
    connect(False)
    session_state('disconnected',True,False,6)
    capture('short-disconnect',1)
    connect(True)
    session_state('connected again',True,True,7)
    capture('reconnected',1)
    connect(False)
    session_state('second disconnection',True,False,6)
    time.sleep(9)
    session_state('still waiting',True,False,1)
    session_state('expired',False,False,12)
    connect(True)
    time.sleep(4)
    session_state('late connection does not revive a stopped session',False,False)

def reboot_emulator():
    # Exercise Android's normal power-menu shutdown path. A low-level `adb reboot`
    # can bypass the framework shutdown broadcast entirely.
    assert os.environ.get('GITHUB_ACTIONS') == 'true' and sh('getprop','ro.hardware') in ('ranchu','goldfish')
    before = sh('cat','/proc/sys/kernel/random/boot_id')
    count = int(sh('settings','get','global','boot_count'))
    # adbd can disconnect while the framework power call is still outstanding.
    subprocess.run(['adb','shell','svc','power','reboot'],timeout=90,check=False)
    time.sleep(5)
    deadline = time.monotonic()+165
    while time.monotonic()<deadline:
        try:
            if sh('cat','/proc/sys/kernel/random/boot_id') != before and sh('getprop','sys.boot_completed') == '1':
                break
        except subprocess.CalledProcessError:
            pass  # adbd is still coming back online
        time.sleep(2)
    else:
        raise AssertionError('Emulator did not finish a new boot')
    current = int(sh('settings','get','global','boot_count'))
    print('System boot count',count,current,flush=True)
    assert current == count+1
    sh('input','keyevent','KEYCODE_WAKEUP')
    sh('wm','dismiss-keyguard')
    time.sleep(6)

def boot():
    tap('Settings')
    tap('Background operation',True,True)
    tap('Resume active pet after reboot',True)
    capture('boot-enabled',1)
    restart_settings()
    start_window()
    capture('before-boot',2)
    reboot_emulator()
    session_state('opted-in session after boot',True,True,45)
    capture('after-boot',2)
    sh('cmd','activity','stop-app',pkg)
    session_state('system stop-app',False,False)
    time.sleep(3)
    reboot_emulator()
    time.sleep(20)
    session_state('no restart after user stop',False,False)
    capture('after-stop-and-boot',1)

def follow():
    # The position check tracks the calico's orange pixels. Keep other pets out of
    # the centroid measurement. A separate run exercises selections with guests.
    tap('Play')
    if 'visits' in sys.argv:
        tap('Let friends stay',True)
        find('Let friends stay')
    else:
        tap('Invitations',True)
        tap('Manual')
        find('Manual')
    # Give the asynchronous settings writer time to persist before the cold start.
    time.sleep(.9)
    restart_settings()
    tap('Follow mode')
    tap('Follow across apps (Beta)')
    tap('Close')
    toggle = cross_app_start()
    # uiautomator dump temporarily suppresses accessibility services. Use only system
    # input and screen capture throughout the live service portion of this test.
    sh('settings','put','secure','enabled_accessibility_services',pkg+'/.overlay.ScrollFollowService')
    sh('settings','put','secure','accessibility_enabled',1)
    time.sleep(3)
    print([line[:250] for line in sh('dumpsys','accessibility').splitlines() if 'touchcat' in line.lower()][:5])
    capture('00-ready',.3)
    sh('input','tap',*toggle)
    capture('00-running')
    sh('input','tap',925,238)
    capture('01-direct')
    sh('input','swipe',760,1740,760,480,400)
    capture('03-scroll')
    sh('am','start','-W','-n','io.github.wboat.followfixture/.Reader')
    for _ in range(15):
        capture('reader-initial',.55)
        focus = sh('dumpsys','window')
        if not any('mCurrentFocus=' in line and 'followfixture' in line for line in focus.splitlines()): continue
        with Image.open(out/'reader-initial.png') as image:
            line = image.convert('L').crop((120,530,650,690))
            if sum(p > 205 for p in line.getdata()) > 30000 and sum(p < 135 for p in line.getdata()) > 1000: break
    else: raise AssertionError('Reader was not focused with visible text')
    print('Reader resumed', [line.strip() for line in sh('dumpsys','activity','activities').splitlines()
                              if 'mResumedActivity' in line or 'state=' in line and 'STOPPED' in line][:5], flush=True)
    print('Reader services', [line.strip()[:650] for line in sh('dumpsys','accessibility').splitlines()
                               if 'Bound services' in line or 'followfixture' in line][:5], flush=True)
    if 'visits' in sys.argv:
        capture('automatic-relay',26)
    sh('input','tap',820,250)
    capture('reader-wake',.45)
    capture('reader-high',1.15)
    sh('input','tap',250,1620)
    capture('reader-low',1.65)
    if 'visits' in sys.argv:
        reader_selection()
        guest_selection()
        return
    selection_error = None
    try:
        reader_selection()
    except AssertionError as error:
        # Preserve the failure while still collecting the independent scroll,
        # app switch and virtual-control screenshots for diagnosis.
        print('Reader selection failed',error,flush=True)
        selection_error = error
    sh('input','keyevent','BACK')
    time.sleep(.65)
    sh('input','tap',250,1620)
    time.sleep(.85)
    swipe_live('reader-up',765,1700,480)
    swipe_live('reader-down',765,470,1770)
    print([line[:450] for line in sh('dumpsys','accessibility').splitlines() if 'Bound services' in line])
    sh('am','start','-W','-a','android.intent.action.SHOW_ALARMS')
    # Let the fresh-install notifications snackbar leave before targeting tabs.
    capture('07-system',6)
    print([line[:450] for line in sh('dumpsys','accessibility').splitlines() if 'Bound services' in line])
    # Keep the 1.5 s assertion. Also save an earlier frame to tell apart a
    # delayed tab transition, no movement, and a subsequent pager scroll.
    sh('input tap 390 140; (sleep .55; screencap /data/local/tmp/clock-first.raw) & first=$!; '
       'sleep 1.5; screencap /data/local/tmp/clock-tab.raw; wait "$first"')
    raw_screen('/data/local/tmp/clock-tab.raw').save(out/'07-tap.png')
    raw_screen('/data/local/tmp/clock-first.raw').save(out/'07-first.png')
    sh('input','tap',865,150)
    capture('07-scroll')
    sh('input','tap',535,1950)
    capture('07-action')
    sh('am','start','-W','-a','android.settings.SETTINGS')
    capture('settings-list')
    swipe_live('settings-up',755,1680,530)
    swipe_live('settings-down',755,515,1780)
    sh('am','start','-W','-n','io.github.wboat.followfixture/.Reader')
    time.sleep(1)
    sh('input','tap',250,1620)
    capture('reader-return',1.5)
    sh('input','tap',820,1010)
    capture('reader-checked',1.5)
    sh('input','tap',820,1280)
    capture('reader-indices-up',1.25)
    sh('input','tap',820,1280)
    capture('reader-indices-down',1.25)
    assert sh('settings','get','secure','touch_exploration_enabled') != '1'
    if selection_error is not None:
        raise selection_error
    # Record the real signed overlay after the timed checks so video encoding cannot affect them.
    if 'follow' in sys.argv:
        with subprocess.Popen(['adb','shell','screenrecord','--size','720x1440','--bit-rate','3500000',
                               '--time-limit','17','/sdcard/follow.mp4']) as video:
            time.sleep(1)
            sh('input','tap',820,250)
            time.sleep(1.45)
            sh('input','swipe',265,559,265,559,760)
            time.sleep(1.55)
            sh('input','swipe',414,620,843,615,725)
            time.sleep(1.4)
            sh('input','keyevent','BACK')
            time.sleep(.4)
            sh('input','tap',250,1620)
            time.sleep(1.35)
            sh('input','swipe',775,1690,775,470,1350)
            time.sleep(.65)
            sh('input','swipe',775,470,775,1730,1350)
            if video.wait(timeout=20) == 0: adb('pull','/sdcard/follow.mp4',out/'follow.mp4')
    diagnostics()
    if 'live' in sys.argv: raise SystemExit(0)
    restart_settings()
    tap('Adjust size and opacity')
    adjust_preview('Pet size',.70)
    capture('preview-size',.7)
    tap('Opacity')
    adjust_preview('Pet opacity',.61)
    capture('preview-opacity',.7)
    tap('Close')
    tap('Choose a pet')
    capture('preview-coats',.6)
    tap('Maodie',True)
    capture('preview-maodie',.6)
    tap('Settings')
    tap('Hide TouchCat from Recents',True)
    recents(True)
    sh('input','keyevent','HOME')
    time.sleep(.8)
    sh('am','start','-W','-n',pkg+'/.MainActivity')
    tap('Settings')
    tap('Hide TouchCat from Recents',True)
    recents(False)
    tap('About TouchCat',True)
    find('Project home')
    capture('04-about')
    sh('input','keyevent','BACK')
    time.sleep(1)
    tap('Home')
    tap('Linked apps')
    tap('Deselect all')
    capture('05-none',.6)
    tap('Select all')
    capture('06-all',.6)
    sh('input','keyevent','BACK')
    time.sleep(1)
    sh('input','swipe',760,430,760,1960,240)
    find('Follow mode')

def studio():
    import base64, io
    from PIL import ImageChops, ImageStat
    # Use the CC0 sample through DocumentsUI as a real content URI.
    html = pathlib.Path('app/src/main/assets/PhotoCoatStudio.html').read_text()
    photos = json.loads(re.search(r'<script[^>]+id="payload"[^>]*>(.*?)</script>', html, re.S).group(1))['photos']
    with Image.open(io.BytesIO(base64.b64decode(photos[1].split(',',1)[1]))) as img:
        img.convert('RGB').save(out/'Chelsea.png')
    remote = '/sdcard/Download/Chelsea.png'
    adb('push',out/'Chelsea.png',remote)
    sh('am','broadcast','-a','android.intent.action.MEDIA_SCANNER_SCAN_FILE','-d','file://'+remote)
    tap('Choose a pet')
    tap('Photo coat studio')
    find('Apply coat',description_only=True)
    def panel(name):
        capture('studio-'+name,.65)
        with Image.open(out/('studio-'+name+'.png')) as pic:
            # On this fixed 1080x2160 AVD the crop excludes the app bar, tabs and card edges.
            roi = pic.convert('RGB').crop((160,245,920,865))
        print('Canvas', name, 'contrast', round(ImageStat.Stat(roi.convert('L')).stddev[0],2),flush=True)
        return roi
    initial = panel('selection')
    tap('Choose photo',description_only=True)
    try: tap('Chelsea.png')
    except AssertionError:
        tap('Show roots')
        tap('Downloads')
        tap('Chelsea.png')
    find('Apply coat',description_only=True)
    selected = panel('photo')
    find('My photo')
    tap('Subtract')
    sh('input','swipe',450,610,540,675,450)
    stroke = panel('stroke')
    tap('Undo',description_only=True)
    tap('Color')
    find('Apply coat',description_only=True)
    original = panel('original-color')
    tap('Color levels')
    tap('3 levels')
    find('Apply coat',description_only=True)
    toned = panel('color')
    tap('Texture map')
    atlas = panel('atlas')
    tap('Texture map')
    tap('Select')
    restored = panel('restored')
    for name, pic in [('sample',initial),('photo',selected),('color',toned),('atlas',atlas),('return',restored)]:
        assert ImageStat.Stat(pic.convert('L')).stddev[0] > 14, 'Empty studio canvas: '+name
    def difference(a,b):
        return ImageStat.Stat(ImageChops.difference(a,b).convert('L')).mean[0]
    assert difference(initial,selected) > 12, 'Picker did not change the photo'
    assert difference(selected,stroke) > .1, 'Brush did not update the visible mask'
    assert difference(selected,restored) < 4, 'Selection did not survive the tab change and undo'
    assert difference(selected,toned) > 6 and difference(original,toned) > .25, 'Color preview did not update'
    print('Selected photo, stroke, adjusted image and atlas pixels verified',flush=True)
    tap('Preview')
    find('Brighten eye colors')
    capture('studio-preview',1)
    tap('Rotate by 45 degrees')
    capture('studio-turned',.7)
    tap('Apply coat',description_only=True)
    find('Choose a pet')
    tap('Choose a pet')
    tap('Presets')
    tap('No preset')
    find('Choose a pet')
    restart_settings()
    tap('Appearance')
    tap('Appearance editor',True)
    tap('Body')
    find('Photo cat')
    capture('studio-reopened',.8)
    print('Photo picker, stroke, undo, levels, native preview and persisted photo after No preset verified',flush=True)

def wardrobe():
    def visits(prefix):
        tap('Call a friend')
        find('Send one friend home')
        time.sleep(1.1)
        tap('Call a friend')
        capture(prefix+'-two',1.6)
        tap('Send one friend home')
        capture(prefix+'-one',1.5)
        tap('Send one friend home')
        capture(prefix+'-none',3.2)
        find('Call a friend')
        tree = ET.fromstring(sh('cat','/sdcard/ui.xml'))
        assert not any(n.get('content-desc') == 'Send one friend home' for n in tree.iter('node'))
    # The automated UI dumps can outlast the normal 32-second visit on a loaded AVD.
    tap('Play')
    tap('Let friends stay',True)
    time.sleep(1)
    restart_settings()
    tap('Choose a pet')
    tap('Presets')
    find('No preset')
    capture('wardrobe-presets',.6)
    tap('Show hand-drawn presets')
    find('Night Flight')
    tap('Hide hand-drawn presets')
    find('Show hand-drawn presets')
    tap('Thunderstep')
    find('Choose a pet')
    capture('wardrobe-thunder',.5)
    visits('preview')
    tap('Choose a pet')
    tap('Presets')
    tap('No preset')
    find('Choose a pet')
    tap('Appearance')
    tap('Appearance editor',True)
    find('Starlit witch hat')
    capture('wardrobe-hats',1.3)
    tap('Starlit witch hat')
    find('Wearable color', True)
    capture('wardrobe-witch',.8)
    tap('Library')
    find('Customize')
    tap('Presets')
    tap('No preset')
    find('No preset')
    capture('wardrobe-cleared',.5)
    restart_settings()
    tap('Follow mode')
    tap('Full screen')
    visits('fullscreen')
    print('Hero, try-on, no preset and both guest dismissal controls verified',flush=True)
    restart_settings()
    tap('Always match display refresh rate',True)
    capture('refresh-synced',.7)
    tap('Always match display refresh rate',True)
    tap('Frame limit for this mode',True)
    capture('refresh-options',.7)
    tap('90 fps')
    find('90 fps')
    capture('refresh-capped',.7)
    print('Display sync and explicit frame limit verified',flush=True)

def gallery():
    tap('Choose a pet')
    find('Ginger')
    capture('animals',.8)
    tap('Ginger')
    find('Choose a pet')
    tap('Choose a pet')
    tap('Presets')
    tap('Show hand-drawn presets')
    find('Night Flight')
    capture('presets',.8)
    for name, tag in [('Cthulhu Cat','cthulhu'), ('Meowbug','meowbug'), ('Midnight Host','host')]:
        x,y = find(name,True)
        capture('gallery-'+tag,.6)
        sh('input','tap',x,y)
        find('Choose a pet')
        capture('selected-'+tag,.7)
        if tag != 'host':
            tap('Choose a pet')
            tap('Presets')
            tap('Show hand-drawn presets')
    restart_settings()
    tap('Appearance')
    tap('Appearance editor',True)
    tap('Library')
    find('Midnight Host')
    capture('selected-reopened',.6)
    print('Visual species, preset choices and restored outfit verified',flush=True)

STRIPES = [(190,56,62), (52,175,73), (51,99,205)]

def pick_wallpaper(name):
    tap('Choose image or video',True)
    try:
        tap(name)
    except AssertionError:
        tap('Show roots')
        tap('Downloads')
        tap(name)
    find('Reset',description_only=True)

def wallpaper():
    sample = Image.new('RGB',(2160,1440))
    for i,color in enumerate(STRIPES): sample.paste(color,(i*720,0,i*720+720,1440))
    sample.save(out/'Wide.png')
    remote = '/sdcard/Download/Wide.png'
    adb('push',out/'Wide.png',remote)
    sh('am','broadcast','-a','android.intent.action.MEDIA_SCANNER_SCAN_FILE','-d','file://'+remote)
    tap('Follow mode')
    tap('Live wallpaper')
    pick_wallpaper('Wide.png')
    tap('Scroll with home')
    find('Preview scrolling')
    capture('scroll-draft',.5)
    sh('input','keyevent','BACK')
    find('Default background',True)
    tap('Play scenes',True)
    find('Reset',description_only=True)
    capture('sunroom',.6)
    tap('Flower garden')
    find('Reset',description_only=True)
    capture('garden',.6)
    tap('Moonlit pond')
    find('Reset',description_only=True)
    capture('pond',.6)
    tap('Apply',description_only=True)
    find('Moonlit pond · Fixed',True)
    restart_settings()
    find('Moonlit pond · Fixed',True)
    pick_wallpaper('Wide.png')
    tap('Scroll with home')
    find('Preview scrolling')
    tap('Apply',description_only=True)
    find('Scroll with home',True)
    restart_settings()
    find('Scroll with home',True)
    tap('Wallpaper crop',True)
    find('Preview scrolling')
    tap('Fixed')
    sh('input','keyevent','BACK')
    find('Scroll with home',True)
    capture('scroll-restored',.5)
    installed_wallpaper(wide=True)
    print('Wallpaper draft, cancellation, built-ins, saved scrolling and launcher verified',flush=True)

def play():
    tap('Settings')
    tap('Show pointer',True)
    tap('Play')
    tap('Invitations',True)
    tap('Manual')
    restart_settings()
    tap('Follow mode')
    tap('Full screen')
    capture('08-room')
    tap('Call a friend')
    capture('08-friends',6.6)
    tap('Enable pet sounds')
    capture('08-sound',.55)
    tap('Mute pet sounds')
    sh('input','tap',412,720)
    capture('08-pointer',.25)
    with Image.open(out/'08-pointer.png') as image:
        region = image.convert('RGB').crop((410,718,463,784))
        dark = sum(r < 43 and g < 55 and b < 72 for r,g,b in region.getdata())
        white = sum(min(rgb) > 246 for rgb in region.getdata())
        print('Direct pointer pixels',dark,white,flush=True)
        assert dark > 260 and white > 70, 'No desktop pointer near the direct touch position'
    # Start indexing the sample while we exercise the play controls.
    adb('push',out/'08-room.png','/sdcard/Download/Playroom.png')
    sh('am','broadcast','-a','android.intent.action.MEDIA_SCANNER_SCAN_FILE','-d','file:///sdcard/Download/Playroom.png')
    tap('Yarn ball')
    swipe_live('09-yarn',710,1510,650)
    tap('Start automatic play')
    capture('10-auto',.9)
    sh('input','tap',350,1450)
    find('Start automatic play')
    tap('Change scene, Flower garden')
    capture('10-pond')
    tap('Pets, toys and actions')
    tap('Toy')
    tap('Feather',True)
    swipe_live('10-feather',710,1510,650)
    tap('Pets, toys and actions')
    capture('10-menu',.7)
    sh('input','swipe',452,1879,681,1879,480)
    capture('10-zoom',.7)
    tap('Species')
    capture('10-coats',.7)
    tap('Maodie',True)
    tap('Action')
    capture('10-actions',.7)
    tap('Play all actions')
    capture('10-hiss',.5)
    tap('Pause animation')
    tap('Rotate by 45 degrees')
    capture('10-rotate',.6)
    sh('input','tap',410,1180)
    find('Start automatic play')
    tap('Pets, toys and actions')
    tap('Species')
    tap('Xiong Miaomiao',True)
    tap('Action')
    tap('Play all actions')
    capture('10-melon',.5)
    with subprocess.Popen(['adb','shell','screenrecord','--size','720x1440','--bit-rate','5000000',
                           '--time-limit','19','/sdcard/actions.mp4']) as video:
        time.sleep(5)
        sh('input','tap',209,90)
        time.sleep(4)
        sh('input','tap',209,90)
        time.sleep(5)
        sh('input','swipe',310,1210,850,630,1500)
        sh('input','swipe',850,630,300,990,1400)
        assert video.wait(timeout=22) == 0
        adb('pull','/sdcard/actions.mp4',out/'actions.mp4')
    sh('input','tap',410,1180)
    find('Start automatic play')
    tap('Change scene, Flower garden')
    tap('Change scene, Moonlit pond')
    capture('10-sunroom')
    tap('Exit')
    tap('Follow mode')
    tap('Live wallpaper')
    tap('Keep drawing when covered',True)
    capture('11-wallpaper-enabled',.6)
    tap('Keep drawing when covered',True)
    sh('input','swipe',775,450,775,1950,240)
    pick_wallpaper('Playroom.png')
    capture('11-crop',.8)
    tap('Reset')
    tap('Apply')
    find('Choose image or video')
    installed_wallpaper()

def film_take(name, seconds, gesture, size='864x1728'):
    dest = '/sdcard/' + name + '.mp4'
    capture(name+'-before',.6)
    with subprocess.Popen(['adb','shell','screenrecord','--size',size,'--bit-rate','11000000',
                           '--time-limit',str(seconds),dest]) as video:
        time.sleep(1.6)
        gesture()
        assert video.wait(timeout=seconds+12) == 0, name
    adb('pull',dest,out/(name+'.mp4'))
    capture(name+'-after',.2)
    print('Recorded',name,(out/(name+'.mp4')).stat().st_size,flush=True)

def film_size():
    tap('Adjust size and opacity')
    adjust_preview('Pet size',.86)
    tap('Close')
    time.sleep(.8)

def film_drag():
    film_size()
    start_window()
    def chase():
        sh('input swipe 540 1055 815 630 870; sleep .26; input swipe 815 630 264 1410 1080; '
           'sleep .3; input swipe 264 1410 748 1270 640; sleep .35; input swipe 748 1270 338 732 700; '
           'sleep .25; input swipe 338 732 540 1055 630; sleep .45; input tap 540 1055')
    film_take('desktop',12,chase)
    # An underlying application remains usable while the pet stays on screen.
    sh('am','start','-W','-a','android.intent.action.SHOW_ALARMS')
    time.sleep(2)
    film_take('over-clock',11,chase)
    sh('input','keyevent','HOME')
    time.sleep(2)
    film_take('drop',11,lambda: sh('input swipe 540 1055 200 760 1220; sleep .4; '
                                  'input swipe 200 760 860 770 850; sleep .4; input swipe 860 770 540 1380 1100; '
                                  'sleep .4; input swipe 540 1380 540 1055 550'))

def film_wall():
    film_size()
    tap('Follow mode')
    tap('Live wallpaper')
    tap('Play scenes',True)
    find('Reset',description_only=True)
    tap('Moonlit pond')
    time.sleep(1)
    tap('Apply',description_only=True)
    find('Moonlit pond · Fixed',True)
    installed_wallpaper(record=True)
    def on_home():
        sh('input tap 253 750; sleep 1.3; input tap 787 1370; sleep 1.2; input tap 470 1040; '
           'sleep 1.3; input swipe 840 980 240 820 1080; sleep .6; input swipe 237 920 864 1130 1000; '
           'sleep .8; input tap 525 1090')
    film_take('pond-home',15,on_home)
    sh('am','start','-W','-n',pkg+'/.MainActivity')
    tap('Play scenes',True)
    tap('Flower garden')
    time.sleep(1)
    tap('Apply',description_only=True)
    find('Flower garden · Fixed',True)
    sh('input','keyevent','HOME')
    time.sleep(3)
    film_take('garden-home',15,on_home)

def film_play():
    film_size()
    tap('Follow mode')
    tap('Full screen')
    find('Start automatic play')
    def free_play():
        sh('input swipe 313 1280 803 755 980; sleep .3; input swipe 803 755 244 980 1020; '
           'sleep .2; input swipe 245 980 740 1420 880; sleep .3; input swipe 743 1420 472 890 910; '
           'sleep .35; input tap 420 1120; input tap 420 1120; input tap 420 1120')
    film_take('wand',12,free_play)
    tap('Yarn ball')
    film_take('yarn',12,free_play)
    tap('Change scene, Flower garden')
    tap('Red dot')
    tap('Start automatic play')
    film_take('laser',10,lambda: None)
    tap('Call a friend')
    film_take('duo',12,lambda: None)
    tap('Change scene, Moonlit pond')
    film_take('sunroom',10,lambda: None)

def film_tabs():
    # The normal CI suite runs without Android animations. In this disposable
    # AVD, record both normal and deliberately slowed transitions for inspection.
    sh('wm','size','640x1280')
    sh('wm','density','213')
    sh('cmd','locale','set-app-locales',pkg,'--locales','zh-CN')
    sh('settings','put','system','show_touches','1')
    def record(speed, name, rail=False):
        sh('settings','put','global','animator_duration_scale',speed)
        time.sleep(1)
        restart_settings()
        points = {title:find(title) for title in ('首页','外观','互动','设置')}
        xs, ys = zip(*points.values())
        assert (max(ys)-min(ys) > max(xs)-min(xs)) == rail, points
        print(name, 'animation scale',sh('settings','get','global','animator_duration_scale'),points,flush=True)
        def change_pages():
            for title in ('外观','互动','设置','首页'):
                sh('input','tap',*points[title])
                time.sleep(1.75 if speed == 1 else 2.8)
        film_take(name,15 if speed == 1 else 20,change_pages,'1280x640' if rail else '640x1280')
        find('跟随方式')
        return points
    try:
        record(1,'tabs')
        points = record(4,'tabs-slow')
        # Keep the animator running while interrupting transitions in both directions.
        # Avoid waiting for UIAutomator idle between taps.
        order = ('外观','互动','设置','互动','外观','设置')
        sh('; '.join('input tap %d %d' % points[title] for title in order))
        find('权限管理')
        capture('rapid-settings')
        sh('input','keyevent','BACK')
        find('跟随方式')
        capture('rapid-home')
        sh('wm','user-rotation','lock',1)
        time.sleep(2)
        record(4,'rail-slow',rail=True)
    finally:
        sh('wm','user-rotation','free')
        sh('settings','put','global','animator_duration_scale',0)
        sh('settings','put','system','show_touches','0')

def film_touch():
    # Keep the same dp layout but reduce the software GPU and encoder load.
    # The only touch marker in these takes is the Android system overlay.
    film_size()
    tap('Play')
    tap('Invitations',True)
    tap('Manual')
    find('Manual')
    time.sleep(1)
    sh('wm','size','640x1280')
    sh('wm','density','213')
    sh('settings','put','system','show_touches','1')
    time.sleep(4)
    restart_settings()
    def gesture():
        sh('input swipe 320 624 470 385 1530; sleep .23; input swipe 470 385 148 799 2020; '
           'sleep .19; input swipe 148 799 487 765 1430; sleep .20; input swipe 487 765 320 624 960')
    try:
        if sys.argv[1] == 'film-touch':
            start_window()
            film_take('grip',14,gesture,'640x1280')
            sh('am','start','-W','-a','android.intent.action.SHOW_ALARMS')
            time.sleep(3)
            film_take('clock',14,gesture,'640x1280')
        else:
            tap('Follow mode')
            tap('Full screen')
            find('Start automatic play')
            film_take('spring',14,gesture,'640x1280')
            tap('Yarn ball')
            film_take('throw',12,lambda: sh('input swipe 125 735 472 532 720; sleep 1.5; '
                      'input swipe 425 661 131 783 820; sleep 1; input swipe 315 800 379 420 610'),'640x1280')
    finally:
        sh('settings','put','system','show_touches','0')

try:
    time.sleep(3)
    cases = dict(play=play, recovery=recovery, boot=boot, follow=follow, live=follow, visits=follow,
                 wallpaper=wallpaper, gallery=gallery, wardrobe=wardrobe, studio=studio)
    cases.update({'film-drag':film_drag, 'film-wall':film_wall, 'film-play':film_play,
                  'film-touch':film_touch, 'film-chase':film_touch, 'film-tabs':film_tabs})
    cases[sys.argv[1]]()
finally:
    if b'\tdevice' in adb('devices'):
        capture('last',.2)
        print(sh('logcat','-d','-s','AndroidRuntime:E','ActivityManager:E')[-2500:])
