#!/usr/bin/env python3
"""Discover and call the current local Bitwig MCP tools in a fresh session."""

import argparse
import json
import subprocess
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

# midi-copy also loads this file with runpy, outside the tools directory.
if str(Path(__file__).resolve().parent) not in sys.path:
    sys.path.insert(0, str(Path(__file__).resolve().parent))
import studio


class McpError(Exception):
    pass


class BitwigMcp:
    def __init__(self, port, timeout):
        self.url = f"http://127.0.0.1:{port}/mcp"
        self.timeout = timeout
        self.headers = {
            "Content-Type": "application/json",
            "Accept": "application/json, text/event-stream",
        }
        self.request_id = 0

    def connect(self):
        result = self.request("initialize", {
            "protocolVersion": "2025-03-26",
            "capabilities": {},
            "clientInfo": {"name": "bitwig-mcp-cli", "version": "1"},
        })
        self.headers["MCP-Protocol-Version"] = result["protocolVersion"]
        self.request("notifications/initialized", {}, notification=True)

    def request(self, method, params, *, notification=False):
        self.request_id += 1
        request_id = self.request_id
        message = {"jsonrpc": "2.0", "method": method, "params": params}
        if not notification:
            message["id"] = request_id
        request = urllib.request.Request(
            self.url, json.dumps(message).encode(), self.headers, method="POST"
        )
        with urllib.request.urlopen(request, timeout=self.timeout) as response:
            session = response.headers.get("Mcp-Session-Id")
            if session:
                self.headers["Mcp-Session-Id"] = session
            if notification:
                return None
            if response.headers.get_content_type() == "text/event-stream":
                payload = self.read_event(response, request_id)
            else:
                payload = json.load(response)
        if payload.get("id") != request_id:
            raise McpError("Received an unexpected MCP response")
        if "error" in payload:
            raise McpError(payload["error"].get("message", "MCP request failed"))
        return payload["result"]

    @staticmethod
    def read_event(response, request_id):
        data = []
        for raw_line in response:
            line = raw_line.decode("utf-8").rstrip("\r\n")
            if line.startswith("data:"):
                data.append(line[5:].removeprefix(" "))
            elif not line and data:
                payload = json.loads("\n".join(data))
                if isinstance(payload, dict) and payload.get("id") == request_id:
                    return payload
                data.clear()
        raise McpError("MCP event stream ended before the reply")

    def tools(self):
        params = {}
        while True:
            result = self.request("tools/list", params)
            yield from result["tools"]
            cursor = result.get("nextCursor")
            if not cursor:
                return
            params = {"cursor": cursor}

    def close(self):
        if "Mcp-Session-Id" not in self.headers:
            return
        request = urllib.request.Request(self.url, headers=self.headers, method="DELETE")
        try:
            with urllib.request.urlopen(request, timeout=min(self.timeout, 2)):
                pass
        except (urllib.error.URLError, TimeoutError):
            pass


def connect(port, timeout, wait, required=None):
    deadline = time.monotonic() + wait
    while True:
        client = BitwigMcp(port, timeout)
        try:
            client.connect()
            tools = {entry["name"]: entry for entry in client.tools()}
            client.workflows = set(studio.TOOLS).difference(tools)
            tools.update({k: v for k, v in studio.schemas().items() if k in client.workflows})
            if required is None or required in tools:
                return client, tools
            raise McpError(f"{required} is not registered by the running Bitwig extension")
        except (urllib.error.URLError, TimeoutError, McpError, ValueError, KeyError):
            client.close()
            if time.monotonic() >= deadline:
                raise
            time.sleep(min(0.5, max(0, deadline - time.monotonic())))


def open_companion(tool, result):
    data = json.loads(result["content"][0]["text"])["data"]
    manifest = Path(data["manifest_path"]).resolve(strict=True)
    if tool == "production_audition":
        if manifest.name != "production.json" or not manifest.is_file():
            raise McpError("Expected a completed production audition")
    else:
        kind = tool.split("_", 1)[0]
        batches = (Path.home() / ".bitwig-mcp" / f"{kind}-audition-batches").resolve()
        if manifest.name != "manifest.json" or manifest.parent.parent != batches or not manifest.is_file():
            raise McpError("Unexpected audition manifest path")
    app = Path(__file__).resolve().parents[2] / "X-TOUCH MINI Companion/dist/X-TOUCH MINI Companion.app"
    subprocess.run(["/usr/bin/open", "-a", str(app), str(manifest)], check=True)


