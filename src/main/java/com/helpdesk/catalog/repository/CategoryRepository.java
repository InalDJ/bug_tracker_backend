package com.helpdesk.catalog.repository;

import com.helpdesk.catalog.entity.Category;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface CategoryRepository extends JpaRepository<Category, Long> {

	boolean existsByParentId(Long parentId);

	List<Category> findByParentId(Long parentId);

	List<Category> findByParentIdIsNull();

	@Query(value = "SELECT (SELECT count(*) FROM ticket WHERE category_id = :id) "
			+ "+ (SELECT count(*) FROM category WHERE parent_id = :id)", nativeQuery = true)
	long countUsages(Long id);
}
