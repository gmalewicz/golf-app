package com.greg.golf.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.greg.golf.configuration.MessageSourceConfig;
import com.greg.golf.util.CacheConfig;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;

import java.util.ArrayList;
import java.util.List;

import com.greg.golf.controller.dto.*;
import com.greg.golf.security.oauth.GolfAuthenticationFailureHandler;
import com.greg.golf.security.oauth.GolfAuthenticationSuccessHandler;
import com.greg.golf.security.oauth.GolfOAuth2UserService;
import com.greg.golf.service.UserService;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.modelmapper.ModelMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.annotation.JsonInclude.Include;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.json.JsonMapper;
import com.greg.golf.entity.Course;
import com.greg.golf.error.ApiErrorResponse;
import com.greg.golf.security.JwtAuthenticationEntryPoint;
import com.greg.golf.security.JwtRequestFilter;

import com.greg.golf.service.CourseService;
import com.greg.golf.service.PlayerService;
import static org.mockito.BDDMockito.*;

@Slf4j
@WebMvcTest(CourseController.class)
@Import({CacheConfig.class, ApiExceptionHandler.class, MessageSourceConfig.class})
@AutoConfigureMockMvc(addFilters = false)
class CourseControllerMockTest {

	@SuppressWarnings("unused")
	@MockitoBean
	private CourseService courseService;
	@SuppressWarnings("unused")
	@MockitoBean
	private PlayerService playerService;
	@SuppressWarnings("unused")
	@MockitoBean
	private JwtRequestFilter jwtRequestFilter;
	@SuppressWarnings("unused")
	@MockitoBean
	private JwtAuthenticationEntryPoint jwtAuthenticationEntryPoint;
	@SuppressWarnings("unused")
	@MockitoBean
	private ModelMapper modelMapper;

	@SuppressWarnings("unused")
	@MockitoBean
	private PasswordEncoder bCryptPasswordEncoder;

	@SuppressWarnings("unused")
	@MockitoBean
	private UserService userService;

	@SuppressWarnings("unused")
	@MockitoBean
	private GolfOAuth2UserService golfOAuth2UserService;

	@SuppressWarnings("unused")
	@MockitoBean
	private GolfAuthenticationSuccessHandler golfAuthenticationSuccessHandler;

	@SuppressWarnings("unused")
	@MockitoBean
	private GolfAuthenticationFailureHandler golfAuthenticationFailureHandler;

	@SuppressWarnings("unused")
	@Autowired
	private MockMvc mockMvc;

	private final JsonMapper objectMapper = JsonMapper.builder()
			.configure(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY, true)
			.build();

	// Jackson 3 mappers are immutable, so NON_EMPTY inclusion needs its own instance
	private final JsonMapper nonEmptyMapper = JsonMapper.builder()
			.configure(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY, true)
			.changeDefaultPropertyInclusion(incl -> incl.withValueInclusion(Include.NON_EMPTY))
			.build();

	@DisplayName("Search for courses with valid input")
	@Test
	void searchForCourses_whenValidInput_thenReturns200() throws Exception {

		CourseNameDto courseNameDto = new CourseNameDto("Test");

		mockMvc.perform(post("/rest/SearchForCourse").contentType("application/json").characterEncoding("utf-8")
				.content(objectMapper.writeValueAsString(courseNameDto))).andExpect(status().isOk());
	}

	@DisplayName("Search for courses with null input")
	@Test
	void searchForCourses_whenNullValue_thenReturns400() throws Exception {

		mockMvc.perform(post("/rest/SearchForCourse").contentType("application/json").characterEncoding("utf-8")
				.content(objectMapper.writeValueAsString(null))).andExpect(status().isBadRequest());

	}

	@DisplayName("Search for courses map to business model")
	@Test
	void searchForCourses_whenValidInput_thenMapsToBusinessModel() throws Exception {

		CourseNameDto courseNameDto = new CourseNameDto("Test");

		mockMvc.perform(post("/rest/SearchForCourse").contentType("application/json").characterEncoding("utf-8")
				.content(objectMapper.writeValueAsString(courseNameDto))).andExpect(status().isOk());

		ArgumentCaptor<String> stringCaptor = ArgumentCaptor.forClass(String.class);
		verify(courseService, times(1)).searchForCourses(stringCaptor.capture());
		assertThat(stringCaptor.getValue()).isEqualTo("Test");
	}

