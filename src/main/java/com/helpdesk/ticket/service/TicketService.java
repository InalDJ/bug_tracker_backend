package com.helpdesk.ticket.service;

import com.helpdesk.auth.security.AuthUser;
import com.helpdesk.catalog.entity.Category;
import com.helpdesk.catalog.repository.CategoryRepository;
import com.helpdesk.common.event.TicketCreatedEvent;
import com.helpdesk.common.exception.ApiException;
import com.helpdesk.common.exception.ApiFieldError;
import com.helpdesk.common.exception.Problems;
import com.helpdesk.common.util.TextRules;
import com.helpdesk.routing.service.RoutingService;
import com.helpdesk.sla.service.SlaCalculator;
import com.helpdesk.sla.service.SlaDeadlines;
import com.helpdesk.ticket.dto.SlaState;
import com.helpdesk.ticket.dto.TicketCountersDto;
import com.helpdesk.ticket.dto.TicketCreateRequest;
import com.helpdesk.ticket.dto.TicketDto;
import com.helpdesk.ticket.dto.TicketSummaryDto;
import com.helpdesk.ticket.entity.Ticket;
import com.helpdesk.ticket.entity.TicketPriority;
import com.helpdesk.ticket.entity.TicketStatus;
import com.helpdesk.ticket.repository.TicketRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TicketService {

	private final TicketRepository ticketRepository;
	private final TicketSupport support;
	private final TicketMapper mapper;
	private final CategoryRepository categoryRepository;
	private final TicketNumberGenerator numberGenerator;
	private final SlaCalculator slaCalculator;
	private final RoutingService routingService;
	private final Clock clock;
	private final ZoneId zone;
	private final ApplicationEventPublisher publisher;

	public TicketService(TicketRepository ticketRepository, TicketSupport support, TicketMapper mapper,
			CategoryRepository categoryRepository, TicketNumberGenerator numberGenerator, SlaCalculator slaCalculator,
			RoutingService routingService, Clock clock, @Value("${app.timezone}") ZoneId zone,
			ApplicationEventPublisher publisher) {
		this.ticketRepository = ticketRepository;
		this.support = support;
		this.mapper = mapper;
		this.categoryRepository = categoryRepository;
		this.numberGenerator = numberGenerator;
		this.slaCalculator = slaCalculator;
		this.routingService = routingService;
		this.clock = clock;
		this.zone = zone;
		this.publisher = publisher;
	}

	@Transactional(readOnly = true)
	public Page<TicketSummaryDto> list(AuthUser user, TicketFilter filter, Pageable pageable) {
		TicketActor actor = support.actor(user);
		Instant now = clock.instant();
		Page<Ticket> page = ticketRepository.findAll(specification(actor, filter, now), pageable);
		return new PageImpl<>(mapper.toSummaries(page.getContent(), now), pageable, page.getTotalElements());
	}

	@Transactional(readOnly = true)
	public TicketCountersDto counters(AuthUser user) {
		TicketActor actor = support.actor(user);
		Instant now = clock.instant();
		return new TicketCountersDto(
				count(actor, TicketSpecifications.unassigned()
						.and(TicketSpecifications.statusIn(List.of(TicketStatus.NEW)))),
				count(actor, TicketSpecifications.mine(actor.id()).and(TicketSpecifications.active())),
				count(actor, TicketSpecifications.statusIn(List.of(TicketStatus.AWAITING_REQUESTER))),
				count(actor, TicketSpecifications.statusIn(List.of(TicketStatus.RESOLVED))),
				count(actor, TicketSpecifications.sla(SlaState.WARNING, now)),
				count(actor, TicketSpecifications.sla(SlaState.BREACHED, now)));
	}

	@Transactional(readOnly = true)
	public TicketDto get(AuthUser user, Long id) {
		TicketActor actor = support.actor(user);
		return mapper.toDto(support.requireVisible(id, actor), actor, clock.instant());
	}

	@Transactional
	public TicketDto create(AuthUser user, TicketCreateRequest request) {
		TicketActor actor = support.actor(user);
		String title = request.title() == null ? "" : request.title().trim();
		String description = request.description() == null ? "" : request.description();
		Long categoryId = request.categoryId();
		Category category = categoryId == null ? null : categoryRepository.findById(categoryId).orElse(null);

		List<ApiFieldError> errors = new ArrayList<>();
		int titleLength = title.codePointCount(0, title.length());
		if (titleLength < 3 || titleLength > 255) {
			errors.add(new ApiFieldError("title", "Тема: от 3 до 255 символов"));
		} else if (!TextRules.isSingleLine(request.title())) {
			// проверяется исходная строка: trim молча отбросил бы управляющие символы по краям
			errors.add(new ApiFieldError("title", "Недопустимые символы"));
		}
		if (description.trim().isEmpty() || description.length() > 2000) {
			errors.add(new ApiFieldError("description", "Опишите проблему (до 2000 символов)"));
		} else if (!TextRules.isMultiLine(description)) {
			errors.add(new ApiFieldError("description", "Недопустимые символы"));
		}
		if (categoryId != null && category == null) {
			errors.add(new ApiFieldError("categoryId", "Категория не найдена"));
		}
		if (!errors.isEmpty()) {
			throw Problems.validation(errors);
		}
		if (category != null && !selectable(category)) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "CATEGORY_INACTIVE", "Категория отключена.");
		}

		TicketPriority priority = request.priority();
		if (priority == null && category != null) {
			priority = category.getDefaultPriority();
		}
		if (priority == null) {
			priority = TicketPriority.MEDIUM;
		}

		Instant now = clock.instant();
		Ticket ticket = new Ticket();
		ticket.setNumber(numberGenerator.next(now));
		ticket.setTitle(title);
		ticket.setDescription(description);
		ticket.setStatus(TicketStatus.NEW);
		ticket.setPriority(priority);
		ticket.setCategoryId(categoryId);
		ticket.setRequesterId(actor.id());
		ticket.setCreatedAt(now);
		ticket.setUpdatedAt(now);
		SlaDeadlines deadlines = slaCalculator.calculate(now, categoryId, priority);
		ticket.setResponseDueAt(deadlines.responseDueAt());
		ticket.setResponseWarningAt(deadlines.responseWarningAt());
		ticket.setResolutionDueAt(deadlines.resolutionDueAt());
		ticket.setResolutionWarningAt(deadlines.resolutionWarningAt());
		Ticket saved = ticketRepository.save(ticket);
		routingService.route(saved, now);
		TicketDto dto = support.finish(saved, actor, now);
		publisher.publishEvent(new TicketCreatedEvent(saved.getId(), actor.id(), now));
		return dto;
	}

	/** Категорию можно выбрать, только если активны она и ее родитель. */
	private boolean selectable(Category c) {
		return c.isActive() && (c.getParentId() == null
				|| categoryRepository.findById(c.getParentId()).map(Category::isActive).orElse(false));
	}

	private long count(TicketActor actor, Specification<Ticket> specification) {
		return ticketRepository.count(TicketSpecifications.visibleTo(actor).and(specification));
	}

	private Specification<Ticket> specification(TicketActor actor, TicketFilter filter, Instant now) {
		List<Specification<Ticket>> specifications = new ArrayList<>();
		specifications.add(TicketSpecifications.visibleTo(actor));
		if (filter.statuses() != null && !filter.statuses().isEmpty()) {
			specifications.add(TicketSpecifications.statusIn(filter.statuses()));
		}
		if (filter.priorities() != null && !filter.priorities().isEmpty()) {
			specifications.add(TicketSpecifications.priorityIn(filter.priorities()));
		}
		if (filter.categoryId() != null) {
			specifications.add(TicketSpecifications.categoryIn(withChildren(filter.categoryId())));
		}
		if (filter.assigneeId() != null) {
			specifications.add(TicketSpecifications.assignee(filter.assigneeId()));
		}
		if (filter.unassigned()) {
			specifications.add(TicketSpecifications.unassigned());
		}
		if (filter.groupId() != null) {
			specifications.add(TicketSpecifications.group(filter.groupId()));
		}
		if (filter.createdFrom() != null) {
			specifications.add(TicketSpecifications.createdFrom(filter.createdFrom(), zone));
		}
		if (filter.createdTo() != null) {
			specifications.add(TicketSpecifications.createdTo(filter.createdTo(), zone));
		}
		if (filter.q() != null) {
			specifications.add(TicketSpecifications.text(filter.q()));
		}
		if (filter.mine()) {
			specifications.add(TicketSpecifications.mine(actor.id()));
		}
		if (filter.sla() != null) {
			specifications.add(TicketSpecifications.sla(filter.sla(), now));
		}
		return Specification.allOf(specifications);
	}

	private List<Long> withChildren(Long categoryId) {
		List<Long> ids = new ArrayList<>();
		ids.add(categoryId);
		categoryRepository.findByParentId(categoryId).forEach(child -> ids.add(child.getId()));
		return ids;
	}
}
