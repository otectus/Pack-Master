package com.packmaster.common.categorize;

/**
 * Interface for categorization logic.
 * @param <T> the type of object to categorize
 */
public interface Categorizer<T> {

    /**
     * Determine the category for a given object.
     * Must return a non-null, non-empty string.
     * Return "uncategorized" as the fallback.
     */
    String categorize(T object);

    /**
     * @return Array of all known categories (excluding "uncategorized")
     */
    String[] getKnownCategories();
}
