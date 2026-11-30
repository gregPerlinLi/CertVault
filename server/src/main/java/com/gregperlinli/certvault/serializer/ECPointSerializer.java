package com.gregperlinli.certvault.serializer;

import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.SerializationContext;
import org.bouncycastle.math.ec.ECFieldElement;
import org.bouncycastle.math.ec.ECPoint;

import java.lang.reflect.Method;
import java.math.BigInteger;

/**
 * EC Point Serializer
 *
 * @author gregPerlinLi
 * @version 1.0.0
 * @className {@code ECPointSerializer}
 * @date 2025/4/20 18:50
 */
public class ECPointSerializer extends ValueSerializer<ECPoint> {

    @Override
    public void serialize(ECPoint ecPoint, JsonGenerator gen, SerializationContext provider) {
        gen.writeStartObject();

        if (ecPoint.isInfinity()) {
            // 处理无穷远点
            gen.writeStringProperty("type", "infinity");
        } else {
            // 标准化坐标到仿射形式
            ECPoint normalizedPoint = ecPoint.normalize();
            ECFieldElement x = normalizedPoint.getAffineXCoord();
            ECFieldElement y = normalizedPoint.getAffineYCoord();

            // 将 ECFieldElement 转换为 BigInteger（假设支持 toBigInteger() 方法）
            String xValue = x.toBigInteger().toString(); // 需确认 ECFieldElement 是否有此方法
            String yValue = y.toBigInteger().toString();

            gen.writeStringProperty("x", xValue);
            gen.writeStringProperty("y", yValue);

            // 使用反射调用 protected 方法
            try {
                int coordinateSystem = (int) getCurveCoordinateSystemMethod.invoke(normalizedPoint);
                gen.writeNumberProperty("coordinateSystem", coordinateSystem);
            } catch (Exception e) {
                gen.writeNullProperty("coordinateSystem");
            }

        }

        gen.writeEndObject();
    }

    // 缓存反射获取的 Method 对象（避免重复反射开销）
    private Method getCurveCoordinateSystemMethod;

    public ECPointSerializer() {
        try {
            // 获取 protected 方法
            getCurveCoordinateSystemMethod = ECPoint.class.getDeclaredMethod("getCurveCoordinateSystem");
            getCurveCoordinateSystemMethod.setAccessible(true); // 设置可访问
        } catch (NoSuchMethodException e) {
            throw new RuntimeException("Failed to access getCurveCoordinateSystem()", e);
        }
    }

}
