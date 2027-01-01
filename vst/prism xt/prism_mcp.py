"""Prism XT stdio MCP server backed by Bitwig MCP's guarded plug-in tools."""
import json
import math
from pathlib import Path
import random
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "bitwig-mcp/tools"))
from check_synth import call

PRODUCT = "vst3:abcdef019182faeb4270546c50725874"
PAGES = {"prism_set_macro": ["Easy"], "prism_set_layer": ["Air", "Main", "Body", "Core", "Sub", "Noise"],
         "prism_set_unison": ["Saw", "Smart"], "prism_set_motion": ["Motion"]}
ADDRESS = dict(project_name={"type": "string", "minLength": 1},
               track_index={"type": "integer", "minimum": 0}, device_index={"type": "integer", "minimum": 0})


def schema(name, text, extra=None):
    props = {**ADDRESS, **(extra or {})}
    return dict(name=name, description=text, inputSchema=dict(type="object", properties=props,
                required=list(props), additionalProperties=False))


TOOLS = [schema("prism_get_state", "List normalized Prism XT parameters"),
         schema("prism_generate_variations", "Preview five macro variations without writing",
                {"seed": {"type": "integer"}}),
         schema("prism_analyze", "Report active layer levels and stereo configuration, not audio measurements")]
for tool, pages in PAGES.items():
    TOOLS.append(schema(tool, "Set one normalized parameter. Use the exact PX name from prism_get_state.",
                        {"page": {"type": "string", "enum": pages}, "name": {"type": "string"},
                         "value": {"type": "number", "minimum": 0, "maximum": 1}}))


def execute(name, args, invoke=call):
    spec = next(t["inputSchema"] for t in TOOLS if t["name"] == name)
    if set(args) != set(spec["required"]):
        raise ValueError("Unexpected or missing arguments")
    for key, desc in spec["properties"].items():
        value = args[key]
        if desc["type"] == "integer" and (type(value) is not int or value < desc.get("minimum", value)):
            raise ValueError(key)
        if desc["type"] == "string" and (not isinstance(value, str) or not value.strip()):
            raise ValueError(key)
    target = {k: args[k] for k in ADDRESS}

    def status(**params):
        s = invoke("plugin_status", **target, **params)
        if ":".join(s["plugin_id"].lower().split(":")[:2]) != PRODUCT:
            raise ValueError("Expected Prism XT")
        return s

    status()
    rows = invoke("plugin_parameters", track_index=args["track_index"], device_index=args["device_index"])
    values = {}
    for r in rows["parameters"]:
        label = r["name"]
        if label.startswith("PX "):
            if label in values or not math.isfinite(r["value"]):
                raise ValueError("Ambiguous or invalid Prism parameter")
            values[label] = r
    if "PX Engine Prism" not in values:
        raise ValueError("Prism parameters unavailable")
    snapshot = {k: r["value"] for k, r in values.items()}
    if name == "prism_get_state":
        return snapshot
    if name == "prism_generate_variations":
        rng = random.Random(args["seed"])
        return [{k: min(1, max(0, snapshot[k]+rng.uniform(-.12, .12))) for k in sorted(snapshot)
                 if k.startswith("PX Easy ") and k != "PX Easy Output"} for _ in range(5)]
    if name == "prism_analyze":
        layers = PAGES["prism_set_layer"]
        solo = any(snapshot[f"PX {p} Solo"] > .5 for p in layers)
        return {"levels": {p: snapshot[f"PX {p} Level"] for p in layers
                           if snapshot[f"PX {p} Mute"] < .5 and (not solo or snapshot[f"PX {p} Solo"] > .5)},
                "mono": snapshot["PX Smart Mono"], "width": snapshot["PX Easy Width"]}
    page, key, v = args["page"], args["name"], args["value"]
    if page not in PAGES[name] or not key.startswith(f"PX {page} ") or key not in values:
        raise ValueError("Invalid parameter or page")
    if type(v) not in (float, int) or not 0 <= v <= 1:
        raise ValueError("Use normalized values in [0,1]")
    # Reject unsnapped discrete settings before issuing a write ticket.
    label = key[len(f"PX {page} "):]
    steps = {"Voices": 31, "Curve": 3, "Division": 5, "Shape": 3, "Octave": 6}.get(label)
    if page == "Smart" or label in ("Mute", "Solo", "Retrigger"):
        steps = 1
    if steps and abs(v*steps-round(v*steps)) > 1e-5:
        raise ValueError(f"Use an integer multiple of 1/{steps}")
    if ((page in ("Sub", "Core", "Noise") and label == "Detune") or
            (page in ("Sub", "Core") and label == "Width") or
            (page == "Noise" and label == "Octave")):
        raise ValueError("This layer does not use the selected control")
    path = values[key]["parameter"]
    before = status(parameter=path)
    if before["name"] != key or before["value"] != snapshot[key] or before["transport_blocks_write"]:
        raise ValueError("Target changed or transport active")
    invoke("plugin_set_checked", target_id=before["target_id"], **{"from": before["value"], "to": v})
    after = status(parameter=path)
    if after["name"] != key or abs(after["value"]-v) > 1e-5:
        raise RuntimeError(f"Write not confirmed. Reinspect {key}, observed {after['value']}")
    return {key: after["value"]}


def serve():
    for line in sys.stdin:
        msg = {}
        try:
            msg = json.loads(line)
            if "id" not in msg:
                continue
            method = msg["method"]
            if method == "initialize":
                result = dict(protocolVersion="2024-11-05", capabilities={"tools": {}},
                              serverInfo=dict(name="prism-xt", version="1.0"))
            elif method == "tools/list":
                result = {"tools": TOOLS}
            elif method == "tools/call":
                p = msg["params"]
                try:
                    data = execute(p["name"], p["arguments"])
                    result = dict(content=[dict(type="text", text=json.dumps(data))])
                except Exception as exc:
                    result = dict(isError=True, content=[dict(type="text", text=str(exc))])
            elif method == "ping":
                result = {}
            else:
                raise ValueError("Method not found")
            reply = {"result": result}
        except Exception as exc:
            reply = {"error": {"code": -32601, "message": str(exc)}}
        print(json.dumps(dict(jsonrpc="2.0", id=msg.get("id"), **reply)), flush=True)


if __name__ == "__main__":
    serve()
