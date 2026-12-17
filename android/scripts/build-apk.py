#!/usr/bin/env python3
"""Build/sign APK with Android SDK tools, without Gradle. Full builds require the AAR."""
import argparse
import os
import re
from pathlib import Path
import shutil
import subprocess
import zipfile

ROOT=Path(__file__).resolve().parents[1]
VERSION=dict(line.split('=',1) for line in (ROOT/'version.properties').read_text().splitlines() if line and not line.startswith('#'))
version_name=VERSION['versionName']
version_code=VERSION['versionCode']
p=argparse.ArgumentParser(description=__doc__)
p.set_defaults(ui_only=False)
p.add_argument('--sdk',type=Path,default=Path(os.environ.get('ANDROID_HOME',str(Path.home()/'Android/Sdk'))))
p.add_argument('--android-jar',type=Path)
p.add_argument('--build-tools',type=Path)
a=p.parse_args()
core=ROOT/'app/libs/yggwire.aar'
if not a.ui_only and not core.is_file():p.error('VPN core missing: run scripts/build-core.sh')
android_jar=a.android_jar
if android_jar is None:
    jars=sorted((a.sdk/'platforms').glob('android-*/android.jar'),key=lambda path:[int(v) for v in re.findall(r'\d+',path.parent.name)])
    if not jars:p.error('Android SDK platform not found')
    android_jar=jars[-1]
tools=a.build_tools
if tools is None:
    choices=sorted((a.sdk/'build-tools').glob('*'),key=lambda path:[int(v) for v in re.findall(r'\d+',path.name)])
    if not choices:p.error('Android SDK build-tools not found')
    tools=choices[-1]
build=ROOT/'build'/('ui-preview' if a.ui_only else 'apk')
if build.exists():shutil.rmtree(build)
for name in ['generated','classes','dex','core']:(build/name).mkdir(parents=True)
def run(*args):subprocess.run([str(x) for x in args],check=True)
manifest=(ROOT/'app/src/main/AndroidManifest.xml').read_text()
# AGP uses namespace from build.gradle; standalone aapt2 needs a manifest package.
manifest=manifest.replace('<manifest ', '<manifest package="org.yggwire.android" ', 1)
if a.ui_only:manifest=manifest.replace('android:label="YggWire"','android:label="YggWire UI Preview"').replace('package="org.yggwire.android"','package="org.yggwire.android.preview"')
(build/'AndroidManifest.xml').write_text(manifest)
run(tools/'aapt2','compile','--dir',ROOT/'app/src/main/res','-o',build/'resources.zip')
run(tools/'aapt2','link','-o',build/'base.apk','-I',android_jar,'--manifest',build/'AndroidManifest.xml',
    '--min-sdk-version','26','--target-sdk-version','35','--java',build/'generated','--custom-package','org.yggwire.android','--version-code',version_code,'--version-name',version_name+'-ui-preview' if a.ui_only else version_name,build/'resources.zip')
classpath=[android_jar]
jars=[]
if not a.ui_only:
    with zipfile.ZipFile(core) as archive:archive.extractall(build/'core')
    jars=list((build/'core').rglob('*.jar'));classpath+=jars
sources=list((ROOT/'app/src/main/java').rglob('*.java'))+list((build/'generated').rglob('*.java'))
run('javac','-encoding','UTF-8','-source','8','-target','8','-classpath',os.pathsep.join(str(x) for x in classpath),'-d',build/'classes',*sources)
run(tools/'d8','--min-api','26','--lib',android_jar,'--output',build/'dex',*list((build/'classes').rglob('*.class')),*jars)
with zipfile.ZipFile(build/'base.apk','a') as apk:
    for notice in sorted((ROOT.parent/'licenses').rglob('*')):
        if notice.is_file():apk.write(notice,'assets/licenses/'+str(notice.relative_to(ROOT.parent/'licenses')),compress_type=zipfile.ZIP_DEFLATED)
    for dex in (build/'dex').glob('*.dex'):apk.write(dex,dex.name)
    if not a.ui_only:
        libs=list((build/'core/jni').glob('*/*.so'))
        if not libs:raise RuntimeError('AAR contains no native libraries')
        for library in libs:apk.write(library,'lib/'+str(library.relative_to(build/'core/jni')),compress_type=zipfile.ZIP_STORED)
run(tools/'zipalign','-P','16','-f','4',build/'base.apk',build/'aligned.apk')
# A project-local debug key. Never use this test key to publish a release.
key=ROOT/'build/debug.keystore'
if not key.exists():run('keytool','-genkeypair','-keystore',key,'-storepass','android','-keypass','android','-alias','androiddebugkey','-dname','CN=YggWire Debug','-keyalg','RSA','-keysize','2048','-validity','3650')
out=ROOT.parent/'dist'/(f'YggWire-{version_name}-android-UI-PREVIEW.apk' if a.ui_only else f'YggWire-{version_name}-android-debug.apk')
out.parent.mkdir(exist_ok=True)
run(tools/'apksigner','sign','--ks',key,'--ks-key-alias','androiddebugkey','--ks-pass','pass:android','--key-pass','pass:android','--out',out,build/'aligned.apk')
run(tools/'apksigner','verify','--verbose',out)
run(tools/'zipalign','-c','-P','16','4',out)
subprocess.run([os.sys.executable,str(ROOT.parent/'scripts/checksums.py')],check=True)
print(out)
