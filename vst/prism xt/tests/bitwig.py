"""Exercise the stdio server against a disposable, stopped Bitwig project."""
import argparse
import json
from pathlib import Path
import subprocess
import sys

root = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(root))
from prism_mcp import call, PRODUCT
from check_synth import verify


def check(project, track, device, write=False):
    addr = dict(track_index=track, device_index=device)
    target = dict(project_name=project, **addr)

    def read():
        status = call("plugin_status", **target)
        if ":".join(status["plugin_id"].lower().split(":")[:2]) != PRODUCT:
            raise RuntimeError("Unexpected plug-in")
        if write and (status["transport_blocks_write"] or not status["audio_engine_active"]):
            raise RuntimeError("Activate engine and stop transport")
        rows = call("plugin_parameters", **addr)["parameters"]
        result = {r["parameter"]: r for r in rows}
        if len(result) != len(rows) or len(rows) != status["parameter_count"]:
            raise RuntimeError("Parameter list changed")
        return result

    with subprocess.Popen([sys.executable, str(root / "prism_mcp.py")], stdin=subprocess.PIPE,
                          stdout=subprocess.PIPE, text=True) as server:
        seq = 0

        def request(method, **params):
            nonlocal seq
            seq += 1
            print(json.dumps(dict(jsonrpc="2.0", id=seq, method=method, params=params)),
                  file=server.stdin, flush=True)
            response = json.loads(server.stdout.readline())
            if response["id"] != seq or "error" in response:
                raise RuntimeError(response)
            return response["result"]

        def tool(op, **kw):
            result = request("tools/call", name="prism_"+op, arguments={**target, **kw})
            text = result["content"][0]["text"]
            if result.get("isError"):
                raise RuntimeError(text)
            return json.loads(text)

        request("initialize", protocolVersion="2024-11-05", capabilities={},
                clientInfo={"name": "prism-test", "version": "1"})
        print('{"jsonrpc":"2.0","method":"notifications/initialized"}', file=server.stdin, flush=True)
        print("tools", len(request("tools/list")["tools"]))
        original = read()
        px = tool("get_state")
        print("all", len(original), "PX", len(px), tool("analyze"))
        variations = tool("generate_variations", seed=123)
        assert len(variations) == 5 and variations == tool("generate_variations", seed=123)
        verify(original, read())
        if not write:
            return
        for op, page, label, value in [("set_macro", "Easy", "Size", .63),
                                        ("set_layer", "Air", "Level", .24),
                                        ("set_unison", "Saw", "Voices", 15/31),
                                        ("set_motion", "Motion", "Division", .4)]:
            name = f"PX {page} {label}"
            verify(original, read())
            prev = px[name]
            if abs(prev-value) < 1e-5:
                value = 0
            print(name, prev, "->", value, flush=True)
            try:
                tool(op, name=name, page=page, value=value)
                expected = {k: dict(r, value=value) if r["name"] == name else r for k, r in original.items()}
                verify(expected, read())
            finally:
                current = tool("get_state")[name]
                if abs(current-value) < 1e-5:
                    tool(op, name=name, page=page, value=prev)
                elif abs(current-prev) > 1e-5:
                    raise RuntimeError("Concurrent change. Left untouched: "+name)
            print("restored", verify(original, read()), flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("project")
    parser.add_argument("track", type=int)
    parser.add_argument("device", type=int)
    parser.add_argument("--round-trip", action="store_true")
    a = parser.parse_args()
    check(a.project, a.track, a.device, a.round_trip)
