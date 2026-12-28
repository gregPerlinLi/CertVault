package com.gregperlinli.certvault.mcp;

import java.util.List;
import java.util.Map;

/**
 * Typed access to the arguments of a tool call
 *
 * @author gregPerlinLi
 * @since 2026-12-22
 */
public record Args(Map<String, Object> values) {

    public Args {
        values = values == null ? Map.of() : values;
    }

    public String string(String name) {
        Object v = values.get(name);
        if ( v == null ) {
            return null;
        }
        String s = v.toString().trim();
        return s.isEmpty() ? null : s;
    }

    public String required(String name) {
        String s = string(name);
        if ( s == null ) {
            throw new McpToolException("The argument " + name + " is required.");
        }
        return s;
    }

    public Integer integer(String name) {
        Object v = values.get(name);
        if ( v == null ) {
            return null;
        }
        if ( v instanceof Number n ) {
            if ( n.doubleValue() != Math.rint(n.doubleValue()) ) {
                throw new McpToolException("The argument " + name + " must be a whole number.");
            }
            return n.intValue();
        }
        try {
            return Integer.parseInt(v.toString().trim());
        } catch ( NumberFormatException e ) {
            throw new McpToolException("The argument " + name + " must be a whole number.");
        }
    }

    public int integer(String name, int fallback, int min, int max) {
        Integer v = integer(name);
        if ( v == null ) {
            return fallback;
        }
        if ( v < min || v > max ) {
            throw new McpToolException("The argument " + name + " must be between " + min + " and " + max + ".");
        }
        return v;
    }

    public boolean bool(String name, boolean fallback) {
        Object v = values.get(name);
        if ( v == null ) {
            return fallback;
        }
        if ( v instanceof Boolean b ) {
            return b;
        }
        return Boolean.parseBoolean(v.toString().trim());
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> objects(String name) {
        Object v = values.get(name);
        if ( v == null ) {
            return List.of();
        }
        if ( !(v instanceof List<?> list) || list.stream().anyMatch(i -> !(i instanceof Map)) ) {
            throw new McpToolException("The argument " + name + " must be a list of objects.");
        }
        return (List<Map<String, Object>>) list;
    }
}
