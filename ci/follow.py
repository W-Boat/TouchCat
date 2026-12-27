"""Run only on the disposable API 35 CI emulator. Exercise the signed package, with no test hooks."""
import pathlib, re, subprocess, time, xml.etree.ElementTree as ET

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

def find(label, scroll=False):
    for attempt in range(4):
        time.sleep(.7)
        sh('uiautomator', 'dump', '/sdcard/ui.xml')
        tree = ET.fromstring(sh('cat', '/sdcard/ui.xml'))
        for node in tree.iter('node'):
            if label in (node.get('text'), node.get('content-desc')):
                x,y,r,b = map(int, re.findall(r'\d+',node.get('bounds')))
                if b-y > 18 and b < 2110:
                    return (x+r)//2, (y+b)//2
        if scroll and attempt: sh('input','swipe',800,1670,800,820,350)
    print([n.get('text') for n in tree.iter('node') if n.get('text')])
    raise AssertionError(label)

def tap(label, scroll=False):
    xy = find(label,scroll)
    print(label,xy,flush=True)
    sh('input','tap',*xy)

adb('install','-r','-g','artifacts/TouchCat.apk')
sh('appops','set',pkg,'SYSTEM_ALERT_WINDOW','allow')
sh('wm','size','1080x2160')
sh('wm','density','360')
sh('am','start','-W','-n',pkg+'/.MainActivity')
try:
    time.sleep(3)
    tap('Follow mode')
    tap('Follow across apps')
    tap('Close')
    toggle = find('Floating cat')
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
    sh('input','tap',960,910)
    capture('01-switch',.7)
    sh('input','tap',955,1932)
    capture('02-event')
    sh('input','swipe',760,1740,760,480,400)
    capture('03-scroll')
    sh('input','tap',945,1740)
    capture('03-click')
    print([line[:450] for line in sh('dumpsys','accessibility').splitlines() if 'Bound services' in line])
    sh('am','start','-W','-a','android.intent.action.SHOW_ALARMS')
    capture('07-system')
    print([line[:450] for line in sh('dumpsys','accessibility').splitlines() if 'Bound services' in line])
    sh('input','tap',390,140)
    capture('07-tap')
    sh('input','tap',865,150)
    capture('07-scroll')
    sh('input','tap',535,1830)
    capture('07-action')
    assert sh('settings','get','secure','touch_exploration_enabled') != '1'
    if 'live' in __import__('sys').argv: raise SystemExit(0)
    sh('settings','put','secure','enabled_accessibility_services','null')
    sh('am','force-stop',pkg)
    sh('am','start','-W','-n',pkg+'/.MainActivity')
    time.sleep(2)
    tap('About TouchCat',True)
    find('Project home')
    capture('04-about')
    sh('input','keyevent','BACK')
    time.sleep(1)
    sh('input','swipe',760,430,760,1960,240)
    tap('Linked apps')
    tap('Deselect all')
    capture('05-none',.6)
    tap('Select all')
    capture('06-all',.6)
    sh('input','keyevent','BACK')
    time.sleep(1)
    tap('Follow mode')
    tap('Full screen')
    capture('08-room')
finally:
    capture('last',.2)
    print(sh('logcat','-d','-s','AndroidRuntime:E','ActivityManager:E')[-2500:])
