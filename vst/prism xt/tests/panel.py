"""Link the offscreen panel test against the current macOS Makefiles build."""
from pathlib import Path
import shlex
import subprocess

root = Path(__file__).resolve().parents[1]
work = root / "build/src/surge-xt"
target = work / "CMakeFiles/surge-xt.dir"
opts = []
for line in (target / "flags.make").read_text().splitlines():
    if line.startswith(("CXX_DEFINES =", "CXX_INCLUDES =", "CXX_FLAGS =")):
        opts.extend(shlex.split(line.split("=", 1)[1]))
link = shlex.split((work / "CMakeFiles/surge-xt_VST3.dir/link.txt").read_text())
libs = link[next(i for i, s in enumerate(link) if s.endswith("SharedCode.a")):]
subprocess.run([link[0], *opts, "-I", str(root/"surge/src/surge-xt"),
                str(root/"tests/panel.cpp"), "-o", "panel-test", *libs], cwd=work, check=True)
subprocess.run(["./panel-test"], cwd=work, check=True)
