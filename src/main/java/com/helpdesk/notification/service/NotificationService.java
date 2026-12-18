package com.helpdesk.notification.service;

import com.helpdesk.common.event.CommentAddedEvent;
import com.helpdesk.common.event.SlaBreachedEvent;
import com.helpdesk.common.event.SlaDigestEvent;
import com.helpdesk.common.event.SlaDigestItem;
import com.helpdesk.common.event.SlaWarningEvent;
import com.helpdesk.common.event.TicketAssignedEvent;
import com.helpdesk.common.event.TicketCreatedEvent;
import com.helpdesk.common.event.TicketEscalatedEvent;
import com.helpdesk.common.event.TicketStatusChangedEvent;
import com.helpdesk.common.util.TextRules;
import com.helpdesk.notification.entity.EmailOutbox;
import com.helpdesk.notification.entity.EmailStatus;
import com.helpdesk.notification.entity.Notification;
import com.helpdesk.notification.entity.NotificationTemplate;
import com.helpdesk.notification.entity.NotificationType;
import com.helpdesk.notification.repository.EmailOutboxRepository;
import com.helpdesk.notification.repository.NotificationRepository;
import com.helpdesk.notification.repository.NotificationTemplateRepository;
import com.helpdesk.ticket.dto.SlaTarget;
import com.helpdesk.ticket.entity.Ticket;
import com.helpdesk.ticket.entity.TicketStatus;
import com.helpdesk.ticket.repository.TicketRepository;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import com.helpdesk.user.repository.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Создание in-app уведомлений и писем outbox по событиям (приложение Ж, план раздел 11). */
@Service
@Transactional
public class NotificationService {

	private static final int MAX_TITLE = 255;
	private static final int MAX_IN_APP_BODY = 1000;
	/** Задержка письма о смене статуса: за это время его может заменить более позднее. */
	private static final Duration STATUS_DELAY = Duration.ofSeconds(60);
	private static final Set<NotificationType> REPLACES_PENDING_STATUS = EnumSet.of(
			NotificationType.TICKET_RESOLVED_REQUESTER, NotificationType.TICKET_CLOSED_REQUESTER,
			NotificationType.TICKET_STATUS_CHANGED_REQUESTER);
	private static final String DELETE_PENDING_STATUS = "DELETE FROM email_outbox WHERE status = 'PENDING'"
			+ " AND template_code = 'TICKET_STATUS_CHANGED_REQUESTER' AND ticket_id = :ticketId"
			+ " AND recipient_user_id = :userId";

	private static final Channels EMAIL_ONLY = new Channels(false, true);
	private static final Channels IN_APP_ONLY = new Channels(true, false);
	private static final Channels BOTH = new Channels(true, true);

	private record Channels(boolean inApp, boolean email) {

		Channels or(Channels other) {
			return new Channels(inApp || other.inApp, email || other.email);
		}
	}

	private final TicketRepository ticketRepository;
	private final UserRepository userRepository;
	private final NotificationTemplateRepository templateRepository;
	private final NotificationRepository notificationRepository;
	private final EmailOutboxRepository outboxRepository;
	private final NamedParameterJdbcTemplate jdbc;
	private final NotificationValues values;

	public NotificationService(TicketRepository ticketRepository, UserRepository userRepository,
			NotificationTemplateRepository templateRepository, NotificationRepository notificationRepository,
			EmailOutboxRepository outboxRepository, NamedParameterJdbcTemplate jdbc, NotificationValues values) {
		this.ticketRepository = ticketRepository;
		this.userRepository = userRepository;
		this.templateRepository = templateRepository;
		this.notificationRepository = notificationRepository;
		this.outboxRepository = outboxRepository;
		this.jdbc = jdbc;
		this.values = values;
	}

	public void ticketCreated(TicketCreatedEvent e) {
		Ticket ticket = ticket(e.ticketId());
		deliver(NotificationType.TICKET_CREATED_REQUESTER, ticket,
				to(userById(ticket.getRequesterId()), EMAIL_ONLY), Map.of(), e.actorId(), true, e.occurredAt());
		deliver(NotificationType.TICKET_CREATED_OPERATOR, ticket, to(operators(), BOTH), Map.of(), e.actorId(),
				false, e.occurredAt());
		if (ticket.getAssigneeId() != null || ticket.getGroupId() != null) {
			deliver(NotificationType.TICKET_ASSIGNED_EXECUTOR, ticket, to(assigneeOrGroup(ticket), BOTH), Map.of(),
					e.actorId(), false, e.occurredAt());
		}
	}

