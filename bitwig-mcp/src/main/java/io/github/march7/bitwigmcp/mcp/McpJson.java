package io.github.march7.bitwigmcp.mcp;

import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.json.McpJsonMapperSupplier;
import io.modelcontextprotocol.json.jackson3.JacksonMcpJsonMapper;
import io.modelcontextprotocol.json.jackson3.JacksonMcpJsonMapperSupplier;
import io.modelcontextprotocol.json.schema.JsonSchemaValidatorSupplier;
import io.modelcontextprotocol.json.schema.jackson3.JacksonJsonSchemaValidatorSupplier;

import java.lang.reflect.Method;

import tools.jackson.databind.json.JsonMapper;

/**
 * Shared MCP JSON mapper used by SDK 2.x APIs.
 */
public final class McpJson {
    static {
        configureSdkDefaults();
    }

    public static final McpJsonMapper MAPPER = new JacksonMcpJsonMapper(JsonMapper.shared());

    private McpJson() {
    }

    private static void configureSdkDefaults() {
        try {
            McpJsonDefaults defaults = new McpJsonDefaults();

            Method setMapperSupplier = McpJsonDefaults.class.getDeclaredMethod(
                "setMcpJsonMapperSupplier",
                McpJsonMapperSupplier.class
            );
            setMapperSupplier.setAccessible(true);
            setMapperSupplier.invoke(defaults, new JacksonMcpJsonMapperSupplier());

            Method setValidatorSupplier = McpJsonDefaults.class.getDeclaredMethod(
                "setJsonSchemaValidatorSupplier",
                JsonSchemaValidatorSupplier.class
            );
            setValidatorSupplier.setAccessible(true);
            setValidatorSupplier.invoke(defaults, new JacksonJsonSchemaValidatorSupplier());
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }
}
