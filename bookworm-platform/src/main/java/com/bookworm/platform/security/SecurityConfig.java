package com.bookworm.platform.security;

import com.bookworm.contracts.port.IdentityPorts.CallerResolverPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Stateless JWT security for the API. Members authenticate with {@code Authorization: Bearer <jwt>}, guests with
 * {@code X-Guest-Token}; see {@link JwtFilter}. The URL rules are in {@link AuthorizationRules}.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain apiSecurityFilterChain(HttpSecurity http, CallerResolverPort resolver,
                                               ApiAuthenticationEntryPoint entryPoint,
                                               ApiAccessDeniedHandler accessDeniedHandler) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .addFilterBefore(new JwtFilter(resolver), UsernamePasswordAuthenticationFilter.class)
                .authorizeHttpRequests(AuthorizationRules::apply)
                .build();
    }

    /**
     * Passwords are checked by {@code AuthenticationService}, not by Spring Security. Declaring this bean stops Spring
     * Boot from creating its default user with a generated password.
     */
    @Bean
    AuthenticationManager authenticationManager() {
        return authentication -> {
            throw new AuthenticationServiceException("Credentials are verified by AuthenticationService");
        };
    }
}
