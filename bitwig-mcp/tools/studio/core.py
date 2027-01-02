"""Shared tool registration, checked project access and rollback."""

import inspect
import json
import math
from contextlib import contextmanager
from pathlib import Path
from typing import get_args

TOOLS = {}
SCHEMAS = {str: "string", int: "integer", float: "number", bool: "boolean", dict: "object", list: "array"}


def require(ok, reason):
    if not ok:
        raise ValueError(reason)


def bounded(x, low, high):
    require(
        type(x) in (float, int) and math.isfinite(x) and low <= x <= high,
        f"Expected {low}..{high}, got {x!r}",
    )
    return x


def output(path, directory=False):
    p = Path(path)
    require(
        p.is_absolute() and not p.exists() and not p.is_symlink() and p.parent.is_dir(),
        "Supply a new absolute path in an existing directory",
    )
    if directory:
        p.mkdir()
    return p


def save(path, value):
    with path.open("x", encoding="utf8") as f:
        json.dump(value, f, ensure_ascii=False, allow_nan=False, indent=2)


def tool(*names):
    def register(fn):
        fields = {}
        required = []
        for key, p in list(inspect.signature(fn).parameters.items())[1:]:
            info = {"type": SCHEMAS[(get_args(p.annotation) or (p.annotation,))[0]]}
            if p.default is p.empty:
                required.append(key)
            elif p.default is not None:
                info["default"] = p.default
            fields[key] = info
        for name in names or [fn.__name__]:
            assert name not in TOOLS
            TOOLS[name] = (
                fn,
                {
                    "name": name,
                    "description": fn.__doc__,
                    "inputSchema": {
                        "type": "object",
                        "properties": fields,
                        "required": required,
                        "additionalProperties": False,
                    },
                },
            )
        return fn

    return register


class Session:
    def __init__(self, client, name, project):
        self.client, self.name, self.project = client, name, project

    def call(self, name, **args):
        result = self.client.request("tools/call", {"name": name, "arguments": args})
        text = result["content"][0]["text"]
        if result.get("isError"):
            raise RuntimeError(f"{name}: {text[:800]}")
        body = json.loads(text)
        require("data" in body, text[:800])
        return body["data"]

    def guard(self, stopped=True):
        s = self.call("project_snapshot")
        require(self.project and self.project == s["project_name"], "Active project mismatch")
        if stopped:
            t = s["transport"]
            require(
                s["audio_engine_active"] and not t["playing"] and not t["recording"],
                "Activate engine and stop playback and recording",
            )
        return s

    def edit(self, name, **kw):
        self.guard()
        return self.call(name, project_name=self.project, **kw)

    def chain(self, track):
        return self.call("device_chain_list", track_index=track)["devices"]


@contextmanager
def rollback(always=False):
    actions = []
    failed = True
    try:
        yield actions
        failed = False
    finally:
        if failed or always:
            errors = []
            for action in reversed(actions):
                try:
                    action()
                except Exception as e:  # noqa: BLE001 - attempt remaining compensating actions
                    errors.append(str(e))
            if errors:
                raise RuntimeError("Rollback incomplete: " + " / ".join(errors))


def invoke(client, name, args):
    fn, schema = TOOLS[name]
    spec = schema["inputSchema"]
    require(isinstance(args, dict) and args.keys() <= spec["properties"].keys(), "Unknown arguments")
    require(set(spec["required"]) <= args.keys(), "Required fields: " + str(spec["required"]))
    for k, v in args.items():
        kind = spec["properties"][k]["type"]
        require(SCHEMAS.get(type(v)) == kind or (kind == "number" and type(v) is int), "Invalid " + k)
        if k.endswith("_index"):
            require(v >= 0, "Negative index")
    ctx = Session(client, name, args.get("project_name"))
    if ctx.project is not None:
        ctx.guard(False)
    return fn(ctx, **args)


def result(client, name, args):
    try:
        data = invoke(client, name, args)
        body = json.dumps({"status": "success", "data": data}, ensure_ascii=False, allow_nan=False)
        return {"content": [{"type": "text", "text": body}], "isError": False}
    except Exception as e:  # noqa: BLE001 - report tool errors to the MCP caller
        body = json.dumps(
            {"status": "error", "error": {"operation": name, "message": str(e)}}, ensure_ascii=False
        )
        return {"content": [{"type": "text", "text": body}], "isError": True}
