package com.helpdesk.report.repository;

import com.helpdesk.ticket.entity.TicketPriority;
import com.helpdesk.ticket.entity.TicketStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Выборки для отчетов. SQL только выбирает строки, расчеты - в ReportAggregator. */
@Repository
public class ReportRepository {

	private static final String COHORT = """
			SELECT t.id, t.status::text AS status, t.priority::text AS priority,
			       r.id AS root_category_id, r.name AS root_category_name,
			       t.assignee_id, u.full_name AS assignee_name,
			       t.created_at, t.first_response_at, t.resolved_at,
			       t.response_breached_at IS NOT NULL AS response_breached,
			       t.resolution_breached_at IS NOT NULL AS resolution_breached,
			       t.rating
			FROM ticket t
			LEFT JOIN category c ON c.id = t.category_id
			LEFT JOIN category r ON r.id = COALESCE(c.parent_id, c.id)
			LEFT JOIN users u ON u.id = t.assignee_id
			WHERE t.created_at >= :from AND t.created_at < :to
			ORDER BY t.id
			""";

	private static final String CLOSED_AT =
			"SELECT t.closed_at FROM ticket t WHERE t.closed_at >= :from AND t.closed_at < :to";

	private final NamedParameterJdbcTemplate jdbc;

	public ReportRepository(NamedParameterJdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	/** Заявки, созданные в [from, to). */
	public List<ReportTicketRow> findCohort(Instant from, Instant to) {
		return jdbc.query(COHORT, period(from, to), (rs, rowNum) -> new ReportTicketRow(rs.getLong("id"),
				TicketStatus.valueOf(rs.getString("status")), TicketPriority.valueOf(rs.getString("priority")),
				rs.getObject("root_category_id", Long.class), rs.getString("root_category_name"),
				rs.getObject("assignee_id", Long.class), rs.getString("assignee_name"), instant(rs, "created_at"),
				instant(rs, "first_response_at"), instant(rs, "resolved_at"), rs.getBoolean("response_breached"),
				rs.getBoolean("resolution_breached"), rs.getObject("rating", Integer.class)));
	}

	/** Моменты закрытия в [from, to) независимо от даты создания. */
	public List<Instant> findClosedAt(Instant from, Instant to) {
		return jdbc.query(CLOSED_AT, period(from, to), (rs, rowNum) -> instant(rs, "closed_at"));
	}

	private static MapSqlParameterSource period(Instant from, Instant to) {
		return new MapSqlParameterSource()
				.addValue("from", OffsetDateTime.ofInstant(from, ZoneOffset.UTC))
				.addValue("to", OffsetDateTime.ofInstant(to, ZoneOffset.UTC));
	}

	private static Instant instant(ResultSet rs, String column) throws SQLException {
		OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
		return value == null ? null : value.toInstant();
	}
}
