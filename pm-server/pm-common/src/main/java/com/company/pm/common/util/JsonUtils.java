package com.company.pm.common.util;

import com.fasterxml.jackson.core.type.TypeReference;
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

    public static String toJsonQuietly(Object o, int maxLen) {
        String s = toJson(o);
        if (s != null && s.length() > maxLen) {
            return s.substring(0, maxLen) + "...(truncated)";
        }
        return s;
    }
}
