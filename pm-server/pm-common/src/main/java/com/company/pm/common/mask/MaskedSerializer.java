package com.company.pm.common.mask;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.BeanProperty;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.ser.ContextualSerializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.math.BigDecimal;

/**
 * {@link Masked} 的执行者：有权限写原值，没权限写掩码。
 *
 * <p>用 {@link ContextualSerializer} 拿到字段上的注解，所以一个序列化器实例能服务所有字段，
 * 不需要为每种类型各写一个。
 */
public class MaskedSerializer extends JsonSerializer<Object> implements ContextualSerializer {

    private static final Logger log = LoggerFactory.getLogger(MaskedSerializer.class);

    private final String module;
    private final MaskType type;

    public MaskedSerializer() {
        this(null, null);
    }

    private MaskedSerializer(String module, MaskType type) {
        this.module = module;
        this.type = type;
    }

    @Override
    public JsonSerializer<?> createContextual(SerializerProvider prov, BeanProperty property) {
        if (property == null) {
            return this;
        }
        Masked ann = property.getAnnotation(Masked.class);
        if (ann == null) {
            ann = property.getContextAnnotation(Masked.class);
        }
        if (ann == null) {
            return this;
        }
        return new MaskedSerializer(ann.module(), ann.type());
    }

    @Override
    public void serialize(Object value, JsonGenerator gen, SerializerProvider serializers) throws IOException {
        if (value == null) {
            gen.writeNull();
            return;
        }
        if (type == null || visible()) {
            writePlain(value, gen, serializers);
            return;
        }
        Object masked = type.mask(value);
        if (masked == null) {
            gen.writeNull();
        } else if (masked instanceof String s) {
            gen.writeString(s);
        } else {
            writePlain(masked, gen, serializers);
        }
    }

    /**
     * 当前用户能否看到明文。
     *
     * <p>没有登录态时按「可见」处理：定时任务、启动播种、内部归档这些场景没有用户，
     * 打码只会把系统自己的数据弄脏；而所有对外接口都在登录态之后，不存在匿名读到明文。
     */
    private boolean visible() {
        try {
            return Mask.visible(module, type);
        } catch (Exception e) {
            log.warn("敏感字段权限判定失败 module={} type={}，按打码处理：{}", module, type, e.getMessage());
            return false;
        }
    }

    /** 明文按原类型写回，保持 JSON 类型不变（金额仍是 number，不会变成字符串） */
    private void writePlain(Object value, JsonGenerator gen, SerializerProvider serializers) throws IOException {
        if (value instanceof BigDecimal d) {
            gen.writeNumber(d);
        } else if (value instanceof Integer i) {
            gen.writeNumber(i);
        } else if (value instanceof Long l) {
            gen.writeNumber(l);
        } else if (value instanceof Double d) {
            gen.writeNumber(d);
        } else if (value instanceof String s) {
            gen.writeString(s);
        } else if (value instanceof Boolean b) {
            gen.writeBoolean(b);
        } else {
            serializers.defaultSerializeValue(value, gen);
        }
    }
}
