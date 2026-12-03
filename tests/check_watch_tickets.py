"""Run the production ticket registry against JVM tests using a local JDK."""
from pathlib import Path
from tempfile import TemporaryDirectory
import os
import subprocess

checks = Path(__file__).resolve().parent
project = checks.parent
java_home = os.environ.get("JAVA_HOME")
bin_dir = Path(java_home) / "bin" if java_home else Path()
with TemporaryDirectory() as tmp:
    subprocess.run([str(bin_dir / "javac"), "-encoding", "UTF-8", "-d", tmp,
                    str(project / "app/src/main/java/dev/local/wechatlite/WatchTickets.java"),
                    str(checks / "WatchTicketsCheck.java")], check=True)
    subprocess.run([str(bin_dir / "java"), "-cp", tmp,
                    "dev.local.wechatlite.WatchTicketsCheck"], check=True)
