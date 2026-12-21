package io.github.cassio.ms_audit.adapter.in.web.filter;

import jakarta.servlet.ServletException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CorrelatorFilterTest {

    CorrelatorFilter sut = new CorrelatorFilter();

    @ParameterizedTest
    @ValueSource(strings = {"/audit/v1/actuator/health", "/audit/v1/actuator/prometheus"})
    @ExtendWith(OutputCaptureExtension.class)
    void shouldNotLogMonitoringRequests(String uri, CapturedOutput output) throws Exception {
        sut.doFilter(requestTo(uri), new MockHttpServletResponse(), new MockFilterChain());

        assertThat(output).doesNotContain("/actuator/");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/audit/v1/any/actuator/health", "/audit/v1/actuator/health/other", "/audit/v1/actuator/prometheus/other", "/audit/v1/any"})
    @ExtendWith(OutputCaptureExtension.class)
    void shouldLogOtherRequests(String uri, CapturedOutput output) throws Exception {
        sut.doFilter(requestTo(uri), new MockHttpServletResponse(), new MockFilterChain());

        assertThat(output).contains("→ GET " + uri, "← GET " + uri);
    }

    @Test
    void shouldNotHideFailures() {
        var failure = new ServletException("failure");

        assertThatThrownBy(() -> sut.doFilter(requestTo("/any"), new MockHttpServletResponse(), (request, response) -> {
            throw failure;
        })).isSameAs(failure);
    }

    private static MockHttpServletRequest requestTo(String uri) {
        var request = new MockHttpServletRequest("GET", uri);
        request.setContextPath("/audit/v1");
        return request;
    }
}
