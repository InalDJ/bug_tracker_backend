package com.helpdesk.common.exception;

import com.helpdesk.common.web.ProblemResponseWriter;
import jakarta.servlet.http.HttpServletRequest;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.TypeMismatchException;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

	private static final String VALIDATION_FAILED = "VALIDATION_FAILED";
	private static final String MALFORMED_REQUEST = "MALFORMED_REQUEST";
	private static final String INTERNAL_ERROR = "INTERNAL_ERROR";

	private static final String VALIDATION_DETAIL = "Проверьте введенные данные.";
	private static final String MALFORMED_DETAIL = "Некорректный запрос.";
	private static final String INTERNAL_DETAIL = "Внутренняя ошибка сервера.";
	private static final String VERSION_CONFLICT_DETAIL = "Заявка изменена другим пользователем. Обновите страницу.";
	private static final String TOO_LARGE_DETAIL = "Слишком большой запрос.";

	@Override
	protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
			HttpStatusCode statusCode, WebRequest request) {
		String code;
		String detail;
		List<ApiFieldError> errors = List.of();
		if (bodyTooLarge(ex)) {
			statusCode = HttpStatusCode.valueOf(413);
			code = MALFORMED_REQUEST;
			detail = TOO_LARGE_DETAIL;
		} else if (statusCode.is5xxServerError()) {
			log.error("Внутренняя ошибка при обработке запроса", ex);
			code = INTERNAL_ERROR;
			detail = INTERNAL_DETAIL;
		} else if (ex instanceof MethodArgumentNotValidException invalid) {
			code = VALIDATION_FAILED;
			detail = VALIDATION_DETAIL;
			errors = fieldErrors(invalid);
		} else if (ex instanceof HandlerMethodValidationException invalid) {
			code = VALIDATION_FAILED;
			detail = VALIDATION_DETAIL;
			errors = fieldErrors(invalid);
		} else if (ex instanceof MethodArgumentTypeMismatchException mismatch) {
			code = MALFORMED_REQUEST;
			detail = invalidParameter(mismatch.getName());
		} else if (ex instanceof MissingServletRequestParameterException missing) {
			code = MALFORMED_REQUEST;
			detail = invalidParameter(missing.getParameterName());
		} else if (ex instanceof HttpMessageNotReadableException || ex instanceof TypeMismatchException) {
			code = MALFORMED_REQUEST;
			detail = MALFORMED_DETAIL;
		} else if (ex instanceof HttpRequestMethodNotSupportedException) {
			code = MALFORMED_REQUEST;
			detail = "Метод не поддерживается.";
		} else if (ex instanceof NoResourceFoundException || ex instanceof NoHandlerFoundException) {
			code = "NOT_FOUND";
			detail = "Ресурс не найден.";
		} else if (ex instanceof MaxUploadSizeExceededException) {
			code = "ATTACHMENT_TOO_LARGE";
			detail = "Файл слишком большой.";
		} else {
			code = MALFORMED_REQUEST;
			detail = MALFORMED_DETAIL;
		}
		ProblemDetail problem = problem(statusCode, code, detail, errors,
				((ServletWebRequest) request).getRequest());
		return super.handleExceptionInternal(ex, problem, headers, statusCode, request);
	}

	@ExceptionHandler(ApiException.class)
	public ResponseEntity<ProblemDetail> handleApi(ApiException ex, HttpServletRequest request) {
		return response(ex.getStatus(), ex.getCode(), ex.getMessage(), ex.getErrors(), request);
	}

	@ExceptionHandler(TooManyAttemptsException.class)
	public ResponseEntity<ProblemDetail> handleTooManyAttempts(TooManyAttemptsException ex,
			HttpServletRequest request) {
		return ResponseEntity.status(ex.getStatus())
				.header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getRetryAfterSeconds()))
				.body(problem(ex.getStatus(), ex.getCode(), ex.getMessage(), ex.getErrors(), request));
	}

	/** Ошибки разбора multipart, не связанные с размером (413 обрабатывает базовый класс). */
	@ExceptionHandler(MultipartException.class)
	public ResponseEntity<ProblemDetail> handleMultipart(MultipartException ex, HttpServletRequest request) {
		log.warn("Некорректный multipart-запрос", ex);
		return response(HttpStatus.BAD_REQUEST, MALFORMED_REQUEST, MALFORMED_DETAIL, List.of(), request);
	}

	@ExceptionHandler(AccessDeniedException.class)
	public ResponseEntity<ProblemDetail> handleAccessDenied(HttpServletRequest request) {
		return response(HttpStatus.FORBIDDEN, "FORBIDDEN", "Недостаточно прав.", List.of(), request);
	}

	@ExceptionHandler(AuthenticationException.class)
	public ResponseEntity<ProblemDetail> handleAuthentication(HttpServletRequest request) {
		return response(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Требуется вход в систему.", List.of(), request);
	}

	@ExceptionHandler(OptimisticLockingFailureException.class)
	public ResponseEntity<ProblemDetail> handleOptimisticLock(HttpServletRequest request) {
		return response(HttpStatus.CONFLICT, "VERSION_CONFLICT", VERSION_CONFLICT_DETAIL, List.of(), request);
	}

	/** Дедлок или отказ в блокировке: транзакция прервана, клиент повторяет действие. */
	@ExceptionHandler(PessimisticLockingFailureException.class)
	public ResponseEntity<ProblemDetail> handlePessimisticLock(PessimisticLockingFailureException ex,
			HttpServletRequest request) {
		log.warn("Конфликт блокировок при обработке запроса", ex);
		return response(HttpStatus.CONFLICT, "VERSION_CONFLICT", VERSION_CONFLICT_DETAIL, List.of(), request);
	}

	/** Известные ограничения БД дают тот же ответ, что и проверки сервисов; ошибки данных - 400; прочие - 500. */
	@ExceptionHandler(DataIntegrityViolationException.class)
	public ResponseEntity<ProblemDetail> handleIntegrity(DataIntegrityViolationException ex,
			HttpServletRequest request) {
		return ConstraintViolations.toApiException(ex)
				.map(api -> response(api.getStatus(), api.getCode(), api.getMessage(), api.getErrors(), request))
				.orElseGet(() -> {
					if (dataException(ex)) {
						log.warn("Недопустимые данные запроса", ex);
						return response(HttpStatus.BAD_REQUEST, MALFORMED_REQUEST, MALFORMED_DETAIL, List.of(),
								request);
					}
					return handleUnexpected(ex, request);
				});
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<ProblemDetail> handleUnexpected(Exception ex, HttpServletRequest request) {
		if (bodyTooLarge(ex)) {
			return response(HttpStatusCode.valueOf(413), MALFORMED_REQUEST, TOO_LARGE_DETAIL, List.of(), request);
		}
		log.error("Внутренняя ошибка при обработке запроса", ex);
		return response(HttpStatus.INTERNAL_SERVER_ERROR, INTERNAL_ERROR, INTERNAL_DETAIL, List.of(), request);
	}

	private static boolean bodyTooLarge(Throwable ex) {
		Throwable current = ex;
		for (int depth = 0; current != null && depth < 20; depth++) {
			if (current instanceof RequestBodyTooLargeException) {
				return true;
			}
			current = current.getCause();
		}
		return false;
	}

	/** SQLState класса 22 (data exception): нулевой байт, переполнение. */
	private static boolean dataException(Throwable ex) {
		Throwable current = ex;
		for (int depth = 0; current != null && depth < 20; depth++) {
			if (current instanceof SQLException sql && sql.getSQLState() != null && sql.getSQLState().startsWith("22")) {
				return true;
			}
			current = current.getCause();
		}
		return false;
	}

	private ResponseEntity<ProblemDetail> response(HttpStatusCode status, String code, String detail,
			List<ApiFieldError> errors, HttpServletRequest request) {
		ResponseEntity.BodyBuilder builder = ResponseEntity.status(status);
		if (status.isSameCodeAs(HttpStatus.UNAUTHORIZED)) {
			builder.header(HttpHeaders.WWW_AUTHENTICATE, ProblemResponseWriter.BEARER_CHALLENGE);
		}
		return builder.body(problem(status, code, detail, errors, request));
	}

	private ProblemDetail problem(HttpStatusCode status, String code, String detail, List<ApiFieldError> errors,
			HttpServletRequest request) {
		return ProblemDetails.create(status, code, detail, errors, request.getRequestURI());
	}

	private String invalidParameter(String name) {
		return "Неверное значение параметра " + name + ".";
	}

	private List<ApiFieldError> fieldErrors(MethodArgumentNotValidException ex) {
		List<ApiFieldError> errors = new ArrayList<>();
		ex.getBindingResult().getFieldErrors()
				.forEach(error -> errors.add(new ApiFieldError(error.getField(), error.getDefaultMessage())));
		ex.getBindingResult().getGlobalErrors()
				.forEach(error -> errors.add(new ApiFieldError(error.getObjectName(), error.getDefaultMessage())));
		return errors;
	}

	private List<ApiFieldError> fieldErrors(HandlerMethodValidationException ex) {
		List<ApiFieldError> errors = new ArrayList<>();
		for (ParameterValidationResult result : ex.getParameterValidationResults()) {
			for (MessageSourceResolvable error : result.getResolvableErrors()) {
				String field = error instanceof FieldError fieldError
						? fieldError.getField()
						: result.getMethodParameter().getParameterName();
				errors.add(new ApiFieldError(field, error.getDefaultMessage()));
			}
		}
		return errors;
	}
}
