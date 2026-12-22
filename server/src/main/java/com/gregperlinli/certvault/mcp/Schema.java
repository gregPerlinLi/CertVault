package com.gregperlinli.certvault.mcp;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Small builder for the JSON Schemas of tool inputs and outputs.
 * <p>
 * Output schemas are deliberately loose (no required properties, additional properties allowed): servers must
 * return structured content that validates, and optional values are simply left out.
 *
 * @author gregPerlinLi
 * @since 2026-12-22
 */
public final class Schema {

    private final Map<String, Object> properties = new LinkedHashMap<>();
    private final List<String> required = new ArrayList<>();

    private Schema() {
    }

    public static Schema object() {
        return new Schema();
    }

    public Schema string(String name, String description) {
        properties.put(name, prop("string", description));
        return this;
    }

    public Schema string(String name, String description, List<String> values) {
        Map<String, Object> p = prop("string", description);
        p.put("enum", values);
        properties.put(name, p);
        return this;
    }

    public Schema integer(String name, String description, Integer min, Integer max) {
        Map<String, Object> p = prop("integer", description);
        if ( min != null ) {
            p.put("minimum", min);
        }
        if ( max != null ) {
            p.put("maximum", max);
        }
        properties.put(name, p);
        return this;
    }

    public Schema bool(String name, String description) {
        properties.put(name, prop("boolean", description));
        return this;
    }

    public Schema array(String name, String description, Map<String, Object> items) {
        Map<String, Object> p = prop("array", description);
        p.put("items", items);
        properties.put(name, p);
        return this;
    }

    public Schema obj(String name, String description) {
        properties.put(name, prop("object", description));
        return this;
    }

    public Schema obj(String name, String description, Schema schema) {
        Map<String, Object> p = schema.loose();
        p.put("description", description);
        properties.put(name, p);
        return this;
    }

    /** Mark the last added properties as required (inputs only) */
    public Schema required(String... names) {
        required.addAll(List.of(names));
        return this;
    }

    /** Input schema: unknown arguments are rejected */
    public Map<String, Object> strict() {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("type", "object");
        s.put("properties", properties);
        if ( !required.isEmpty() ) {
            s.put("required", required);
        }
        s.put("additionalProperties", false);
        return s;
    }

    /** Output schema: describes the shape without constraining it */
    public Map<String, Object> loose() {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("type", "object");
        s.put("properties", properties);
        return s;
    }

    /** Schema of a nested object, for array items */
    public static Map<String, Object> items(Schema schema) {
        return schema.loose();
    }

    public static Map<String, Object> stringItems() {
        return new LinkedHashMap<>(Map.of("type", "string"));
    }

    private static Map<String, Object> prop(String type, String description) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("type", type);
        p.put("description", description);
        return p;
    }
}
