package com.greg.golf.service;

import java.util.List;

import com.greg.golf.error.GeneralException;
import com.greg.golf.ratelimit.RateLimitPolicy;
import com.greg.golf.ratelimit.RateLimitService;
import jakarta.mail.MessagingException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * Sends notifications within the email limits. Call it only after the owner check and with at least one recipient, so
 * that requests which send nothing do not use up the limit shared by all users.
 */
@RequiredArgsConstructor
@Service
public class NotificationMailer {

	private final EmailServiceImpl emailServiceImpl;
	private final RateLimitService rateLimitService;

	public void send(List<String> recipients, String title, String content) {

		var userId = SecurityContextHolder.getContext().getAuthentication().getName();
		var subject = "user=" + userId;
		var taken = rateLimitService.takeAll(List.of(
				RateLimitPolicy.EMAIL_USER.permit(userId, subject),
				RateLimitPolicy.EMAIL_GLOBAL.permit("all", subject, recipients.size())));

		try {
			emailServiceImpl.sendEmail(recipients.toArray(new String[0]), title, content);
		} catch (MessagingException e) {
			rateLimitService.refund(taken);
			throw new GeneralException();
		} catch (RuntimeException e) {
			rateLimitService.refund(taken);
			throw e;
		}
	}
}
