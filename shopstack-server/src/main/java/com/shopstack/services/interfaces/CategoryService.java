package com.shopstack.services.interfaces;

import com.shopstack.model.Category;

import java.util.List;

/**
 * Interface for category service.
 */
public interface CategoryService {

    /**
     * Returns list of categories.
     *
     * @return a list of categories.
     */
    List<Category> getCategories();
}
