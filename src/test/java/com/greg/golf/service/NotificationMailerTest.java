package com.greg.golf.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.time.Duration;
import java.util.Collections;
import java.util.List;

import com.greg.golf.configurationproperties.RateLimitProperties;
import com.greg.golf.configurationproperties.RateLimitProperties.Mode;
import com.greg.golf.error.GeneralException;
import com.greg.golf.error.RateLimitExceededException;
import com.greg.golf.ratelimit.RateLimitPolicy;
import com.greg.golf.ratelimit.RateLimitService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.mail.MessagingException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailSendException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

class NotificationMailerTest {

	private EmailServiceImpl emailService;
	private NotificationMailer mailer;

	@BeforeEach
	void setUp() {

		var properties = new RateLimitProperties();
		properties.setMode(Mode.ENFORCE);
		limit(properties, RateLimitPolicy.EMAIL_USER, 2);
		limit(properties, RateLimitPolicy.EMAIL_GLOBAL, 10);

		emailService = mock(EmailServiceImpl.class);
		mailer = new NotificationMailer(emailService, new RateLimitService(properties, new SimpleMeterRegistry()));
		loginAs("1");
	}

	@AfterEach
	void tearDown() {
		SecurityContextHolder.clearContext();
	}

	private static void limit(RateLimitProperties properties, RateLimitPolicy policy, int capacity) {

		var limit = new RateLimitProperties.Limit();
		limit.setCapacity(capacity);
		limit.setPeriod(Duration.ofDays(1));
		var configuration = new RateLimitProperties.Policy();
		configuration.setLimits(List.of(limit));
		properties.getPolicies().put(policy.getId(), configuration);
	}

	private static void loginAs(String userId) {
		SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken(userId, null));
	}

	private void send(int recipients) {
		mailer.send(Collections.nCopies(recipients, "a@example.com"), "title", "content");
	}

	@DisplayName("Should limit notifications per user")
	@Test
	void limitsNotificationsPerUserTest() throws MessagingException {

		send(1);
		send(1);
		assertThrows(RateLimitExceededException.class, () -> send(1));
		verify(emailService, times(2)).sendEmail(any(), any(), any());

		loginAs("2");
		assertDoesNotThrow(() -> send(1));
	}

	@DisplayName("Should count recipients towards the limit shared by all users")
	@Test
	void limitsRecipientsOfAllUsersTest() {

		send(6);
		loginAs("2");
		assertThrows(RateLimitExceededException.class, () -> send(5));
		assertDoesNotThrow(() -> send(4));
	}

	@DisplayName("Should not count emails that could not be sent")
	@Test
	void failedEmailIsRefundedTest() throws MessagingException {

		doThrow(MessagingException.class).when(emailService).sendEmail(any(), any(), any());
		assertThrows(GeneralException.class, () -> send(10));
		doThrow(new MailSendException("")).when(emailService).sendEmail(any(), any(), any());
		assertThrows(MailSendException.class, () -> send(10));

		doNothing().when(emailService).sendEmail(any(), any(), any());
		assertDoesNotThrow(() -> send(10));
	}
}
