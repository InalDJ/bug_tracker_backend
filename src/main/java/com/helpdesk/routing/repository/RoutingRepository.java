package com.helpdesk.routing.repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** SQL маршрутизации через JDBC: без неявного flush заявки до блокировки пользователей. */
@Repository
public class RoutingRepository {

	private static final String GROUP_IDS = """
			SELECT group_id FROM category_group WHERE category_id = :categoryId ORDER BY group_id
			""";

	private static final String LOCK_CANDIDATES = """
			SELECT u.id, u.full_name, u.last_assigned_at,
			       (SELECT min(ug.group_id) FROM user_group ug
			         WHERE ug.user_id = u.id AND ug.group_id IN (:groupIds)) AS group_id
			FROM users u
			WHERE u.role = 'EXECUTOR' AND u.is_active
			  AND EXISTS (SELECT 1 FROM user_group ug
			              WHERE ug.user_id = u.id AND ug.group_id IN (:groupIds))
			ORDER BY u.id
			FOR NO KEY UPDATE OF u
			""";

	private static final String ACTIVE_LOAD = """
			SELECT t.assignee_id, count(*) AS load FROM ticket t
			WHERE t.assignee_id IN (:userIds) AND t.status IN ('NEW', 'IN_PROGRESS')
			GROUP BY t.assignee_id
			""";

	private static final String TOUCH_LAST_ASSIGNED = """
			UPDATE users SET last_assigned_at = :at WHERE id = :id
			""";

	private final NamedParameterJdbcTemplate jdbc;

	public RoutingRepository(NamedParameterJdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public List<Long> groupIdsForCategory(long categoryId) {
		return jdbc.queryForList(GROUP_IDS, Map.of("categoryId", categoryId), Long.class);
	}

	/** Блокирует строки кандидатов до конца транзакции, в порядке id. */
	public List<RoutingCandidate> lockCandidates(Collection<Long> groupIds) {
		if (groupIds.isEmpty()) {
			return List.of();
		}
		return jdbc.query(LOCK_CANDIDATES, Map.of("groupIds", groupIds), (rs, rowNum) -> {
			OffsetDateTime lastAssignedAt = rs.getObject("last_assigned_at", OffsetDateTime.class);
			return new RoutingCandidate(rs.getLong("id"), rs.getString("full_name"),
					lastAssignedAt == null ? null : lastAssignedAt.toInstant(), rs.getLong("group_id"));
		});
	}

	/** Число заявок NEW и IN_PROGRESS по исполнителям; без заявок - ключа нет. */
	public Map<Long, Long> activeLoad(Collection<Long> userIds) {
		if (userIds.isEmpty()) {
			return Map.of();
		}
		Map<Long, Long> load = new HashMap<>();
		jdbc.query(ACTIVE_LOAD, Map.of("userIds", userIds),
				rs -> {
					load.put(rs.getLong("assignee_id"), rs.getLong("load"));
				});
		return load;
	}

	public void touchLastAssigned(long userId, Instant at) {
		jdbc.update(TOUCH_LAST_ASSIGNED, Map.of("at", OffsetDateTime.ofInstant(at, ZoneOffset.UTC), "id", userId));
	}
}