	public void ticketAssigned(TicketAssignedEvent e) {
		Ticket ticket = ticket(e.ticketId());
		List<User> recipients = List.of();
		if (ticket.getAssigneeId() != null) {
			if (!ticket.getAssigneeId().equals(e.prevAssigneeId())) {
				recipients = userById(ticket.getAssigneeId());
			}
		} else if (!Objects.equals(ticket.getGroupId(), e.prevGroupId())) {
			recipients = groupExecutors(ticket.getGroupId());
		}
		deliver(NotificationType.TICKET_ASSIGNED_EXECUTOR, ticket, to(recipients, BOTH), Map.of(), e.actorId(),
				false, e.occurredAt());
	}

	public void statusChanged(TicketStatusChangedEvent e) {
		Ticket ticket = ticket(e.ticketId());
		// подпись статуса из события: заявка могла измениться после него
		Map<String, String> extra = Map.of("status", TemplateVariables.STATUS_LABEL.get(e.to()),
				"comment", Objects.requireNonNullElse(e.comment(), ""));
		NotificationType type = switch (e.to()) {
			case RESOLVED -> NotificationType.TICKET_RESOLVED_REQUESTER;
			case CLOSED -> NotificationType.TICKET_CLOSED_REQUESTER;
			default -> NotificationType.TICKET_STATUS_CHANGED_REQUESTER;
		};
		deliver(type, ticket, to(userById(ticket.getRequesterId()), BOTH), extra, e.actorId(), false,
				e.occurredAt());
		if (e.from() == TicketStatus.RESOLVED && e.to() == TicketStatus.IN_PROGRESS) {
			List<User> staff = Stream.concat(userById(ticket.getAssigneeId()).stream(), operators().stream()).toList();
			deliver(NotificationType.TICKET_REOPENED_STAFF, ticket, to(staff, BOTH), extra, e.actorId(), false,
					e.occurredAt());
		}
	}

	public void commentAdded(CommentAddedEvent e) {
		Ticket ticket = ticket(e.ticketId());
		Map<String, String> extra = Map.of("comment", e.body());
		if (Objects.equals(e.actorId(), ticket.getRequesterId())) {
			List<User> staff = ticket.getAssigneeId() == null ? operators() : userById(ticket.getAssigneeId());
			deliver(NotificationType.TICKET_COMMENT_STAFF, ticket, to(staff, BOTH), extra, e.actorId(), false,
					e.occurredAt());
		} else {
			deliver(NotificationType.TICKET_COMMENT_REQUESTER, ticket, to(userById(ticket.getRequesterId()), BOTH),
					extra, e.actorId(), false, e.occurredAt());
		}
	}

	public void ticketEscalated(TicketEscalatedEvent e) {
		Ticket ticket = ticket(e.ticketId());
		// причина - внутренний комментарий: получателями остаются только сотрудники
		List<User> staff = Stream.concat(assigneeOrGroup(ticket).stream(), operators().stream())
				.filter(user -> user.getRole() == UserRole.OPERATOR || user.getRole() == UserRole.EXECUTOR
						|| user.getRole() == UserRole.ADMIN)
				.toList();
		deliver(NotificationType.TICKET_ESCALATED, ticket, to(staff, BOTH), Map.of("comment", e.reason()),
				e.actorId(), false, e.occurredAt());
	}

	public void slaWarning(SlaWarningEvent e) {
		Ticket ticket = ticket(e.ticketId());
		Map<User, Channels> recipients = to(
				ticket.getAssigneeId() == null ? operators() : userById(ticket.getAssigneeId()), BOTH);
		admins().forEach(admin -> recipients.merge(admin, IN_APP_ONLY, Channels::or));
		deliver(NotificationType.SLA_WARNING, ticket, recipients, Map.of(), null, false, e.occurredAt());
	}

	public void slaBreached(SlaBreachedEvent e) {
		Ticket ticket = ticket(e.ticketId());
		List<User> staff = Stream.concat(userById(ticket.getAssigneeId()).stream(), admins().stream()).toList();
		deliver(NotificationType.SLA_BREACHED, ticket, to(staff, BOTH), Map.of(), null, false, e.occurredAt());
	}

	public void slaDigest(SlaDigestEvent e) {
		// на заявку одна отметка: нарушение важнее предупреждения, при равенстве - реакция
		Comparator<SlaDigestItem> importance = Comparator.comparing((SlaDigestItem item) -> !item.breached())
				.thenComparing(SlaDigestItem::target);
		Map<Long, SlaDigestItem> items = e.items().stream().collect(Collectors.toMap(SlaDigestItem::ticketId,
				Function.identity(), BinaryOperator.minBy(importance)));
		String list = ticketRepository.findAllById(items.keySet()).stream()
				.sorted(Comparator.comparing(Ticket::getNumber))
				.map(ticket -> digestLine(ticket, items.get(ticket.getId())))
				.collect(Collectors.joining("\n"));
		deliver(NotificationType.SLA_DIGEST_OPERATOR, null, to(operators(), BOTH), Map.of("ticketsList", list), null,
				false, e.occurredAt());
	}

