package com.helpdesk.catalog.repository;

import com.helpdesk.catalog.entity.ExecutorGroup;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ExecutorGroupRepository extends JpaRepository<ExecutorGroup, Long> {

	@Query("select new com.helpdesk.catalog.repository.CategoryGroupLink(c.id, g.id) "
			+ "from ExecutorGroup g join g.categories c")
	List<CategoryGroupLink> findCategoryLinks();

	@Query(value = "SELECT count(*) FROM ticket WHERE assigned_group_id = :groupId "
			+ "AND status NOT IN ('CLOSED', 'CANCELLED')", nativeQuery = true)
	long countOpenTickets(Long groupId);
}
