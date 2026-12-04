package com.portfolio.stockflow.global;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

import java.nio.charset.StandardCharsets;

@Configuration
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        PasswordEncoder delegate = PasswordEncoderFactories.createDelegatingPasswordEncoder();

        return new PasswordEncoder() {
            @Override
            public String encode(CharSequence rawPassword) {
                if (rawPassword == null
                        || rawPassword.toString().getBytes(StandardCharsets.UTF_8).length > 72) {
                    throw new IllegalArgumentException("비밀번호는 UTF-8 기준 72바이트 이하여야 합니다.");
                }
                return delegate.encode(rawPassword);
            }

            @Override
            public boolean matches(CharSequence rawPassword, String encodedPassword) {
                // BCrypt comparison can otherwise ignore a suffix beyond its byte limit.
                if (rawPassword == null
                        || rawPassword.toString().getBytes(StandardCharsets.UTF_8).length > 72) {
                    return false;
                }
                return delegate.matches(rawPassword, encodedPassword);
            }

            @Override
            public boolean upgradeEncoding(String encodedPassword) {
                return delegate.upgradeEncoding(encodedPassword);
            }
        };
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/", "/index.html", "/signup.html", "/products.html", "/product.html", "/product-create.html", "/product-edit.html", "/dashboard.html",
                                "/assets/auth.css", "/assets/login.js", "/assets/signup.js",
                                "/assets/products.css", "/assets/products.js", "/assets/product.js", "/assets/stock-history.js", "/assets/product-create.js", "/assets/product-edit.js", "/assets/stock-change.js", "/assets/dashboard.js", "/assets/dashboard.css").permitAll()
                        .requestMatchers(HttpMethod.HEAD, "/", "/index.html", "/signup.html", "/products.html", "/product.html", "/product-create.html", "/product-edit.html", "/dashboard.html",
                                "/assets/auth.css", "/assets/login.js", "/assets/signup.js",
                                "/assets/products.css", "/assets/products.js", "/assets/product.js", "/assets/stock-history.js", "/assets/product-create.js", "/assets/product-edit.js", "/assets/stock-change.js", "/assets/dashboard.js", "/assets/dashboard.css").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/dashboard").hasAnyRole("USER", "ADMIN")
                        .requestMatchers(HttpMethod.HEAD, "/api/dashboard").hasAnyRole("USER", "ADMIN")
                        .requestMatchers("/api/dashboard").denyAll()
                        .requestMatchers(HttpMethod.GET, "/api/status", "/api/ready", "/api/auth/csrf").permitAll()
                        .requestMatchers(HttpMethod.HEAD, "/api/ready").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/signup").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/products", "/api/products/**")
                            .hasAnyRole("USER", "ADMIN")
                        .requestMatchers(HttpMethod.HEAD, "/api/products", "/api/products/**")
                            .hasAnyRole("USER", "ADMIN")
                        .requestMatchers("/api/products", "/api/products/**").hasRole("ADMIN")
                        .anyRequest().authenticated()
                )
                .requestCache(cache -> cache.disable())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED))
                )
                .formLogin(form -> form
                        .loginPage("/")
                        .loginProcessingUrl("/api/auth/login")
                        .usernameParameter("email")
                        .successHandler((request, response, authentication) ->
                                response.setStatus(HttpStatus.NO_CONTENT.value()))
                        .failureHandler((request, response, exception) ->
                                response.setStatus(HttpStatus.UNAUTHORIZED.value()))
                        .permitAll()
                )
                .logout(logout -> logout
                        .logoutUrl("/api/auth/logout")
                        .invalidateHttpSession(true)
                        .clearAuthentication(true)
                        .deleteCookies("JSESSIONID")
                        .logoutSuccessHandler((request, response, authentication) ->
                                response.setStatus(HttpStatus.NO_CONTENT.value()))
                )
                .httpBasic(Customizer.withDefaults())
                .build();
    }
}
