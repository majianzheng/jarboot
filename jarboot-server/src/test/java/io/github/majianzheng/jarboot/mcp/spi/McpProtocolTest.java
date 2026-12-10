package io.github.majianzheng.jarboot.mcp.spi;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.majianzheng.jarboot.api.mcp.JarbootMcpServer;
import io.github.majianzheng.jarboot.api.mcp.McpJson;
import io.github.majianzheng.jarboot.api.mcp.McpTool;
import org.junit.Assert;
import org.junit.Test;

import java.util.List;

/**
 * MCP over HTTP 协议层（JSON-RPC 2.0）单元测试。
 * @author majianzheng
 */
public class McpProtocolTest {

    private JarbootMcpServer serverWithFakeTool() {
        McpTool fake = new McpTool("fake_echo",
                "echo tool",
                McpJson.objectSchema(),
                params -> "hello " + (null == params.get("name") ? "" : params.get("name").asText()));
        return new JarbootMcpServer(List.of(fake), "3.4.0");
    }

    @Test
    public void initializeEchoesProtocolVersion() {
        String line = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\","
                + "\"params\":{\"protocolVersion\":\"2024-11-05\",\"capabilities\":{},\"clientInfo\":{}}}";
        JsonNode resp = McpJson.parse(serverWithFakeTool().dispatch(line));
        Assert.assertEquals(1, resp.get("id").asInt());
        Assert.assertEquals("2024-11-05", resp.get("result").get("protocolVersion").asText());
        Assert.assertEquals("jarboot", resp.get("result").get("serverInfo").get("name").asText());
        Assert.assertEquals("3.4.0", resp.get("result").get("serverInfo").get("version").asText());
        Assert.assertFalse(resp.get("result").get("capabilities").get("tools").isNull());
        Assert.assertTrue(resp.get("result").get("instructions").asText().contains("HTTP"));
    }

    @Test
    public void initializeWithVersionSupplierDefaultsWhenBlank() {
        JarbootMcpServer server = new JarbootMcpServer(List.of(), null);
        JsonNode resp = McpJson.parse(server.dispatch(
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\"}"));
        Assert.assertEquals("3.3.0", resp.get("result").get("serverInfo").get("version").asText());
    }

    @Test
    public void initializedNotificationNoResponse() {
        Assert.assertNull(serverWithFakeTool().dispatch("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}"));
        Assert.assertNull(serverWithFakeTool().dispatch("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/cancelled\"}"));
    }

    @Test
    public void pingReturnsEmptyResult() {
        JsonNode resp = McpJson.parse(serverWithFakeTool().dispatch("{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"ping\"}"));
        Assert.assertEquals(2, resp.get("id").asInt());
        Assert.assertTrue(resp.get("result").isObject());
    }

    @Test
    public void toolsListContainsFakeTool() {
        JsonNode resp = McpJson.parse(serverWithFakeTool().dispatch("{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/list\"}"));
        boolean found = false;
        for (JsonNode tool : resp.get("result").get("tools")) {
            if ("fake_echo".equals(tool.get("name").asText())) {
                found = true;
                Assert.assertEquals("object", tool.get("inputSchema").get("type").asText());
                Assert.assertEquals("echo tool", tool.get("description").asText());
            }
        }
        Assert.assertTrue(found);
    }

    @Test
    public void toolsCallReturnsTextContent() {
        String line = "{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"tools/call\","
                + "\"params\":{\"name\":\"fake_echo\",\"arguments\":{\"name\":\"jarboot\"}}}";
        JsonNode resp = McpJson.parse(serverWithFakeTool().dispatch(line));
        Assert.assertFalse(resp.has("error"));
        Assert.assertEquals("hello jarboot", resp.get("result").get("content").get(0).get("text").asText());
        Assert.assertFalse(resp.get("result").get("isError").asBoolean());
    }

    @Test
    public void toolsCallUnknownToolReturnsIsError() {
        String line = "{\"jsonrpc\":\"2.0\",\"id\":5,\"method\":\"tools/call\","
                + "\"params\":{\"name\":\"not_exist\",\"arguments\":{}}}";
        JsonNode resp = McpJson.parse(serverWithFakeTool().dispatch(line));
        Assert.assertTrue(resp.get("result").get("isError").asBoolean());
        Assert.assertTrue(resp.get("result").get("content").get(0).get("text").asText().contains("not_exist"));
    }

    @Test
    public void toolsCallHandlerErrorReturnsIsError() {
        McpTool failing = new McpTool("boom", "boom tool", McpJson.objectSchema(), params -> {
            throw new IllegalStateException("internal boom");
        });
        String line = "{\"jsonrpc\":\"2.0\",\"id\":6,\"method\":\"tools/call\","
                + "\"params\":{\"name\":\"boom\",\"arguments\":{}}}";
        JsonNode resp = McpJson.parse(new JarbootMcpServer(List.of(failing)).dispatch(line));
        Assert.assertTrue(resp.get("result").get("isError").asBoolean());
        Assert.assertTrue(resp.get("result").get("content").get(0).get("text").asText().contains("internal boom"));
    }

    @Test
    public void toolsCallBadParamsReturnsInvalidParamsError() {
        JsonNode noName = McpJson.parse(serverWithFakeTool().dispatch(
                "{\"jsonrpc\":\"2.0\",\"id\":7,\"method\":\"tools/call\",\"params\":{}}"));
        Assert.assertEquals(-32602, noName.get("error").get("code").asInt());
        JsonNode badParams = McpJson.parse(serverWithFakeTool().dispatch(
                "{\"jsonrpc\":\"2.0\",\"id\":8,\"method\":\"tools/call\",\"params\":{\"name\":\"fake_echo\",\"arguments\":5}}"));
        // arguments 非对象时仍交给工具，工具返回默认空参数
        Assert.assertFalse(badParams.has("error"));
    }

    @Test
    public void unknownMethodReturnsError() {
        JsonNode resp = McpJson.parse(serverWithFakeTool().dispatch("{\"jsonrpc\":\"2.0\",\"id\":9,\"method\":\"foo\"}"));
        Assert.assertEquals(-32601, resp.get("error").get("code").asInt());
    }

    @Test
    public void parseErrorReturnsParseError() {
        JsonNode resp = McpJson.parse(serverWithFakeTool().dispatch("{not-json"));
        Assert.assertEquals(-32700, resp.get("error").get("code").asInt());
    }

    @Test
    public void blankAndMissingMethodAreHandled() {
        Assert.assertNull(serverWithFakeTool().dispatch("  "));
        JsonNode resp = McpJson.parse(serverWithFakeTool().dispatch("{\"jsonrpc\":\"2.0\",\"id\":10}"));
        Assert.assertEquals(-32600, resp.get("error").get("code").asInt());
    }

    @Test
    public void resourcesAndPromptsListsAreEmptyObjects() {
        for (String method : new String[]{"resources/list", "prompts/list"}) {
            JsonNode resp = McpJson.parse(serverWithFakeTool().dispatch(
                    "{\"jsonrpc\":\"2.0\",\"id\":11,\"method\":\"" + method + "\"}"));
            Assert.assertTrue(resp.get("result").isObject());
            Assert.assertEquals(0, resp.get("result").size());
        }
    }
}
