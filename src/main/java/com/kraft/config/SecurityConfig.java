package com.kraft.config;

import com.kraft.config.auth.LoginSuccessHandler;
import com.kraft.config.logging.UserIdLogFilter;
import com.kraft.config.ratelimit.RateLimitFilter;
import com.kraft.config.ratelimit.RateLimitProperties;
import com.kraft.web.error.SecurityErrorHandler;
import jakarta.servlet.DispatcherType;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.csrf.CsrfFilter;

@Configuration
@ConditionalOnWebApplication
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, SecurityErrorHandler errorHandler,
                                            LoginSuccessHandler loginSuccessHandler,
                                            RateLimitProperties rateLimits) throws Exception {
        http
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/", "/posts/*", "/css/**", "/js/**", "/images/**",
                                "/favicon.ico").permitAll()
                        // POST /login은 폼 로그인 필터가 먼저 처리한다.
                        .requestMatchers(HttpMethod.GET, "/login", "/signup").anonymous()
                        .requestMatchers(HttpMethod.POST, "/signup", "/api/v1/signup/*").anonymous()
                        .requestMatchers(HttpMethod.GET, "/admin/posts/new", "/admin/posts/*/edit").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/posts").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/posts/*").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/posts/*").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/posts/*/comments").hasAnyRole("ADMIN", "GUEST")
                        // 본인 댓글인지는 서비스에서 확인한다.
                        .requestMatchers(HttpMethod.PUT, "/api/v1/posts/*/comments/*").hasAnyRole("ADMIN", "GUEST")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/posts/*/comments/*").hasAnyRole("ADMIN", "GUEST")
                        .anyRequest().denyAll())
                .formLogin(form -> form
                        .loginPage("/login")
                        .usernameParameter("email")
                        .successHandler(loginSuccessHandler)
                        .failureUrl("/login?error")
                        .permitAll())
                .logout(logout -> logout.logoutSuccessUrl("/"))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(errorHandler)
                        .accessDeniedHandler(errorHandler))
                .addFilterAfter(new UserIdLogFilter(), SecurityContextHolderFilter.class)
                .addFilterBefore(new RateLimitFilter(rateLimits), CsrfFilter.class);
        return http.build();
    }
}
