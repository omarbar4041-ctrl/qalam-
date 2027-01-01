"""Opens the app on an emulator and takes pictures of its main screens."""
import os, re, subprocess, time, xml.etree.ElementTree as ET

def adb(*a): return subprocess.run(['adb', *a], capture_output=True).stdout

def nodes():
    adb('shell', 'uiautomator', 'dump', '/sdcard/ui.xml')
    try: return list(ET.fromstring(adb('exec-out', 'cat', '/sdcard/ui.xml')).iter('node'))
    except ET.ParseError: return []

def tap(*names, wait=2.5):
    for n in nodes():
        if n.get('text') in names or n.get('content-desc') in names:
            x1, y1, x2, y2 = map(int, re.findall(r'\d+', n.get('bounds')))
            adb('shell', 'input', 'tap', str((x1 + x2) // 2), str((y1 + y2) // 2))
            time.sleep(wait)
            return True
    print('not found:', names)
    return False

def shot(name):
    open(f'shots/{name}.png', 'wb').write(adb('exec-out', 'screencap', '-p'))
    texts = [n.get('text') or n.get('content-desc') for n in nodes()]
    print(name, [t for t in texts if t])

os.makedirs('shots', exist_ok=True)
adb('install', '-r', 'app/build/outputs/apk/debug/app-debug.apk')
adb('shell', 'settings', 'put', 'secure', 'immersive_mode_confirmations', 'confirmed')
adb('shell', 'am', 'start', '-n', 'com.qalam.app/.MainActivity')
time.sleep(12)
shot('1-empty')
exec(open('tools/tour.py').read())
