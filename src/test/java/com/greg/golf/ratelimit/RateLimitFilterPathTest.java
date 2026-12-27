package com.greg.golf.ratelimit;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RateLimitFilterPathTest {

	@DisplayName("Should select the per-IP policy by exact path")
	@ParameterizedTest
	@CsvSource(nullValues = "none", value = {
			"/rest/Authenticate, LOGIN_IP",
			"/rest/AddPlayer, REGISTER_IP",
			"/rest/AddPlayerOnBehalf, API_IP",
			"/rest/Refresh/1, REFRESH_IP",
			"/oauth2/authorization/google, OAUTH_IP",
			"/login/oauth2/code/google, OAUTH_IP",
			"/rest/Tournament/0, API_IP",
			"/rest/PzgScorecard/1, none",
			"/actuator/health, none" })
	void ipPolicyTest(String path, RateLimitPolicy policy) {
		assertEquals(policy, IpRateLimitFilter.policyFor(path));
	}

	@DisplayName("Should count PZG requests only towards the PZG limit")
	@ParameterizedTest
	@CsvSource({
			"/rest/PzgScorecard/1, PZG_USER",
			"/rest/SearchForPlayer, API_USER|SEARCH_USER",
			"/rest/SearchForCourse, API_USER|SEARCH_USER",
			"/rest/Tournament/0, API_USER",
			"/actuator/health, ''" })
	void userPoliciesTest(String path, String policies) {

		var expected = policies.isEmpty() ? List.of()
				: List.of(policies.split("\\|")).stream().map(RateLimitPolicy::valueOf).toList();
		assertEquals(expected, UserRateLimitFilter.policiesFor(path));
	}
}
