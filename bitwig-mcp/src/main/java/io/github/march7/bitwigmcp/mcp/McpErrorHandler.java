package io.github.march7.bitwigmcp.mcp;

import io.github.march7.bitwigmcp.common.error.BitwigApiException;
import io.github.march7.bitwigmcp.common.error.ErrorCode;
import io.github.march7.bitwigmcp.common.error.BitwigMcpErrorHandler;
import io.github.march7.bitwigmcp.common.logging.StructuredLogger;
import io.modelcontextprotocol.spec.McpSchema;

import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * Centralized MCP error handling utility for consistent tool response formatting.
 * Ensures all MCP tools return standardized JSON response format with proper error handling.
 */
public class McpErrorHandler {

    /**
     * Creates a standardized MCP success response.
     *
     * @param data The success data to include in the response
     * @return A McpSchema.CallToolResult with success response
     */
    public static McpSchema.CallToolResult createSuccessResponse(Object data) {
        // For MCP tools, return the data directly as per API specification
        // The response format should match the API reference exactly
        Map<String, Object> response = Map.of(
            "status", "success",
            "data", data
        );
        String jsonResponse = BitwigMcpErrorHandler.toJsonString(response);
        McpSchema.TextContent textContent = new McpSchema.TextContent(jsonResponse);
        return McpSchema.CallToolResult.builder()
            .addContent(textContent)
            .isError(false)
            .build();
    }

    /**
     * Creates a success response containing compact JSON metadata and a PNG image.
     */
    public static McpSchema.CallToolResult createImageSuccessResponse(Object data, byte[] png) {
        Map<String, Object> response = Map.of(
            "status", "success",
            "data", data
        );
        McpSchema.TextContent textContent = new McpSchema.TextContent(
            BitwigMcpErrorHandler.toJsonString(response)
        );
        McpSchema.ImageContent imageContent = new McpSchema.ImageContent(
            null,
            Base64.getEncoder().encodeToString(png),
            "image/png"
        );
        return McpSchema.CallToolResult.builder()
            .addContent(textContent)
            .addContent(imageContent)
            .isError(false)
            .build();
    }

    /**
     * Creates a standardized MCP error response from a BitwigApiException.
     *
     * @param exception The BitwigApiException to convert
     * @param logger The structured logger for error recording
     * @return A McpSchema.CallToolResult with error response
     */
    public static McpSchema.CallToolResult createErrorResponse(BitwigApiException exception, StructuredLogger logger) {
        // For MCP tools, return the error in the API format directly
        Map<String, Object> response = Map.of(
            "status", "error",
            "error", Map.of(
                "code", exception.getErrorCode().getCode(),
                "message", exception.getMessage(),
                "operation", exception.getOperation()
            )
        );
        String jsonResponse = BitwigMcpErrorHandler.toJsonString(response);
        McpSchema.TextContent textContent = new McpSchema.TextContent(jsonResponse);
        return McpSchema.CallToolResult.builder()
            .addContent(textContent)
            .isError(true)
            .build();
    }

    /**
     * Creates a standardized MCP error response from a generic exception.
     *
     * @param exception The exception to convert
     * @param operation The operation that failed
     * @param logger The structured logger for error recording
     * @return A McpSchema.CallToolResult with error response
     */
    public static McpSchema.CallToolResult createErrorResponse(Exception exception, String operation, StructuredLogger logger) {
        BitwigApiException bitwigException = BitwigApiException.fromException(operation, exception);
        return createErrorResponse(bitwigException, logger);
    }

    /**
     * Creates a standardized MCP error response with custom error details.
     *
     * @param errorCode The error code
     * @param message The error message
     * @param operation The operation that failed
     * @return A McpSchema.CallToolResult with error response
     */
    public static McpSchema.CallToolResult createErrorResponse(ErrorCode errorCode, String message, String operation) {
        Map<String, Object> response = Map.of(
            "status", "error",
            "error", Map.of(
                "code", errorCode.getCode(),
                "message", message,
                "operation", operation
            )
        );
        String jsonResponse = BitwigMcpErrorHandler.toJsonString(response);
        McpSchema.TextContent textContent = new McpSchema.TextContent(jsonResponse);
        return McpSchema.CallToolResult.builder()
            .addContent(textContent)
            .isError(true)
            .build();
    }

    /**
     * Executes a tool operation with standardized error handling and response formatting.
     *
     * @param operation The operation name for error context
     * @param logger The structured logger
     * @param task The tool operation to execute
     * @return A McpSchema.CallToolResult with success or error response
     */
    public static McpSchema.CallToolResult executeWithErrorHandling(String operation, StructuredLogger logger, ToolOperation task) {
        String operationId = logger.generateOperationId();
        StructuredLogger.TimedOperation timedOperation = logger.startTimedOperation(operationId, operation, null);

        try {
            Object result = task.execute();
            timedOperation.success(result);
            return createSuccessResponse(result);
        } catch (BitwigApiException e) {
            timedOperation.failure(e.getErrorCode(), e.getMessage());
            return createErrorResponse(e, logger);
        } catch (Exception e) {
            ErrorCode errorCode = ErrorCode.fromException(e);
            timedOperation.failure(errorCode, e.getMessage());
            return createErrorResponse(e, operation, logger);
        }
    }

    /**
     * Executes a tool operation with parameter validation and standardized error handling.
     *
     * @param operation The operation name for error context
     * @param arguments The tool arguments to validate
     * @param logger The structured logger
     * @param validator The parameter validation function
     * @param task The tool operation to execute with validated parameters
     * @return A McpSchema.CallToolResult with success or error response
     */
    public static <T> McpSchema.CallToolResult executeWithValidation(
            String operation,
            Map<String, Object> arguments,
            StructuredLogger logger,
            ParameterValidator<T> validator,
            ToolOperationWithParams<T> task) {

        String operationId = logger.generateOperationId();
        StructuredLogger.TimedOperation timedOperation = logger.startTimedOperation(operationId, operation, arguments);

        try {
            // Validate parameters
            T validatedParams = validator.validate(arguments, operation);

            // Execute operation with validated parameters
            Object result = task.execute(validatedParams);

            timedOperation.success(result);
            return createSuccessResponse(result);
        } catch (BitwigApiException e) {
            timedOperation.failure(e.getErrorCode(), e.getMessage());
            return createErrorResponse(e, logger);
        } catch (Exception e) {
            ErrorCode errorCode = ErrorCode.fromException(e);
            timedOperation.failure(errorCode, e.getMessage());
            return createErrorResponse(e, operation, logger);
        }
    }

    /**
     * Functional interface for tool operations that return a result.
     */
    @FunctionalInterface
    public interface ToolOperation {
        Object execute() throws Exception;
    }

    /**
     * Functional interface for tool operations that take validated parameters.
     */
    @FunctionalInterface
    public interface ToolOperationWithParams<T> {
        Object execute(T validatedParams) throws Exception;
    }

    /**
     * Functional interface for parameter validation.
     */
    @FunctionalInterface
    public interface ParameterValidator<T> {
        T validate(Map<String, Object> arguments, String operation) throws BitwigApiException;
    }
}
