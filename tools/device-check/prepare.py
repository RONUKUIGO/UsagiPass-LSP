"""Create a separate Gradle checkout for the offscreen test APK. Usage: prepare.py NEW_DIR"""
import argparse
from pathlib import Path
import shutil

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("destination", type=Path)
dest = parser.parse_args().destination.resolve()
here = Path(__file__).resolve().parent
src = here.parents[1] / "lsp"
if dest.exists() or src in dest.parents:
    parser.error("Use a new directory outside lsp/")
tests = (here.parent / "test-gestures.mjs").read_text(encoding="utf-8").split("// BEGIN TEST\n", 1)[1]
shutil.copytree(src, dest, ignore=shutil.ignore_patterns(".gradle", "build", "local.properties", ".idea"))
gradle = dest / "app/build.gradle.kts"
original = gradle.read_text(encoding="utf-8")
line = "    defaultConfig {"
if original.count(line) != 1:
    parser.error("Unexpected Gradle layout")
gradle.write_text(original.replace(line, line + """
        testInstrumentationRunner = "me.yun.usagipass.OffscreenChecks"
"""), encoding="utf-8")
target = dest / "app/src/androidTest"
java = target / "java/me/yun/usagipass"
java.mkdir(parents=True, exist_ok=True)
shutil.copyfile(here / "OffscreenChecks.java", java / "OffscreenChecks.java")
(target / "assets").mkdir(exist_ok=True)
(target / "assets/gestures.txt").write_text(tests, encoding="utf-8")
print("Test-only checkout ready:", dest)
