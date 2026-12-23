package com.sakthi.mis.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sakthi.mis.repo.AppUserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Map;

import static org.springframework.security.web.util.matcher.AntPathRequestMatcher.antMatcher;

/**
 * Role-based access to the API. The React app logs in with a JSON call to /api/auth/login, which starts a
 * server-side session (HttpOnly JSESSIONID cookie). State-changing calls must echo the XSRF-TOKEN cookie in
 * the X-XSRF-TOKEN header. Anything not listed below is denied.
 */
@Configuration
public class SecurityConfig {

    private static final String VIEWER = Role.VIEWER.name(), OFFICER = Role.OFFICER.name(),
            APPROVER = Role.APPROVER.name(), ADMIN = Role.ADMIN.name();
    /** Only registered when spring.h2.console.enabled=true (dev profile). */
    private static final RequestMatcher H2_CONSOLE = antMatcher("/h2-console/**");

    @Bean
    SecurityFilterChain api(HttpSecurity http, ObjectMapper json) throws Exception {
        CsrfTokenRequestAttributeHandler csrfHandler = new CsrfTokenRequestAttributeHandler();
        csrfHandler.setCsrfRequestAttributeName(null); // resolve the token on every request so the cookie is always set

        http
            .authorizeHttpRequests(a -> a
                // public
                .requestMatchers(antMatcher(HttpMethod.POST, "/api/auth/login")).permitAll()
                .requestMatchers(antMatcher("/actuator/health"), antMatcher("/error")).permitAll()
                // signed-in users
                .requestMatchers(antMatcher("/api/auth/**")).authenticated()
                // administration
                .requestMatchers(antMatcher("/api/users/**"), antMatcher("/api/schedule/**")).hasRole(ADMIN)
                .requestMatchers(H2_CONSOLE).hasRole(ADMIN)
                // approval
                .requestMatchers(antMatcher(HttpMethod.PUT, "/api/reports/runs/*/sign-off")).hasRole(APPROVER)
                // data entry and generation
                .requestMatchers(antMatcher(HttpMethod.POST, "/api/imports/*")).hasRole(OFFICER)
                .requestMatchers(antMatcher(HttpMethod.POST, "/api/reports/*/generate")).hasRole(OFFICER)
                // read-only screens
                .requestMatchers(antMatcher(HttpMethod.GET, "/api/**")).hasRole(VIEWER)
                .anyRequest().denyAll())
            .csrf(c -> c
                .csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                .csrfTokenRequestHandler(csrfHandler)
                .ignoringRequestMatchers(H2_CONSOLE))
            .addFilterAfter(new CsrfCookieFilter(), CsrfFilter.class)
            .headers(h -> h.frameOptions(f -> f.sameOrigin())) // H2 console (dev profile only) uses frames
            .cors(Customizer.withDefaults())
            .securityContext(s -> s.securityContextRepository(securityContextRepository()))
            .sessionManagement(s -> s.sessionFixation(f -> f.changeSessionId()))
            .formLogin(f -> f.disable())
            .httpBasic(b -> b.disable())
            .logout(l -> l.logoutUrl("/api/auth/logout")
                .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.OK))
                .deleteCookies("JSESSIONID"))
            .exceptionHandling(e -> e
                .authenticationEntryPoint((req, res, ex) -> writeError(json, res, 401, "Please sign in."))
                .accessDeniedHandler((req, res, ex) -> writeError(json, res, 403,
                        req.getUserPrincipal() == null ? "Your session has expired. Please sign in again."
                                : "Your role does not allow this action.")));
        return http.build();
    }

    @Bean
    SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder(); // bcrypt, with a {bcrypt} prefix
    }

    @Bean
    UserDetailsService userDetailsService(AppUserRepository users) {
        return username -> users.findByUsername(username == null ? "" : username.trim().toLowerCase())
                .map(u -> User.withUsername(u.getUsername())
                        .password(u.getPasswordHash())
                        .authorities(u.getRole().authorities().toArray(String[]::new))
                        .disabled(!u.isActive())
                        .build())
                .orElseThrow(() -> new UsernameNotFoundException("unknown user"));
    }

    @Bean
    AuthenticationManager authenticationManager(UserDetailsService uds, PasswordEncoder encoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
        provider.setPasswordEncoder(encoder);
        provider.setUserDetailsService(uds);
        return new ProviderManager(provider);
    }

    private static void writeError(ObjectMapper json, HttpServletResponse res, int status, String message) throws IOException {
        res.setStatus(status);
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        json.writeValue(res.getOutputStream(), Map.of("error", message));
    }

    /** Touches the deferred CSRF token so the XSRF-TOKEN cookie is written on every response, including the first. */
    static final class CsrfCookieFilter extends OncePerRequestFilter {
        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            CsrfToken token = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
            if (token != null) token.getToken();
            chain.doFilter(request, response);
        }
    }
}
