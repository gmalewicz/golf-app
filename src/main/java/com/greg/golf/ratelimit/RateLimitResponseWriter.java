package com.greg.golf.ratelimit;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import com.greg.golf.error.ApiErrorResponse;
import com.greg.golf.error.RateLimitExceededException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes the 429 response of the filters, whose exceptions do not reach ApiExceptionHandler.
 */
@RequiredArgsConstructor
public class RateLimitResponseWriter {

	public static final String ERROR_CODE = "37";
	public static final String MESSAGE_KEY = "error-37";

	private final MessageSource messageSource;
	private final JsonMapper jsonMapper;

	public void write(HttpServletRequest request, HttpServletResponse response, RateLimitExceededException ex)
			throws IOException {

		var retryAfter = String.valueOf(ex.getRetryAfterSeconds());
		var message = messageSource.getMessage(MESSAGE_KEY, new Object[] { retryAfter }, request.getLocale());
		var body = jsonMapper.writeValueAsString(new ApiErrorResponse(ERROR_CODE, message));

		response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
		response.setHeader(HttpHeaders.RETRY_AFTER, retryAfter);
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		response.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
	}
}
