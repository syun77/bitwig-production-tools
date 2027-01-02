"""Compose local studio tools with the Bitwig extension over MCP stdio."""

import json
import sys

from . import automation, master, midi, mix, project, synth  # noqa: F401
from .core import TOOLS, result


def schemas():
    return {k: spec for k, (_, spec) in TOOLS.items()}


def serve(connect, port, timeout, wait):
    """One JSON-RPC message per line. Bind all Bitwig requests to one MCP session."""
    client = None
    registered = {}
    try:
        for line in sys.stdin:
            request_id = None
            try:
                msg = json.loads(line)
                if "id" not in msg:
                    continue
                request_id = msg["id"]
                method = msg["method"]
                params = msg.get("params", {})
                if method == "initialize":
                    version = params.get("protocolVersion")
                    if version not in ("2024-11-05", "2025-03-26", "2025-06-18", "2025-11-25"):
                        version = "2025-03-26"
                    data = {
                        "protocolVersion": version,
                        "capabilities": {"tools": {}},
                        "serverInfo": {"name": "bitwig-studio-workflows", "version": "0.26.0"},
                    }
                elif method == "ping":
                    data = {}
                elif method in ("tools/list", "tools/call"):
                    if client is None:
                        client, registered = connect(port, timeout, wait)
                    if method == "tools/list":
                        data = {"tools": list(registered.values())}
                    elif params["name"] in client.workflows:
                        data = result(client, params["name"], params.get("arguments", {}))
                    else:
                        data = client.request(method, params)
                else:
                    raise LookupError("Unknown MCP method")
                reply = {"jsonrpc": "2.0", "id": request_id, "result": data}
            except Exception as e:  # noqa: BLE001 - keep the JSON-RPC stream alive
                reply = {
                    "jsonrpc": "2.0",
                    "id": request_id,
                    "error": {
                        "code": -32601 if isinstance(e, LookupError) else -32603,
                        "message": str(e),
                    },
                }
            print(json.dumps(reply, ensure_ascii=False), flush=True)
    finally:
        if client:
            client.close()
