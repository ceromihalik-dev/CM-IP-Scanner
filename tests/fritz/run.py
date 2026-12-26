"""Lokaler FRITZ!-Test mit einem kurzlebigen HTTPS-Server nur auf 127.0.0.1.
Voraussetzungen sind ein JDK 17+ und org.json als Testbibliothek.
Aufruf: python3 tests/fritz/run.py /pfad/zu/json.jar
"""
import os
from pathlib import Path
import secrets
import subprocess as sp
import sys
import tempfile

folder = Path(__file__).resolve().parent
src = folder.parents[1] / "app/src/main/java/de/cm/ipscanner"
if len(sys.argv) != 2 or not Path(sys.argv[1]).is_file():
    sys.exit(__doc__)
json_jar = Path(sys.argv[1]).resolve()

with tempfile.TemporaryDirectory() as work:
    def run(*cmd, **params):
        sp.run(list(map(str, cmd)), cwd=work, check=True, **params)

    # Nur für diesen Test erzeugter TLS-Schlüssel. Der App-Signaturschlüssel bleibt unberührt.
    env = dict(os.environ, FRITZ_QA_PW=secrets.token_urlsafe(24))
    run("keytool", "-genkeypair", "-alias", "localhost", "-keyalg", "RSA", "-keysize", 2048,
        "-validity", "2", "-dname", "CN=localhost", "-ext", "SAN=ip:127.0.0.1",
        "-storetype", "PKCS12", "-keystore", "fixture.p12", "-storepass:env", "FRITZ_QA_PW",
        env=env)
    run("java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-encoding", "UTF-8",
        "-classpath", json_jar, "-d", work, src / "DeviceLink.java", src / "Ipv4Plan.java",
        *sorted(src.glob("Fritz*.java")), folder / "FritzChecks.java")
    run("java", "-ea", "-cp", os.pathsep.join([work, str(json_jar)]),
        "de.cm.ipscanner.FritzChecks", env=env)
