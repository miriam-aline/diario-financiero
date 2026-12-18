package com.diariofinanciero.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http)
            throws Exception {

        http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/login", "/register", "/error", "/css/**").permitAll()
                        .requestMatchers(
                                "/respaldo/**",
                                "/v3/api-docs/**",
                                "/swagger-ui.html",
                                "/swagger-ui/**"
                        ).hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET,
                                "/movimientos/nuevo",
                                "/movimientos/*/editar"
                        ).hasAnyRole("ADMIN", "USER")
                        .requestMatchers(HttpMethod.GET,
                                "/",
                                "/movimientos",
                                "/diario",
                                "/plan",
                                "/presupuestos",
                                "/tarjetas",
                                "/recurrentes",
                                "/graficas",
                                "/api/graficas",
                                "/importacion",
                                "/importacion/revision",
                                "/importacion/ejemplo.csv",
                                "/exportar/movimientos.csv"
                        ).hasAnyRole("ADMIN", "USER", "AUDITOR")
                        .requestMatchers(HttpMethod.POST,
                                "/movimientos/**",
                                "/diario/**",
                                "/plan/**",
                                "/presupuestos/**",
                                "/tarjetas/**",
                                "/recurrentes/**",
                                "/importacion/**"
                        ).hasAnyRole("ADMIN", "USER")
                        .anyRequest().authenticated())
                .formLogin(form -> form
                        .loginPage("/login")
                        .loginProcessingUrl("/login")
                        .usernameParameter("email")
                        .passwordParameter("password")
                        .defaultSuccessUrl("/", true)
                        .permitAll())
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .logoutSuccessUrl("/login?logout")
                        .permitAll());

        return http.build();
    }
}
