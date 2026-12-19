# Bitwig MCP

Bitwig Studio extension that exposes an MCP server for reading and editing Bitwig projects.

Default MCP endpoint:

```text
http://localhost:61169/mcp
```

## Build

```powershell
.\gradlew.bat build
```

This compiles the extension and writes:

```text
build\extensions\BitwigMCP.bwextension
```

## Test

```powershell
.\gradlew.bat test
```

## Install Dev Extension

```powershell
.\gradlew.bat installDevExtension
```

The install task copies `BitwigMCP.bwextension` to the local Bitwig Studio Extensions directory.
