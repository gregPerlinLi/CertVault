package com.gregperlinli.certvault.serializer;

import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.SerializationContext;
import org.bouncycastle.math.ec.ECMultiplier;
import org.bouncycastle.math.ec.ECPoint;
import org.bouncycastle.math.ec.WNafL2RMultiplier;

import java.lang.reflect.Field;

/**
 * EC Multiplier Serializer
 *
 * @author gregPerlinLi
 * @version 1.0.0
 * @className {@code ECMultiplierSerializer}
 * @date 2025/4/20 18:57
 */
public class ECMultiplierSerializer extends ValueSerializer<ECMultiplier> {

    @Override
    public void serialize(ECMultiplier multiplier, JsonGenerator gen, SerializationContext provider) {
        gen.writeStartObject();

        // 序列化类名
        gen.writeStringProperty("class", multiplier.getClass().getName());

        // 尝试提取实现类中的 ECPoint 字段（假设存在）
        try {
            if (multiplier instanceof WNafL2RMultiplier obj) {
                Field field = obj.getClass().getDeclaredField("basePoint");
                field.setAccessible(true);
                ECPoint point = (ECPoint) field.get(obj);
                if (point != null) {
                    gen.writeName("basePoint");
                    provider.writeValue(gen, point);
                }
            }
        } catch (NoSuchFieldException | IllegalAccessException e) {
            gen.writeNullProperty("basePoint");
        }

        gen.writeEndObject();
    }

}
