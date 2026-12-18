package com.helpdesk.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.helpdesk.IntegrationTestBase;
import com.helpdesk.common.exception.ApiException;
import com.helpdesk.common.exception.ConstraintViolations;
import com.helpdesk.user.entity.User;
import com.helpdesk.user.entity.UserRole;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Hibernate извлекает имя ограничения из ответа настоящего PostgreSQL. */
class ConstraintNamesIT extends IntegrationTestBase {

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Test
	void duplicateEmailMapsToEmailTaken() {
		createUser("ivanov", UserRole.REQUESTER, "Secret2026", false);

		assertThat(saveDuplicate("petrov", "ivanov@helpdesk.local")).isEqualTo("EMAIL_TAKEN");
	}

	@Test
	void duplicateUsernameMapsToUsernameTaken() {
		createUser("ivanov", UserRole.REQUESTER, "Secret2026", false);

		assertThat(saveDuplicate("IVANOV", "other@helpdesk.local")).isEqualTo("USERNAME_TAKEN");
	}

	/** Вставляет дубль мимо проверок сервиса и возвращает код сопоставленной ошибки. */
	private String saveDuplicate(String username, String email) {
		User copy = new User();
		copy.setUsername(username);
		copy.setPasswordHash(passwordEncoder.encode("Secret2026"));
		copy.setFullName(username);
		copy.setEmail(email);
		copy.setRole(UserRole.REQUESTER);
		copy.setActive(true);
		copy.setCreatedAt(clock.instant());
		copy.setUpdatedAt(clock.instant());
		TransactionTemplate transaction = new TransactionTemplate(transactionManager);

		Throwable failure = catchThrowable(
				() -> transaction.executeWithoutResult(status -> userRepository.saveAndFlush(copy)));

		assertThat(failure).isInstanceOf(DataIntegrityViolationException.class);
		return ConstraintViolations.toApiException(failure).map(ApiException::getCode).orElse(null);
	}
}
