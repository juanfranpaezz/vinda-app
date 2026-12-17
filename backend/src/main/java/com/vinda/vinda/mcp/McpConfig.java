package com.vinda.vinda.mcp;

import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Spring AI MCP Server configuration.
 *
 * Registers McpVindaTools as a ToolCallbackProvider so that the Spring AI
 * MCP autoconfigure picks up all @Tool-annotated methods and exposes them
 * over the SSE/WebMVC transport at /mcp/sse.
 *
 * Claude Desktop config (claude_desktop_config.json):
 * {
 *   "mcpServers": {
 *     "vinda": {
 *       "url": "http://localhost:8080/mcp/sse",
 *       "headers": { "Authorization": "Bearer <JWT>" }
 *     }
 *   }
 * }
 *
 * @since 2026-04-10 (Kaszek x Anthropic Hackathon)
 */
@Configuration
public class McpConfig {

    /**
     * Registers all @Tool methods in McpVindaTools with the MCP server.
     * The autoconfigure bean (MpcServerAutoConfiguration) injects all
     * ToolCallbackProvider beans automatically.
     */
    @Bean
    public ToolCallbackProvider vindaToolCallbackProvider(McpVindaTools mcpVindaTools) {
        return MethodToolCallbackProvider.builder()
                .toolObjects(mcpVindaTools)
                .build();
    }
}
