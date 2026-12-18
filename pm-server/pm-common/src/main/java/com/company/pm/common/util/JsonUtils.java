package com.company.pm.common.util;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.util.List;
import java.util.Map;

public final class JsonUtils {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    private JsonUtils() {
    }

    public static String toJson(Object o) {
        if (o == null) {
            return null;
        }
        try {
            return MAPPER.writeValueAsString(o);
        } catch (Exception e) {
            return "\"" + o + "\"";
        }
    }

    public static Map<String, Object> toMap(Object o) {
        try {
            return MAPPER.convertValue(o, new TypeReference<>() {
            });
        } catch (Exception e) {
            return Map.of();
        }
    }

    /** 把 JSON 文本解析成 Map（toMap 是「对象转 Map」，不能用来读库里的 JSON 字符串） */
    public static Map<String, Object> parseMap(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return MAPPER.readValue(json, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            return Map.of();
        }
    }

    /** 把 JSON 文本解析成 List（选项、多选值这类数组） */
    public static List<Map<String, Object>> parseList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return MAPPER.readValue(json, new TypeReference<List<Map<String, Object>>>() {
            });
        } catch (Exception e) {
            return List.of();
        }
    }

    /**
     * 把 JSON 文本解析成「任意元素」的数组，元素类型不强求。
     *
     * <p>{@link #parseList} 只吃 {@code [{"k":v}]} 这种对象数组，遇到字符串数组
     * （如多选值 {@code ["A","B"]}）会整体解析失败返回空 —— 那种场景用本方法。
     * 元素可能是 {@code String} / {@code Number} / {@code Map} / {@code Boolean}。
     */
    public static List<Object> parseArray(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return MAPPER.readValue(json, new TypeReference<List<Object>>() {
            });
        } catch (Exception e) {
            return List.of();
        }
    }

    /**
     * 严格校验字节内容是一个 JSON 对象（非数组 / 非标量 / 非空字节）。
     * 用于「存项目」这类把用户上传内容直接落盘的入口，避免任意文件塞进报告包。
     */
    public static boolean isJsonObject(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return false;
        }
        try {
            JsonNode node = MAPPER.readTree(bytes);
            return node != null && node.isObject();
        } catch (Exception e) {
            return false;
        }
    }

    public static String toJsonQuietly(Object o, int maxLen) {
        String s = toJson(o);
        if (s != null && s.length() > maxLen) {
            return s.substring(0, maxLen) + "...(truncated)";
        }
        return s;
    }
}
