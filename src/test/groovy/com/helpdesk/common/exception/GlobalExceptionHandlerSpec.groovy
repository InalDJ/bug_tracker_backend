package com.helpdesk.common.exception

import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import java.sql.SQLException
import org.springframework.beans.ConversionNotSupportedException
import org.springframework.dao.CannotAcquireLockException
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.dao.OptimisticLockingFailureException
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.mock.http.MockHttpInputMessage
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.authentication.BadCredentialsException
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.context.request.ServletWebRequest
import spock.lang.Specification

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

class GlobalExceptionHandlerSpec extends Specification {

	MockMvc mvc = MockMvcBuilders.standaloneSetup(new TestController())
			.setControllerAdvice(new GlobalExceptionHandler())
			.build()

	def "ApiException превращается в problem+json"() {
		expect:
		mvc.perform(get("/test/api-error"))
				.andExpect(status().is(422))
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath('$.code').value("TEST_CODE"))
				.andExpect(jsonPath('$.detail').value("Тестовая ошибка."))
				.andExpect(jsonPath('$.errors[0].field').value("title"))
	}

	def "ошибка валидации тела запроса"() {
		expect:
		mvc.perform(post("/test/body").contentType(MediaType.APPLICATION_JSON).content('{"name": ""}'))
				.andExpect(status().is(400))
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath('$.code').value("VALIDATION_FAILED"))
				.andExpect(jsonPath('$.detail').value("Проверьте введенные данные."))
				.andExpect(jsonPath('$.errors[0].field').value("name"))
	}

	def "непредвиденная ошибка не раскрывает подробностей"() {
		expect:
		mvc.perform(get("/test/boom"))
				.andExpect(status().is(500))
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath('$.code').value("INTERNAL_ERROR"))
				.andExpect(jsonPath('$.detail').value("Внутренняя ошибка сервера."))
				.andExpect(jsonPath('$.errors').doesNotExist())
	}

	def "неподдерживаемый метод"() {
		expect:
		mvc.perform(delete("/test/get-only"))
				.andExpect(status().is(405))
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath('$.code').value("MALFORMED_REQUEST"))
				.andExpect(jsonPath('$.detail').value("Метод не поддерживается."))
	}

	def "ошибка преобразования на стороне сервера дает INTERNAL_ERROR"() {
		when:
		def response = new GlobalExceptionHandler().handleExceptionInternal(
				new ConversionNotSupportedException("x", Integer, null), null, new HttpHeaders(),
				HttpStatus.INTERNAL_SERVER_ERROR, new ServletWebRequest(new MockHttpServletRequest("GET", "/api/x")))

		then:
		response.statusCode.value() == 500
		response.body.properties.code == "INTERNAL_ERROR"
	}

	def "ошибка данных БД (SQLState класса 22) дает 400"() {
		when:
		def response = new GlobalExceptionHandler().handleIntegrity(
				new DataIntegrityViolationException("x", new SQLException("zero", "22023")),
				new MockHttpServletRequest("POST", "/api/x"))

		then:
		response.statusCode.value() == 400
		response.body.properties.code == "MALFORMED_REQUEST"
		response.body.detail == "Некорректный запрос."
	}

	def "превышение лимита тела при чтении дает 413"() {
		when:
		def response = new GlobalExceptionHandler().handleExceptionInternal(
				new HttpMessageNotReadableException("x", new RequestBodyTooLargeException(),
						new MockHttpInputMessage(new byte[0])), null, new HttpHeaders(),
				HttpStatus.BAD_REQUEST, new ServletWebRequest(new MockHttpServletRequest("POST", "/api/x")))

		then:
		response.statusCode.value() == 413
		response.body.properties.code == "MALFORMED_REQUEST"
	}

	def "исключения безопасности: #path"() {
		expect:
		mvc.perform(get(path))
				.andExpect(status().is(httpStatus))
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath('$.code').value(code))
				.andExpect(jsonPath('$.detail').value(detail))
				.andExpect(httpStatus == 401
						? header().string("WWW-Authenticate", 'Bearer realm="helpdesk"')
						: header().doesNotExist("WWW-Authenticate"))

		where:
		path                    | httpStatus | code           | detail
		"/test/access-denied"   | 403        | "FORBIDDEN"    | "Недостаточно прав."
		"/test/unauthenticated" | 401        | "UNAUTHORIZED" | "Требуется вход в систему."
	}

	def "конфликт блокировок дает 409 VERSION_CONFLICT: #path"() {
		expect:
		mvc.perform(get(path))
				.andExpect(status().is(409))
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath('$.code').value("VERSION_CONFLICT"))
				.andExpect(jsonPath('$.detail').value("Заявка изменена другим пользователем. Обновите страницу."))

		where:
		path << ["/test/deadlock", "/test/optimistic"]
	}

	def "превышение числа попыток дает 429 и Retry-After"() {
		expect:
		mvc.perform(get("/test/too-many"))
				.andExpect(status().is(429))
				.andExpect(header().string("Retry-After", "120"))
				.andExpect(jsonPath('$.code').value("TOO_MANY_ATTEMPTS"))
				.andExpect(jsonPath('$.detail').value("Слишком много попыток входа. Повторите позже."))
	}

	def "неверный или отсутствующий параметр называется в detail: #path"() {
		expect:
		mvc.perform(get(path))
				.andExpect(status().is(400))
				.andExpect(jsonPath('$.code').value("MALFORMED_REQUEST"))
				.andExpect(jsonPath('$.detail').value("Неверное значение параметра size."))

		where:
		path << ["/test/param?size=abc", "/test/param"]
	}

	@RestController
	static class TestController {

		@GetMapping("/test/access-denied")
		String accessDenied() {
			throw new AccessDeniedException("x")
		}

		@GetMapping("/test/unauthenticated")
		String unauthenticated() {
			throw new BadCredentialsException("x")
		}

		@GetMapping("/test/deadlock")
		String deadlock() {
			throw new CannotAcquireLockException("x")
		}

		@GetMapping("/test/optimistic")
		String optimistic() {
			throw new OptimisticLockingFailureException("x")
		}

		@GetMapping("/test/too-many")
		String tooMany() {
			throw new TooManyAttemptsException(120)
		}

		@GetMapping("/test/param")
		String param(@RequestParam("size") Integer size) {
			"ok"
		}

		@GetMapping("/test/api-error")
		String apiError() {
			throw new ApiException(HttpStatus.valueOf(422), "TEST_CODE", "Тестовая ошибка.",
					[new ApiFieldError("title", "Обязательное поле.")])
		}

		@PostMapping("/test/body")
		String body(@Valid @RequestBody TestBody body) {
			"ok"
		}

		@GetMapping("/test/boom")
		String boom() {
			throw new RuntimeException("secret")
		}

		@GetMapping("/test/get-only")
		String getOnly() {
			"ok"
		}
	}

	static class TestBody {
		@NotBlank
		String name
	}
}
