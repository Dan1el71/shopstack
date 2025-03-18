package com.shopstack.repositories;

import com.shopstack.model.Category;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * Categories' repository.
 */
@Repository
public interface CategoryRepository extends JpaRepository<Category, Long> {

}
