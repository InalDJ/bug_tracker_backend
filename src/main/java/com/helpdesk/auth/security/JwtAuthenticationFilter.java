package com.helpdesk.auth.security;

import com.helpdesk.audit.entity.SecurityEventType;
import com.helpdesk.audit.service.SecurityEventService;
import com.helpdesk.auth.service.JwtService;
import com.helpdesk.auth.service.JwtService.JwtClaims;
import com.helpdesk.common.web.ProblemResponseWriter;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

// Не бин: создается в SecurityConfig, иначе Boot зарегистрирует фильтр второй раз
public class JwtAuthenticationFilter extends OncePerRequestFilter {

	private static final String BEARER = "Bearer ";

	private final JwtService jwtService;
	private final UserRepository userRepository;
	private final SecurityEventService securityEventService;
	private final ProblemResponseWriter problemWriter;

	public JwtAuthenticationFilter(JwtService jwtService, UserRepository userRepository,
			SecurityEventService securityEventService, ProblemResponseWriter problemWriter) {
		this.jwtService = jwtService;
		this.userRepository = userRepository;
		this.securityEventService = securityEventService;
		this.problemWriter = problemWriter;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String header = request.getHeader(HttpHeaders.AUTHORIZATION);
		if (header == null || !header.startsWith(BEARER)) {
			chain.doFilter(request, response);
			return;
		}
		JwtClaims claims;
		try {
			claims = jwtService.parse(header.substring(BEARER.length()).trim());
		} catch (InvalidTokenException e) {
			reject(request, response, e.expired() ? "TOKEN_EXPIRED" : "UNAUTHORIZED", e.username(),
					e.expired() ? "Срок действия токена истек" : "Недействительный токен");
			return;
		}
		User user = userRepository.findById(claims.userId()).orElse(null);
		if (user == null || !user.isActive() || user.getTokenVersion() != claims.version()
				|| !user.getRole().name().equals(claims.role())) {
			reject(request, response, "UNAUTHORIZED", claims.username(), "Токен отозван или учетная запись отключена");
			return;
		}
		var authentication = UsernamePasswordAuthenticationToken.authenticated(AuthUser.from(user), null,
				List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name())));
		SecurityContext context = SecurityContextHolder.getContextHolderStrategy().createEmptyContext();
		context.setAuthentication(authentication);
		SecurityContextHolder.getContextHolderStrategy().setContext(context);
		chain.doFilter(request, response);
	}

	private void reject(HttpServletRequest request, HttpServletResponse response, String code, String username,
			String details) throws IOException {
		securityEventService.record(SecurityEventType.TOKEN_REJECTED, username, null, details);
		String detail = "TOKEN_EXPIRED".equals(code)
				? "Срок действия сессии истек. Войдите снова."
				: "Требуется вход в систему.";
		problemWriter.write(request, response, HttpStatus.UNAUTHORIZED, code, detail);
	}
}
