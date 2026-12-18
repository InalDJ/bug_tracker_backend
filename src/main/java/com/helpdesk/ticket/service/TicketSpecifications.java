package com.helpdesk.ticket.service;

import com.helpdesk.ticket.dto.SlaState;
import com.helpdesk.ticket.entity.Ticket;
import com.helpdesk.ticket.entity.TicketPriority;
import com.helpdesk.ticket.entity.TicketStatus;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.data.jpa.domain.Specification;

public final class TicketSpecifications {

	private static final Pattern ID = Pattern.compile("\\d{1,18}");

	private TicketSpecifications() {
	}

	public static Specification<Ticket> visibleTo(TicketActor actor) {
		return (root, query, cb) -> switch (actor.role()) {
			case OPERATOR, ADMIN -> cb.conjunction();
			case REQUESTER -> cb.equal(root.get("requesterId"), actor.id());
			case EXECUTOR -> {
				List<Predicate> any = new ArrayList<>();
				any.add(cb.equal(root.get("requesterId"), actor.id()));
				any.add(cb.equal(root.get("assigneeId"), actor.id()));
				if (!actor.groupIds().isEmpty()) {
					any.add(root.get("groupId").in(actor.groupIds()));
				}
				yield cb.or(any.toArray(Predicate[]::new));
			}
			case ANALYST -> cb.disjunction();
		};
	}

	public static Specification<Ticket> statusIn(Collection<TicketStatus> statuses) {
		return (root, query, cb) -> root.get("status").in(statuses);
	}

	public static Specification<Ticket> priorityIn(Collection<TicketPriority> priorities) {
		return (root, query, cb) -> root.get("priority").in(priorities);
	}

	public static Specification<Ticket> categoryIn(Collection<Long> categoryIds) {
		return (root, query, cb) -> root.get("categoryId").in(categoryIds);
	}

	public static Specification<Ticket> assignee(Long assigneeId) {
		return (root, query, cb) -> cb.equal(root.get("assigneeId"), assigneeId);
	}

	public static Specification<Ticket> unassigned() {
		return (root, query, cb) -> cb.isNull(root.get("assigneeId"));
	}

	public static Specification<Ticket> group(Long groupId) {
		return (root, query, cb) -> cb.equal(root.get("groupId"), groupId);
	}

	public static Specification<Ticket> createdFrom(LocalDate from, ZoneId zone) {
		Instant start = from.atStartOfDay(zone).toInstant();
		return (root, query, cb) -> cb.greaterThanOrEqualTo(root.<Instant>get("createdAt"), start);
	}

	public static Specification<Ticket> createdTo(LocalDate to, ZoneId zone) {
		Instant end = to.plusDays(1).atStartOfDay(zone).toInstant();
		return (root, query, cb) -> cb.lessThan(root.<Instant>get("createdAt"), end);
	}

	public static Specification<Ticket> mine(Long userId) {
		return (root, query, cb) -> cb.or(
				cb.equal(root.get("assigneeId"), userId),
				cb.equal(root.get("requesterId"), userId));
	}

	public static Specification<Ticket> active() {
		return (root, query, cb) -> activePredicate(root);
	}

	public static Specification<Ticket> text(String q) {
		return (root, query, cb) -> {
			List<Predicate> any = new ArrayList<>();
			any.add(cb.isTrue(cb.function("fts_match", Boolean.class, root.get("id"), cb.literal(q))));
			any.add(cb.equal(root.get("number"), q));
			if (ID.matcher(q).matches()) {
				any.add(cb.equal(root.get("id"), Long.parseLong(q)));
			}
			return cb.or(any.toArray(Predicate[]::new));
		};
	}

	/** Те же правила, что в TicketSla.state, для фильтра в БД. */
	public static Specification<Ticket> sla(SlaState state, Instant now) {
		return (root, query, cb) -> switch (state) {
			case BREACHED -> breached(root, cb, now);
			case WARNING -> cb.and(activePredicate(root), cb.not(breached(root, cb, now)), warning(root, cb, now));
			case OK -> cb.and(activePredicate(root), cb.not(breached(root, cb, now)), cb.not(warning(root, cb, now)));
			case MET, NOT_APPLICABLE -> throw new IllegalArgumentException("Нет фильтра SLA " + state);
		};
	}

	private static Predicate activePredicate(Root<Ticket> root) {
		return root.get("status").in(TicketStatus.NEW, TicketStatus.IN_PROGRESS, TicketStatus.AWAITING_REQUESTER);
	}

	private static Predicate breached(Root<Ticket> root, CriteriaBuilder cb, Instant now) {
		Predicate overdue = cb.and(activePredicate(root), cb.or(
				cb.and(cb.isNull(root.get("firstResponseAt")),
						cb.lessThanOrEqualTo(root.<Instant>get("responseDueAt"), now)),
				cb.lessThanOrEqualTo(root.<Instant>get("resolutionDueAt"), now)));
		return cb.and(cb.notEqual(root.get("status"), TicketStatus.CANCELLED), cb.or(
				cb.isNotNull(root.get("responseBreachedAt")),
				cb.isNotNull(root.get("resolutionBreachedAt")),
				overdue));
	}

	private static Predicate warning(Root<Ticket> root, CriteriaBuilder cb, Instant now) {
		return cb.or(
				cb.and(cb.isNull(root.get("firstResponseAt")),
						cb.lessThanOrEqualTo(root.<Instant>get("responseWarningAt"), now)),
				cb.lessThanOrEqualTo(root.<Instant>get("resolutionWarningAt"), now));
	}
}
