package com.shopstack.services;

import com.shopstack.model.Category;
import com.shopstack.repositories.CategoryRepository;
import com.shopstack.services.interfaces.CategoryService;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Implementation for category service.
 */
@Service
public class CategoryServiceImpl implements CategoryService {

    /**
     * Category repository.
     */
    private final CategoryRepository categoryRepository;

    /**
     * Constructor to inject dependencies.
     *
     * @param categoryRepository is the category repository.
     */
    public CategoryServiceImpl(CategoryRepository categoryRepository) {
        this.categoryRepository = categoryRepository;
    }

    /**
     * Returns list of categories.
     *
     * @return a list of categories.
     */
    @Override
    @Cacheable("categories")
    public List<Category> getCategories() {
        return categoryRepository.findAll();
    }
}
