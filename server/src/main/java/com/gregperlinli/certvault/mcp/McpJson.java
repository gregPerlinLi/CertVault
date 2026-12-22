package com.gregperlinli.certvault.mcp;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.gregperlinli.certvault.config.JacksonConfig;
import tools.jackson.databind.json.JsonMapper;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * JSON for tool results: dates as ISO 8601 with offset (as in the REST API), nulls left out
 *
 * @author gregPerlinLi
 * @since 2026-12-22
 */
public final class McpJson {

    static final JsonMapper MAPPER = JsonMapper.builder()
            .addModule(JacksonConfig.certVaultModule())
            .changeDefaultPropertyInclusion(incl -> JsonInclude.Value.construct(JsonInclude.Include.NON_NULL,
                    JsonInclude.Include.NON_NULL))
            .build();

    private McpJson() {
    }

    /** An object as a JSON object */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> map(Object value) {
        return value == null ? new LinkedHashMap<>() : MAPPER.convertValue(value, LinkedHashMap.class);
    }

    /** Any value as plain JSON values (maps, lists, strings, numbers, booleans) */
    public static Object plain(Object value) {
        return value == null ? null : MAPPER.convertValue(value, Object.class);
    }

    public static String write(Object value) {
        return MAPPER.writeValueAsString(value);
    }

    /**
     * Remove keys from a JSON object and every object nested in it
     */
    @SuppressWarnings("unchecked")
    public static Object without(Object value, Set<String> keys) {
        if ( value instanceof Map<?, ?> m ) {
            Map<String, Object> out = new LinkedHashMap<>();
            ((Map<String, Object>) m).forEach((k, v) -> {
                if ( !keys.contains(k) ) {
                    out.put(k, without(v, keys));
                }
            });
            return out;
        }
        if ( value instanceof Collection<?> c ) {
            return c.stream().map(v -> without(v, keys)).toList();
        }
        return value;
    }

    /**
     * Certificate and key analysis without what a model must not see or does not need: private key parameters,
     * encoded keys and certificates, signatures, and public key values (only their size and fingerprints stay)
     */
    @SuppressWarnings("unchecked")
    public static Object slim(Object value) {
        Object out = without(value, Set.of("signature", "encoded", "params"));
        return slimKeys(out);
    }

    @SuppressWarnings("unchecked")
    private static Object slimKeys(Object value) {
        if ( value instanceof Map<?, ?> m ) {
            Map<String, Object> out = new LinkedHashMap<>();
            ((Map<String, Object>) m).forEach((k, v) -> {
                if ( "publicKey".equals(k) && v instanceof Map<?, ?> pk ) {
                    Map<String, Object> key = new LinkedHashMap<>((Map<String, Object>) pk);
                    key.remove("value");
                    out.put(k, slimKeys(key));
                } else {
                    out.put(k, slimKeys(v));
                }
            });
            return out;
        }
        if ( value instanceof Collection<?> c ) {
            return c.stream().map(McpJson::slimKeys).toList();
        }
        return value;
    }

    /**
     * An ordered JSON object that skips null values
     */
    public static final class Obj {

        private final Map<String, Object> values = new LinkedHashMap<>();

        public Obj put(String key, Object value) {
            if ( value != null ) {
                values.put(key, value instanceof Map || value instanceof List || value instanceof String
                        || value instanceof Number || value instanceof Boolean ? value : plain(value));
            }
            return this;
        }

        public Map<String, Object> build() {
            return values;
        }
    }

    public static Obj obj() {
        return new Obj();
    }
}