	@DisplayName("Search for courses verifying response")
	@Test
	void searchForCourses_whenValidInput_thenReturnsCourseList() throws Exception {

		CourseNameDto courseNameDto = new CourseNameDto("Test");
		Course c = new Course();
		c.setName("Test");
		c.setPar(72);
		c.setHoleNbr(18);
		c.setId(1L);

		List<Course> retVal = new ArrayList<>();
		retVal.add(c);

		CourseDto courseDto = new CourseDto();
		courseDto.setName("Test");
		courseDto.setPar(72);
		courseDto.setHoleNbr(18);
		courseDto.setId(1L);

		when(courseService.searchForCourses("Test")).thenReturn(retVal);
		when(modelMapper.map(c, CourseDto.class)).thenReturn(courseDto);

		MvcResult mvcResult = mockMvc
				.perform(post("/rest/SearchForCourse").contentType("application/json").characterEncoding("utf-8")
						.content(objectMapper.writeValueAsString(courseNameDto)))
				.andExpect(status().isOk()).andReturn();

		String actualResponseBody = mvcResult.getResponse().getContentAsString();

		assertThat(actualResponseBody)
				.isEqualToIgnoringWhitespace(nonEmptyMapper.writeValueAsString(List.of(courseDto)));
	}

	@DisplayName("Delete course with valid input")
	@Test
	@WithMockUser(username="admin",roles={"USER","ADMIN"})
	void deleteCourse_whenValidInput_thenReturns200() throws Exception {

		mockMvc.perform(delete("/rest/Course/1")).andExpect(status().isOk());
	}

	@DisplayName("Delete course with invalid id")
	@Test
	@WithMockUser(username="admin",roles={"USER","ADMIN"})
	void deleteCourse_whenValidInput_thenReturns400_2() throws Exception {

		doThrow(new IllegalArgumentException()).when(courseService).delete(1L);
		MvcResult mvcResult = mockMvc.perform(delete("/rest/Course/1")).andExpect(status().isBadRequest()).andReturn();

		String actualResponseBody = mvcResult.getResponse().getContentAsString();

		assertThat(actualResponseBody)
				.isEqualToIgnoringWhitespace(objectMapper.writeValueAsString(new ApiErrorResponse("16", "Incorrect parameter")));
	}
	
	@DisplayName("Search for sorted courses with valid input")
	@Test
	void getSortedCourses_whenValidInput_thenReturnsCourseList() throws Exception {

		Course c = new Course();
		c.setName("Test");
		c.setPar(72);
		c.setHoleNbr(18);
		c.setId(1L);

		List<Course> retVal = new ArrayList<>();
		retVal.add(c);
		
		CourseDto courseDto = new CourseDto();
		courseDto.setName("Test");
		courseDto.setPar(72);
		courseDto.setHoleNbr(18);
		courseDto.setId(1L);

		when(courseService.getSortedCourses(0)).thenReturn(retVal);
		when(modelMapper.map(c, CourseDto.class)).thenReturn(courseDto);

		MvcResult mvcResult = mockMvc.perform(get("/rest/SortedCourses/0")).andExpect(status().isOk()).andReturn();
		
		String actualResponseBody = mvcResult.getResponse().getContentAsString();

		assertThat(actualResponseBody)
				.isEqualToIgnoringWhitespace(nonEmptyMapper.writeValueAsString(List.of(courseDto)));
	}
	
	@DisplayName("Move course to history")
	@Test
	@WithMockUser(username="admin",roles={"USER","ADMIN"})
	void moveCourseToHistory_whenValidInput_thenReturns200() throws Exception {

		doNothing().when(courseService).moveToHistoryCurse(1L);
		mockMvc.perform(post("/rest/MoveToHistoryCourse/1")).andExpect(status().isOk());
	}


	@DisplayName("Should add tee with correct result")
	@Test
	void addTeeWhenValidInputThenReturns200() throws Exception {

		var input = new CourseTeeDto();
		input.setTee("Ladies red");
		input.setCr(64.6F);
		input.setSr(123);
		input.setSex(false);
		input.setTeeType(0);

		doNothing().when(courseService).addTee(any(), any());

		mockMvc.perform(post("/rest/Tee/1").contentType("application/json").characterEncoding("utf-8")
				.content(objectMapper.writeValueAsString(input))).andExpect(status().isOk()).andReturn();
	}
}
