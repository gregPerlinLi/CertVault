package com.gregperlinli.certvault.mcp;

/**
 * A tool call that cannot be carried out; the message is returned to the model as an error result
 *
 * @author gregPerlinLi
 * @since 2026-12-22
 */
public class McpToolException extends RuntimeException {

    public McpToolException(String message) {
        super(message);
    }
}
