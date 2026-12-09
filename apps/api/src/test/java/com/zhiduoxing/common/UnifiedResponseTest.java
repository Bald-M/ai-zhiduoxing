package com.zhiduoxing.common;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.zhiduoxing.security.AppTokenService;
import com.zhiduoxing.testsupport.IntegrationTest;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@IntegrationTest
class UnifiedResponseTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private AppTokenService appTokenService;

    private String bearer;

    @BeforeEach
    void issueToken() {
        bearer = "Bearer " + appTokenService.issue(201L).token();
    }

    @Test
    void healthReturnsOkWithAllComponentsUpAndTraceId() throws Exception {
        MvcResult result =
                mockMvc.perform(get("/api/health"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value("OK"))
                        .andExpect(jsonPath("$.message").value("成功"))
                        .andExpect(jsonPath("$.data.status").value("UP"))
                        .andExpect(jsonPath("$.data.components.database").value("UP"))
                        .andExpect(jsonPath("$.data.components.redis").value("UP"))
                        .andExpect(jsonPath("$.data.components.rabbitmq").value("UP"))
                        .andExpect(jsonPath("$.errors").doesNotExist())
                        .andReturn();

        String bodyTraceId = JsonPath.read(result.getResponse().getContentAsString(), "$.traceId");
        header().string("X-Trace-Id", bodyTraceId).match(result);
    }

    @Test
    void validationErrorsListEveryInvalidField() throws Exception {
        mockMvc.perform(
                        post("/api/app/probe/validation")
                                .header("Authorization", bearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"name\":\" \",\"count\":11}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.data").isEmpty())
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("name", "count")));
    }

    @Test
    void wrongFieldTypeIsValidationFailure() throws Exception {
        mockMvc.perform(
                        post("/api/app/probe/validation")
                                .header("Authorization", bearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"name\":\"a\",\"count\":\"abc\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("count"));
    }

    @Test
    void malformedJsonIsBadRequest() throws Exception {
        mockMvc.perform(
                        post("/api/app/probe/validation")
                                .header("Authorization", bearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @Test
    void bizExceptionMapsToItsHttpStatusAndMessage() throws Exception {
        mockMvc.perform(get("/api/app/probe/biz-error").header("Authorization", bearer))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("课程不存在"));
    }

    @Test
    void unexpectedErrorHidesInternalDetails() throws Exception {
        mockMvc.perform(get("/api/app/probe/unexpected-error").header("Authorization", bearer))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.message").value("系统繁忙，请稍后重试"))
                .andExpect(content().string(not(Matchers.containsString("internal detail"))));
    }

    @Test
    void unsupportedMethodIs405() throws Exception {
        mockMvc.perform(post("/api/health"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    void textInputIsTrimmedInBodyAndQuery() throws Exception {
        mockMvc.perform(
                        post("/api/app/probe/validation")
                                .header("Authorization", bearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"name\":\"  智多星  \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value("智多星"));
        mockMvc.perform(
                        get("/api/app/probe/echo")
                                .header("Authorization", bearer)
                                .param("keyword", "  java "))
                .andExpect(jsonPath("$.data").value("java"));
    }

    @Test
    void unsupportedContentTypeIsClientError() throws Exception {
        mockMvc.perform(
                        post("/api/app/probe/validation")
                                .header("Authorization", bearer)
                                .contentType(MediaType.TEXT_PLAIN)
                                .content("name"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    @Test
    void registeredUniqueConstraintMapsToBusinessCode() throws Exception {
        mockMvc.perform(post("/api/app/probe/duplicate-role").header("Authorization", bearer))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROLE_NAME_DUPLICATED"))
                .andExpect(jsonPath("$.message").value("角色名已存在"));
    }

    @Test
    void unregisteredUniqueConstraintIsInternalError() throws Exception {
        mockMvc.perform(post("/api/app/probe/duplicate-permission").header("Authorization", bearer))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));
    }

    @Test
    void timesAreSerializedInBeijingTime() throws Exception {
        mockMvc.perform(get("/api/app/probe/time").header("Authorization", bearer))
                .andExpect(jsonPath("$.data").value("2026-12-08T14:20:00+08:00"));
    }
}
