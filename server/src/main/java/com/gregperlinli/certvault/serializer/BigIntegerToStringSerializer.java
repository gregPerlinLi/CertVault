package com.gregperlinli.certvault.serializer;

import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.SerializationContext;

import java.math.BigInteger;

/**
 * Big Integer to String Serializer
 *
 * @author gregPerlinLi
 * @version 1.0.0
 * @className {@code BigIntegerAsStringSerializer}
 * @date 2025/3/25 16:43
 */
public class BigIntegerToStringSerializer extends ValueSerializer<BigInteger> {

    @Override
    public void serialize(BigInteger value, JsonGenerator generator, SerializationContext provider) {
        generator.writeString(value == null ? null : value.toString());
    }
}
