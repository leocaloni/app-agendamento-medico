package com.pi.agendamento.config;

import java.io.IOException;
import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import com.pi.agendamento.dto.response.ErrorResponse;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;
import tools.jackson.databind.json.JsonMapper;


// regras de acesso por rota, jwt stateless e cors
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final JwtService jwtService;
    private final JsonMapper jsonMapper;

    public SecurityConfig(JwtService jwtService, JsonMapper jsonMapper) {
        this.jwtService = jwtService;
        this.jsonMapper = jsonMapper;
    }

    // define quem acessa cada rota e o formato de 401 e 403
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR, DispatcherType.FORWARD).permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/register", "/api/auth/login").permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/v3/api-docs", "/v3/api-docs/**",
                                "/swagger-ui.html", "/swagger-ui/**").permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/api/specialties", "/api/specialties/*",
                                "/api/health-plans", "/api/health-plans/*").permitAll()
                        .requestMatchers(
                                "/api/specialties", "/api/specialties/**",
                                "/api/health-plans", "/api/health-plans/**").hasRole("ADMIN")
                        // antes do GET publico abaixo, senao /api/doctors/* casaria com /me
                        .requestMatchers("/api/doctors/me", "/api/doctors/me/**").hasRole("DOCTOR")
                        .requestMatchers(HttpMethod.GET,
                                "/api/doctors", "/api/doctors/*", "/api/doctors/*/reviews").permitAll()
                        .requestMatchers(HttpMethod.POST,
                                "/api/appointments", "/api/appointments/*/review").hasRole("PATIENT")
                        .requestMatchers(HttpMethod.PATCH,
                                "/api/appointments/*/complete",
                                "/api/appointments/*/no-show",
                                "/api/appointments/*/notes").hasRole("DOCTOR")
                        .requestMatchers("/api/users/me/health").hasRole("PATIENT")
                        .requestMatchers(HttpMethod.GET, "/api/appointments/*/patient-health").hasRole("DOCTOR")
                        .requestMatchers(HttpMethod.POST, "/api/exams").hasRole("PATIENT")
                        .requestMatchers(HttpMethod.GET, "/api/exams/me").hasRole("PATIENT")
                        .requestMatchers(HttpMethod.DELETE, "/api/exams/*").hasRole("PATIENT")
                        .requestMatchers("/api/exams/*/shares/**").hasRole("PATIENT")
                        .requestMatchers(HttpMethod.GET, "/api/reviews/me").hasRole("PATIENT")
                        .requestMatchers(HttpMethod.DELETE, "/api/reviews/*").hasRole("ADMIN")
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .addFilterBefore(new JwtAuthenticationFilter(jwtService), UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, ex) ->
                                writeError(response, HttpStatus.UNAUTHORIZED, "Autenticacao necessaria"))
                        .accessDeniedHandler((request, response, ex) ->
                                writeError(response, HttpStatus.FORBIDDEN, "Acesso negado")))
                .build();
    }

    // hash de senha com bcrypt
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    // libera os clientes locais e expoe o header Location
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOriginPatterns(List.of(
                "http://localhost:*", "http://127.0.0.1:*", "https://localhost"));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setExposedHeaders(List.of("Location"));
        config.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    private void writeError(HttpServletResponse response, HttpStatus status, String message) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        jsonMapper.writeValue(response.getOutputStream(), ErrorResponse.of(status.value(), status.name(), message));
    }
}
