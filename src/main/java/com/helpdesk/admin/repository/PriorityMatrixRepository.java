package com.helpdesk.admin.repository;

import com.helpdesk.admin.dto.PriorityMatrixEntry;
import com.helpdesk.ticket.entity.ImpactLevel;
import com.helpdesk.ticket.entity.TicketPriority;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

// JdbcTemplate: составной ключ из двух PG enum
@Repository
public class PriorityMatrixRepository {

	private static final String SELECT =
			"SELECT impact, urgency, priority FROM priority_matrix ORDER BY impact DESC, urgency DESC";

	private static final String UPSERT = "INSERT INTO priority_matrix (impact, urgency, priority) "
			+ "VALUES (CAST(? AS impact_level), CAST(? AS impact_level), CAST(? AS ticket_priority)) "
			+ "ON CONFLICT (impact, urgency) DO UPDATE SET priority = EXCLUDED.priority";

	private final JdbcTemplate jdbc;

	public PriorityMatrixRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public List<PriorityMatrixEntry> findAll() {
		return jdbc.query(SELECT, (rs, rowNum) -> new PriorityMatrixEntry(
				ImpactLevel.valueOf(rs.getString("impact")),
				ImpactLevel.valueOf(rs.getString("urgency")),
				TicketPriority.valueOf(rs.getString("priority"))));
	}

	public void saveAll(List<PriorityMatrixEntry> entries) {
		jdbc.batchUpdate(UPSERT, entries, entries.size(), (statement, entry) -> {
			statement.setString(1, entry.impact().name());
			statement.setString(2, entry.urgency().name());
			statement.setString(3, entry.priority().name());
		});
	}
}
