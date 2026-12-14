from pathlib import Path
from xml.etree import ElementTree as ET
base=Path(__file__).parent
a='{http://schemas.android.com/apk/res/android}'
t='{http://schemas.android.com/tools}'
def check(module, root):
    perms={x.get(a+'name') for x in root.findall('uses-permission') if x.get(t+'node')!='remove'}
    assert perms==({'android.permission.INTERNET'} if module=='connect' else {'android.permission.RECORD_AUDIO','android.permission.USE_BIOMETRIC'})
    app=root.find('application')
    assert app.get(a+'allowBackup')=='false'
    assert app.get(a+'usesCleartextTraffic')=='false'
for m in ['core','connect']:
    root=ET.parse(base/m/'src/main/AndroidManifest.xml').getroot()
    check(m,root)
    print(m,'source manifest OK')
    ET.SubElement(root,'uses-permission',{a+'name':'android.permission.READ_CONTACTS'})
    try: check(m,root)
    except AssertionError: print(m,'unexpected contacts permission blocked')
    else: raise RuntimeError('negative control failed')