def diagnose(client, tools):
    import filecmp
    import re
    root = Path(__file__).resolve().parents[1]
    source = root / "src/main/java/io/github/march7/bitwigmcp/mcp/tool/FinishingTool.java"
    expected = set(re.findall(r'new Spec\("([a-z_]+)"', source.read_text()))
    version = re.search(r"(?m)^version=(.+)$", (root / "gradle.properties").read_text())[1].strip()
    built = root / "build/extensions/BitwigMCP.bwextension"
    installed = Path.home() / "Documents/Bitwig Studio/Extensions" / built.name
    same = filecmp.cmp(built, installed, shallow=False) if built.is_file() and installed.is_file() else None
    snapshot = client.request("tools/call", {"name": "project_snapshot", "arguments": {}})
    body = json.loads(snapshot["content"][0]["text"])
    live = body.get("data", body).get("bitwig_mcp_version")
    related = {"synth_initialize", "mixer_inspect", "automation_batch_set",
               "automation_generate_lfo", "automation_generate_curve", "fm4_patch", "polysynth_patch", "phase4_insert", "phase4_bass", "phase4_stack", "phase4_patch", "grid_patch",
               "native_preset_search", "polymer_curve", "polymer_layer", "polymer_insert", "polymer_parameters", "polymer_patch"}
    missing = sorted((expected | related).difference(tools))
    return {"source_version": version, "running_version": live, "tool_count": len(tools) - len(client.workflows), "workflow_count": len(client.workflows),
            "checked_finishing_tools": len(expected), "checked_related_tools": sorted(related),
            "missing": missing,
            "default_install_matches_build": same, "running_features_match": bool(expected) and live == version and not missing}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--port", type=int, default=61169)
    parser.add_argument("--timeout", type=float, help="Seconds per request (15 by default, 720 for transcription, 120 for track and kit tools, longer for mix and chain exports)")
    parser.add_argument("--wait", type=float, default=0, help="Seconds to wait for Bitwig or the named tool")
    actions = parser.add_subparsers(dest="action", required=True)
    actions.add_parser("stdio", help="Expose Bitwig and studio workflows to MCP clients")
    actions.add_parser("doctor", help="Compare live production tools with source and local build")
    list_parser = actions.add_parser("list", help="List current tool names")
    list_parser.add_argument("--schema", action="store_true", help="Include full schemas")
    call_parser = actions.add_parser("call", help="Call a tool from the current tool list")
    call_parser.add_argument("tool")
    call_parser.add_argument("arguments", help="JSON object of arguments, or - for stdin")
    call_parser.add_argument("--open-companion", action="store_true",
                             help="Open the generated sample, preset or production audition in X-TOUCH MINI Companion")
    args = parser.parse_args()
    if args.action == "call" and args.open_companion and args.tool not in ("sample_audition_batch", "preset_audition_batch","production_audition"):
        parser.error("--open-companion requires sample_audition_batch, preset_audition_batch or production_audition")
    if args.timeout is None:
        tool = getattr(args, "tool", None)
        if args.action=="stdio" or tool in studio.TOOLS or tool in ("mix_analyze_masking", "sidechain_trigger", "track_batch_create", "drum_pad_mixer", "reference_compare", "arrangement_compose_sections", "synth_bank_capture", "synth_bank_restore", "synth_validate_sound", "synth_bank_save", "synth_bank_validate", "synth_bank_audition", "synth_bank_normalize", "mix_compare_sections", "music_preview", "mix_analyze_sections", "master_finalize", "render_batch", "master_analyze", "master_export", "master_loudness_target", "master_ab", "project_export_bundle", "project_quality_check", "project_collect_samples", "sidechain_auto_setup", "preset_recommend_audio", "master_chain_create", "prism_analyze", "mix_auto_balance", "mix_analyze", "mix_balance", "device_chain_save", "device_chain_restore"):
            args.timeout = 2100
        elif tool == "arrangement_transcribe_to_midi":
            args.timeout = 720
        elif tool in ("device_insert", "arrangement_expand", "arrangement_batch_create", "automation_batch_set", "automation_generate_lfo", "track_analyze", "track_render", "drum_kit_build", "batch_ab", "batch_apply",
                      "batch_revert", "batch_plan", "track_snapshot", "track_restore"):
            args.timeout = 120
        else:
            args.timeout = 15
    if not 1 <= args.port <= 65535 or not args.timeout > 0 or not args.wait >= 0:
        parser.error("Specify a valid port, positive timeout, and nonnegative wait")
    if args.action=="stdio":
        return studio.serve(connect,args.port,args.timeout,args.wait)
    client = None
    try:
        if args.action == "call":
            arguments = json.load(sys.stdin) if args.arguments == "-" else json.loads(args.arguments)
            if not isinstance(arguments, dict):
                raise McpError("Tool arguments must be a JSON object")
        client, tools = connect(args.port, args.timeout, args.wait, getattr(args, "tool", None))
        if args.action == "doctor":
            result = diagnose(client, tools)
        elif args.action == "list":
            result = list(tools.values()) if args.schema else sorted(tools)
        else:
            if args.tool in client.workflows:
                result = studio.result(client,args.tool,arguments)
            else:
                result = client.request("tools/call", {"name": args.tool, "arguments": arguments})
        print(json.dumps(result, ensure_ascii=False, indent=2))
        if args.action == "call" and args.open_companion and not result.get("isError") and not (args.tool=="production_audition" and arguments.get("dry_run",True)):
            try:
                open_companion(args.tool, result)
            except (OSError, subprocess.CalledProcessError, KeyError, TypeError, ValueError, IndexError, McpError) as error:
                raise McpError(f"Audition created but Companion could not open it: {error}") from error
        if args.action == "doctor":
            return int(not result["running_features_match"])
        return int(args.action == "call" and result.get("isError", False))
    except (urllib.error.URLError, TimeoutError, McpError, ValueError, KeyError) as failure:
        print(str(failure), file=sys.stderr)
        return 1
    finally:
        if client is not None:
            client.close()


if __name__ == "__main__":
    sys.exit(main())
