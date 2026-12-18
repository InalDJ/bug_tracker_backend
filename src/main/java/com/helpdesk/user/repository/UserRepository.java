package com.helpdesk.user.repository;

import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends JpaRepository<User, Long>, JpaSpecificationExecutor<User> {

	boolean existsByRoleAndActiveTrue(UserRole role);

	boolean existsByUsernameIgnoreCase(String username);

	boolean existsByEmailIgnoreCase(String email);

	@Query("select u from User u where lower(u.username) = lower(:username)")
	Optional<User> findByUsernameIgnoreCase(String username);

	boolean existsByEmailIgnoreCaseAndIdNot(String email, Long id);

	List<User> findByGroups_Id(Long groupId);

	List<User> findByGroupsIsNotEmpty();

	List<User> findByRoleAndActiveTrueOrderByIdAsc(UserRole role);

	@Query("select u from User u join u.groups g where g.id = :groupId"
			+ " and u.role = :role and u.active = true order by u.id")
	List<User> findActiveByGroupIdAndRole(Long groupId, UserRole role);

	default List<User> findActiveExecutorsByGroupId(Long groupId) {
		return findActiveByGroupIdAndRole(groupId, UserRole.EXECUTOR);
	}

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select u from User u where u.role = :role and u.active = true order by u.id")
	List<User> lockActiveByRole(UserRole role);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select u from User u where u.id = :id")
	Optional<User> findByIdForUpdate(Long id);

	// Блокирует строку и проверяет свежие значения в обход кэша Hibernate
	@Query(value = "SELECT (u.is_active AND u.role IN ('EXECUTOR','OPERATOR')) FROM users u WHERE u.id = :id FOR UPDATE",
			nativeQuery = true)
	Boolean lockAssignable(Long id);
}
