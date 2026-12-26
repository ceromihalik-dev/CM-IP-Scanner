"""Tests für Netzwerkprofile und Sicherungen mit JDK 17+ und org.json als Testbibliothek.
Aufruf: python3 tests/profiles/run.py /pfad/zu/json.jar
"""
import os
from pathlib import Path
import subprocess as sp
import sys
import tempfile

folder = Path(__file__).resolve().parent
src = folder.parents[1] / "app/src/main/java/de/cm/ipscanner"
if len(sys.argv) != 2 or not Path(sys.argv[1]).is_file():
    sys.exit(__doc__)
json_jar = Path(sys.argv[1]).resolve()

with tempfile.TemporaryDirectory() as work:
    files = [src / (name + ".java") for name in ("DeviceLink", "Ipv4Plan", "Profiles", "ProfileJson")]
    sp.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-encoding", "UTF-8",
            "-classpath", json_jar, "-d", work, *files, folder / "ProfilesCheck.java"], check=True)
    sp.run(["java", "-ea", "-cp", os.pathsep.join([work, str(json_jar)]),
            "de.cm.ipscanner.ProfilesCheck"], check=True)
