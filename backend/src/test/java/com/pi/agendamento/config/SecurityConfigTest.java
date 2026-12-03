package com.pi.agendamento.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.cors.CorsConfiguration;

@DisplayName("SecurityConfig - origens CORS")
class SecurityConfigTest {

    @Test
    @DisplayName("permite origem HTTPS local do app Android e bloqueia origens externas")
    void allowsCapacitorAndroidOriginOnly() {
        SecurityConfig securityConfig = new SecurityConfig(null, null);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/auth/me");
        CorsConfiguration cors = securityConfig.corsConfigurationSource().getCorsConfiguration(request);

        assertThat(cors).isNotNull();
        assertThat(cors.checkOrigin("https://localhost")).isEqualTo("https://localhost");
        assertThat(cors.checkOrigin("https://example.com")).isNull();
    }
}