	private String digestLine(Ticket ticket, SlaDigestItem item) {
		String due = item.target() == SlaTarget.RESPONSE
				? "ответить до " + values.format(ticket.getResponseDueAt())
				: "решить до " + values.format(ticket.getResolutionDueAt());
		return "- " + ticket.getNumber() + " «" + ticket.getTitle() + "»: " + due
				+ (item.breached() ? " (нарушен)" : " (под угрозой)");
	}

	private void deliver(NotificationType type, Ticket ticket, Map<User, Channels> recipients,
			Map<String, String> extra, Long actorId, boolean includeActor, Instant at) {
		NotificationTemplate template = templateRepository.findById(type.name()).orElse(null);
		if (template == null || !template.isEnabled()) {
			return;
		}
		SortedMap<Long, User> users = new TreeMap<>();
		Map<Long, Channels> channels = new HashMap<>();
		recipients.forEach((user, userChannels) -> {
			if (user.isActive() && (includeActor || !user.getId().equals(actorId))) {
				users.put(user.getId(), user);
				channels.merge(user.getId(), userChannels, Channels::or);
			}
		});
		if (users.isEmpty()) {
			return;
		}
		Map<String, String> base = ticket == null ? values.empty() : values.forTicket(ticket);
		Long ticketId = ticket == null ? null : ticket.getId();
		for (User user : users.values()) {
			Map<String, String> variables = new HashMap<>(base);
			variables.put("recipientName", user.getFullName());
			variables.putAll(extra);
			String subject = TemplateRenderer.truncate(
					TextRules.toSingleLine(TemplateRenderer.render(template.getSubject(), variables)), MAX_TITLE);
			String body = TemplateRenderer.render(template.getBody(), variables);
			if (channels.get(user.getId()).inApp()) {
				saveInApp(type, user, ticketId, subject, body, at);
			}
			if (channels.get(user.getId()).email()) {
				saveEmail(type, user, ticketId, subject, body, at);
			}
		}
	}

	private void saveInApp(NotificationType type, User user, Long ticketId, String title, String body, Instant at) {
		Notification notification = new Notification();
		notification.setUserId(user.getId());
		notification.setTicketId(ticketId);
		notification.setType(type);
		notification.setTitle(title);
		notification.setBody(TemplateRenderer.truncate(body, MAX_IN_APP_BODY));
		notification.setCreatedAt(at);
		notificationRepository.save(notification);
	}

	private void saveEmail(NotificationType type, User user, Long ticketId, String subject, String body, Instant at) {
		if (REPLACES_PENDING_STATUS.contains(type)) {
			jdbc.update(DELETE_PENDING_STATUS, Map.of("ticketId", ticketId, "userId", user.getId()));
		}
		EmailOutbox email = new EmailOutbox();
		email.setRecipientUserId(user.getId());
		email.setRecipientEmail(user.getEmail());
		email.setSubject(subject);
		email.setBody(body);
		email.setTicketId(ticketId);
		email.setTemplateCode(type.name());
		email.setStatus(EmailStatus.PENDING);
		email.setAttempts(0);
		email.setNextAttemptAt(type == NotificationType.TICKET_STATUS_CHANGED_REQUESTER ? at.plus(STATUS_DELAY) : at);
		email.setCreatedAt(at);
		outboxRepository.save(email);
	}

	private Ticket ticket(Long id) {
		return ticketRepository.findById(id).orElseThrow();
	}

	private List<User> userById(Long id) {
		return id == null ? List.of() : userRepository.findById(id).stream().toList();
	}

	private List<User> operators() {
		return userRepository.findByRoleAndActiveTrueOrderByIdAsc(UserRole.OPERATOR);
	}

	private List<User> admins() {
		return userRepository.findByRoleAndActiveTrueOrderByIdAsc(UserRole.ADMIN);
	}

	private List<User> groupExecutors(Long groupId) {
		return groupId == null ? List.of() : userRepository.findActiveExecutorsByGroupId(groupId);
	}

	private List<User> assigneeOrGroup(Ticket ticket) {
		return ticket.getAssigneeId() == null ? groupExecutors(ticket.getGroupId()) : userById(ticket.getAssigneeId());
	}

	private static Map<User, Channels> to(Collection<User> users, Channels channels) {
		Map<User, Channels> recipients = new HashMap<>();
		users.forEach(user -> recipients.merge(user, channels, Channels::or));
		return recipients;
	}
}
