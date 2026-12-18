package com.helpdesk.auth.security;

import com.helpdesk.common.web.ProblemResponseWriter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

// Не бин: создается в SecurityConfig
public class PasswordChangeRequiredFilter extends OncePerRequestFilter {

	private final ProblemResponseWriter problemWriter;

	public PasswordChangeRequiredFilter(ProblemResponseWriter problemWriter) {
		this.problemWriter = problemWriter;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication != null && authentication.getPrincipal() instanceof AuthUser user
				&& user.mustChangePassword() && !isAllowed(request)) {
			problemWriter.write(request, response, HttpStatus.FORBIDDEN, "PASSWORD_CHANGE_REQUIRED",
					"Необходимо сменить пароль.");
			return;
		}
		chain.doFilter(request, response);
	}

	private boolean isAllowed(HttpServletRequest request) {
		String method = request.getMethod();
		String uri = request.getRequestURI();
		return ("GET".equals(method) && "/api/auth/me".equals(uri))
				|| ("POST".equals(method) && "/api/auth/change-password".equals(uri));
	}
}
