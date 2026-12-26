#!/usr/bin/env python3
"""Offline-Build für SDK 37.0 und JDK 17/21. Keine Downloads oder Maven-Abhängigkeiten."""
import os, sys, shutil, subprocess as sp, zipfile, secrets, xml.etree.ElementTree as ET
from pathlib import Path

root = Path(__file__).resolve().parent
os.chdir(root)
src = root / 'app/src/main'
out = root / 'build/direct'
package = 'de.cm.ipscanner'
namespace = '{http://schemas.android.com/apk/res/android}'
win = os.name == 'nt'
home = os.getenv('JAVA_HOME')
def executable(name):
    if home:
        return str(Path(home) / 'bin' / (name + ('.exe' if win else '')))
    return name

def run(*args, **kw):
    sp.run([str(x) for x in args], check=True, **kw)

def compile_java(files, classes, boot=None):
    classes.mkdir(exist_ok=True, parents=True)
    extra = ['-bootclasspath', boot] if boot else []
    run(executable('java'), '-m', 'jdk.compiler/com.sun.tools.javac.Main', '-source', '8', '-target', '8',
        '-encoding', 'UTF-8', '-Xlint:-options', *extra, '-d', classes, *files)

def tests():
    folder = out/'checks'
    plain = ['Ipv4Plan', 'LocalName', 'ScanRun', 'Reading', 'UpdatePolicy', 'DeviceLink', 'Device']
    files = [src/'java/de/cm/ipscanner'/(name+'.java') for name in plain]
    cases = sorted((root/'tests').rglob('*Test.java'))
    compile_java(files + cases, folder)
    for case in cases:
        run(executable('java'), '-ea', '-cp', folder, package+'.'+case.stem)

def build():
    sdk = Path(os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT') or Path.home()/'Android/Sdk')
    tools = sdk/'build-tools'/'37.0.0'
    android = sdk/'platforms'/'android-37.0'/'android.jar'
    if not android.is_file():
        android = sdk/'platforms'/'android-37'/'android.jar'
    if not android.is_file() or not tools.is_dir():
        sys.exit('Bitte ANDROID_HOME setzen und Platform 37.0 sowie Build-Tools 37.0.0 installieren.')
    def exe(name):
        return tools/(name+('.exe' if win else ''))
    for sub in ('classes', 'dex'):
        if (out/sub).exists(): shutil.rmtree(out/sub)
        (out/sub).mkdir(parents=True)
    ET.register_namespace('android', namespace[1:-1])
    doc = ET.parse(src/'AndroidManifest.xml')
    doc.getroot().set('package', package)
    doc.write(out/'AndroidManifest.xml', encoding='utf-8', xml_declaration=True)
    run(exe('aapt2'), 'compile', '--dir', src/'res', '-o', out/'res.zip')
    run(exe('aapt2'), 'link', '--manifest', out/'AndroidManifest.xml', '-I', android, '-A', src/'assets',
        '--min-sdk-version', 26, '--target-sdk-version', 37, '--version-code', 5, '--version-name', '1.4.0',
        '-o', out/'app.apk', out/'res.zip')
    compile_java(sorted((src/'java').rglob('*.java')), out/'classes',
                 os.pathsep.join(map(str, [android, tools/'core-lambda-stubs.jar'])))
    with zipfile.ZipFile(out/'compiled.jar', 'w') as archive:
        for cls in sorted((out/'classes').rglob('*.class')):
            archive.write(cls, cls.relative_to(out/'classes'))
    run(executable('java'), '-cp', tools/'lib/d8.jar', 'com.android.tools.r8.D8', '--release', '--min-api', 26,
        '--lib', android, '--output', out/'dex', out/'compiled.jar')
    with zipfile.ZipFile(out/'app.apk', 'a', zipfile.ZIP_DEFLATED) as archive:
        for dex in sorted((out/'dex').glob('*.dex')): archive.write(dex, dex.name)
    run(exe('zipalign'), '-f', '4', out/'app.apk', out/'aligned.apk')
    # Die Testsignatur bleibt pro Rechner stabil und liegt außerhalb des Quellprojekts.
    keydir = Path.home()/'.cm-ip-scanner'
    keydir.mkdir(mode=0o700, exist_ok=True)
    key, pw = keydir/'test.p12', keydir/'test.pass'
    env = os.environ.copy()
    if not key.exists() and not pw.exists():
        with pw.open('x') as outpass:
            if not win: os.chmod(pw, 0o600)
            outpass.write(secrets.token_urlsafe(30))
        env['CM_PASS'] = pw.read_text().strip()
        run(executable('keytool'), '-genkeypair', '-keystore', key, '-storetype', 'PKCS12',
            '-storepass:env', 'CM_PASS', '-keypass:env', 'CM_PASS', '-alias', 'cmtest', '-keyalg', 'RSA',
            '-keysize', 3072, '-validity', 10000, '-dname', 'CN=CM IP-Scanner Test', env=env)
        if not win: os.chmod(key, 0o600)
    env['CM_PASS'] = pw.read_text().strip()
    signed = out/'CM-IP-Scanner-1.4.0.apk'
    signer = [executable('java'), '-jar', tools/'lib/apksigner.jar']
    run(*signer, 'sign', '--ks', key, '--ks-pass', 'env:CM_PASS', '--ks-key-alias', 'cmtest',
        '--v4-signing-enabled', 'false', '--out', signed, out/'aligned.apk', env=env)
    run(*signer, 'verify', '--verbose', '--print-certs', signed)
    run(exe('zipalign'), '-c', '4', signed)
    print(signed)

if __name__ == '__main__':
    out.mkdir(exist_ok=True, parents=True)
    if '--build-only' not in sys.argv: tests()
    if '--test-only' not in sys.argv: build()
