package com.helpdesk.auth.service;

import com.helpdesk.auth.security.InvalidTokenException;
import com.helpdesk.user.entity.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class JwtService {

	public record IssuedToken(String token, Instant expiresAt) {
	}

	public record JwtClaims(String username, long userId, String role, int version) {
	}

	private final SecretKey key;
	private final JwtParser parser;
	private final long expirationMs;
	private final Clock clock;

	public JwtService(@Value("${security.jwt.secret}") String secret,
			@Value("${security.jwt.expiration}") long expirationMs, Clock clock) {
		byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
		if (bytes.length < 32) {
			throw new IllegalStateException("JWT_SECRET должен содержать не меньше 32 байт");
		}
		this.key = Keys.hmacShaKeyFor(bytes);
		this.parser = Jwts.parser().verifyWith(key).clock(() -> Date.from(clock.instant())).build();
		this.expirationMs = expirationMs;
		this.clock = clock;
	}

	public IssuedToken issue(User user) {
		Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
		Instant exp = now.plusMillis(expirationMs).truncatedTo(ChronoUnit.SECONDS);
		String token = Jwts.builder().subject(user.getUsername())
				.claim("uid", user.getId()).claim("role", user.getRole().name()).claim("ver", user.getTokenVersion())
				.issuedAt(Date.from(now)).expiration(Date.from(exp))
				// Алгоритм задан явно: иначе jjwt выбирает его по длине ключа
				.signWith(key, Jwts.SIG.HS256)
				.compact();
		return new IssuedToken(token, exp);
	}

	public JwtClaims parse(String token) {
		try {
			Claims c = parser.parseSignedClaims(token).getPayload();
			return new JwtClaims(c.getSubject(), ((Number) c.get("uid")).longValue(),
					c.get("role", String.class), ((Number) c.get("ver")).intValue());
		} catch (ExpiredJwtException e) {
			throw new InvalidTokenException(true, e.getClaims().getSubject());
		} catch (JwtException | IllegalArgumentException | ClassCastException | NullPointerException e) {
			throw new InvalidTokenException(false, null);
		}
	}
}
