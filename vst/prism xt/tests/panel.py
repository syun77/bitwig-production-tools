"""Run the offscreen panel check or a visible --gui-load test against the macOS build."""
import sys
from pathlib import Path
import shlex
import subprocess

test = "gui_load" if sys.argv[1:] == ["--gui-load"] else "panel"
root = Path(__file__).resolve().parents[1]
work = root / "build/src/surge-xt"
target = work / "CMakeFiles/surge-xt.dir"
opts = []
for line in (target / "flags.make").read_text().splitlines():
    if line.startswith(("CXX_DEFINES =", "CXX_INCLUDES =", "CXX_FLAGS =")):
        opts.extend(shlex.split(line.split("=", 1)[1]))
link = shlex.split((work / "CMakeFiles/surge-xt_CLAP.dir/link.txt").read_text())
libs = link[next(i for i, s in enumerate(link) if s.endswith("SharedCode.a")):]
subprocess.run([link[0], *opts, "-I", str(root/"surge/src/surge-xt"),
                str(root/f"tests/{test}.cpp"), "-o", f"{test}-test", *libs], cwd=work, check=True)
subprocess.run([f"./{test}-test"], cwd=work, check=True)
