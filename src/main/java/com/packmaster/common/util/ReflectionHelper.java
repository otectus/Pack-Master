package com.packmaster.common.util;

import com.packmaster.PackMaster;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Safe reflective field access for extracting data from Minecraft classes
 * that don't expose public getters (LootTable pools, AdvancementRewards, etc.).
 */
public final class ReflectionHelper {

    private static final Map<String, Field> FIELD_CACHE = new ConcurrentHashMap<>();

    private ReflectionHelper() {}

    /**
     * Get a field value from an object instance, caching the Field lookup.
     *
     * @return the field value, or null if the field is not found or not accessible
     */
    @SuppressWarnings("unchecked")
    public static <T> T getField(Object obj, String fieldName, Class<T> type) {
        if (obj == null) return null;
        String cacheKey = obj.getClass().getName() + "#" + fieldName;
        try {
            Field field = FIELD_CACHE.computeIfAbsent(cacheKey, k -> findField(obj.getClass(), fieldName));
            if (field == null) return null;
            Object value = field.get(obj);
            if (value == null) return null;
            if (type.isInstance(value)) {
                return (T) value;
            }
            return null;
        } catch (Exception e) {
            PackMaster.LOGGER.debug("Failed to read field '{}' from {}: {}", fieldName, obj.getClass().getSimpleName(), e.getMessage());
            return null;
        }
    }

    /**
     * Get a static field value from a class, caching the Field lookup.
     *
     * @return the field value, or null if the field is not found or not accessible
     */
    @SuppressWarnings("unchecked")
    public static <T> T getStaticField(Class<?> clazz, String fieldName, Class<T> type) {
        String cacheKey = clazz.getName() + "#" + fieldName;
        try {
            Field field = FIELD_CACHE.computeIfAbsent(cacheKey, k -> findField(clazz, fieldName));
            if (field == null) return null;
            Object value = field.get(null);
            if (value == null) return null;
            if (type.isInstance(value)) {
                return (T) value;
            }
            return null;
        } catch (Exception e) {
            PackMaster.LOGGER.debug("Failed to read static field '{}' from {}: {}", fieldName, clazz.getSimpleName(), e.getMessage());
            return null;
        }
    }

    /**
     * Get an int field value from an object instance. Handles both primitive int and Integer fields.
     *
     * @return the field value, or defaultValue if the field is not found or not accessible
     */
    public static int getIntField(Object obj, String fieldName, int defaultValue) {
        if (obj == null) return defaultValue;
        String cacheKey = obj.getClass().getName() + "#" + fieldName;
        try {
            Field field = FIELD_CACHE.computeIfAbsent(cacheKey, k -> findField(obj.getClass(), fieldName));
            if (field == null) return defaultValue;
            return field.getInt(obj);
        } catch (Exception e) {
            PackMaster.LOGGER.debug("Failed to read int field '{}' from {}: {}", fieldName, obj.getClass().getSimpleName(), e.getMessage());
            return defaultValue;
        }
    }

    /**
     * Find a field by name, searching up the class hierarchy. Returns null if not found.
     */
    private static Field findField(Class<?> clazz, String fieldName) {
        Class<?> current = clazz;
        while (current != null && current != Object.class) {
            try {
                Field field = current.getDeclaredField(fieldName);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException e) {
                current = current.getSuperclass();
            }
        }
        PackMaster.LOGGER.debug("Field '{}' not found in class hierarchy of {}", fieldName, clazz.getSimpleName());
        return null;
    }
}
