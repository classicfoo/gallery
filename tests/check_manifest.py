from pathlib import Path
from xml.etree import ElementTree as ET
ns='{http://schemas.android.com/apk/res/android}'
root=ET.parse('app/src/main/AndroidManifest.xml').getroot()
activities={a.get(ns+'name'):a for a in root.findall('./application/activity')}
def is_filter(f, action, category, scheme=None, mime=None):
    return any(a.get(ns+'name')==action for a in f.findall('action')) and any(c.get(ns+'name')==category for c in f.findall('category')) and (scheme is None or any(d.get(ns+'scheme')==scheme and d.get(ns+'mimeType')==mime for d in f.findall('data')))
v=activities['.PhotoViewActivity']
assert v.get(ns+'exported')=='true'
for scheme in ('content','file'):
    assert any(is_filter(f,'android.intent.action.VIEW','android.intent.category.DEFAULT',scheme,'image/*') for f in v.findall('intent-filter'))
assert any(is_filter(f,'android.intent.action.MAIN','android.intent.category.APP_GALLERY') for f in activities['.MainActivity'].findall('intent-filter'))
assert any(is_filter(f,'android.intent.action.VIEW','android.intent.category.DEFAULT','content','vnd.android.cursor.dir/image') for f in activities['.MainActivity'].findall('intent-filter'))
assert not any(p.get(ns+'name')=='android.permission.INTERNET' for p in root.findall('uses-permission'))
write=[p for p in root.findall('uses-permission') if p.get(ns+'name')=='android.permission.WRITE_EXTERNAL_STORAGE']
assert len(write)==1 and write[0].get(ns+'maxSdkVersion')=='29'
assert root.find('application').get(ns+'requestLegacyExternalStorage')=='true'
assert not any(p.get(ns+'name')=='android.permission.MANAGE_EXTERNAL_STORAGE' for p in root.findall('uses-permission'))
print('Gallery external image intent and legacy permission contract passed')
bridge=activities['.CameraTrashActivity']
assert bridge.get(ns+'exported')=='true' and not bridge.findall('intent-filter')
assert any(p.get(ns+'name')=='com.classicfoo.camera' for p in root.findall('./queries/package'))
print('Camera trash bridge explicit-only manifest passed')
