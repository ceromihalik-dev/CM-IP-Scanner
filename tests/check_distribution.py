"""Prüft die für GitHub bestimmten APKs und Metadaten ohne Netzwerkzugriff."""
from pathlib import Path
import hashlib, json, os, re, subprocess as sp, zipfile

base = Path(__file__).resolve().parents[1]
os.chdir(base)
tools = Path(os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or Path.home()/"Android/Sdk") / "build-tools/37.0.0"
def binary(name):
    return str(tools/(name + (".exe" if os.name=="nt" else "")))
java = str(Path(os.environ["JAVA_HOME"])/"bin"/"java") if "JAVA_HOME" in os.environ else "java"
def output(*argv):
    return sp.check_output(list(map(str,argv)),encoding="utf-8",errors="replace")
def check(value, field):
    if not value: raise ValueError(field)

info = json.loads(Path("update.json").read_text(encoding="utf-8"))
apk = Path("APK")/("CM-IP-Scanner-"+info["versionName"]+".apk")
check(apk.is_file(), "APK fehlt")
check(hashlib.sha256(apk.read_bytes()).hexdigest()==info["sha256"], "update.json SHA-256")
check(apk.stat().st_size<=32*1024*1024, "Dateigröße")
check(str(apk).replace("\\","/") in Path("README.md").read_text(encoding="utf-8"),"Downloadlink")
gradle = Path("app/build.gradle.kts").read_text(encoding="utf-8")
check('versionName = "' + info["versionName"] + '"' in gradle, "Versionsname in Gradle")
check(re.search(r"versionCode\s*=\s*" + str(info["versionCode"]) + r"\b", gradle), "Versionscode in Gradle")
check("## " + info["versionName"] + " ·" in Path("CHANGELOG.md").read_text(encoding="utf-8"),"Changelog")
check("<strong>" + info["versionName"] + "</strong>" in Path("app/src/main/assets/screen.html").read_text(encoding="utf-8"),"Changelog der App")
check(isinstance(info["notes"],str) and 0 < len(info["notes"]) <= 2000, "Updatehinweis")
sums=Path('APK/SHA256SUMS.txt').read_text(encoding="utf-8").splitlines()
signers=set()
codes=set()
for file in sorted(Path("APK").glob("*.apk")):
    check(hashlib.sha256(file.read_bytes()).hexdigest()+"  "+file.name in sums, file.name)
    badging=output(binary('aapt2'),'dump','badging',file)
    match=re.search(r"package: name='de.cm.ipscanner' versionCode='([0-9]+)' versionName='([0-9.]+)'",badging)
    check(match, "Paketkennung")
    code,name=int(match[1]),match[2]
    check(file.name=="CM-IP-Scanner-"+name+".apk","Dateiname")
    check(code not in codes, "Doppelter Versionscode")
    codes.add(code)
    if file==apk:
        check(code==info["versionCode"] and name==info["versionName"],"Versionsdaten")
        permissions = output(binary("aapt2"),"dump","permissions",file)
        for permission in ("ACCESS_NETWORK_STATE","ACCESS_LOCAL_NETWORK","CHANGE_WIFI_MULTICAST_STATE","REQUEST_INSTALL_PACKAGES"):
            check("android.permission." + permission in permissions, permission)
        check("android.permission.ACCESS_FINE_LOCATION" not in permissions, "unerwartete Standortberechtigung")
        with zipfile.ZipFile(file) as package:
            check(package.testzip() is None, "Defekte APK")
            check(package.read("assets/screen.html")==Path('app/src/main/assets/screen.html').read_bytes(),"Oberfläche")
            check(package.read("assets/brands.js")==Path("app/src/main/assets/brands.js").read_bytes(),"Herstellerlogos")
            check(b"/* EMBED_BRANDS */" in package.read("assets/screen.html"),"Einbindung der Herstellerlogos")
            check(not any(f.endswith((".p12",".pass",".pem",".key",".jks")) for f in package.namelist()),"Schlüsseldatei")
    result=output(java,"-jar",tools/"lib/apksigner.jar","verify","--print-certs",file)
    digest=re.search(r"certificate SHA-256 digest: ([0-9a-f]{64})",result)
    check(digest,"Zertifikat")
    signers.add(digest[1])
    output(binary("zipalign"),"-c",4,file)
check(signers=={"7bcca5d94c926b0150a523eb1d32d53072b5637c7268f2f504400010bca5092e"},"Abweichende Signatur")
check(max(codes)==info["versionCode"],"Kein aktuelles Paket")
print("OK",apk,info["sha256"],"Signaturen und Metadaten stimmen überein.")
