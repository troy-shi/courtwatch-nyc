package nyu.cs6103.courtwatch.config;

import java.io.IOException;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.account.AccountRepository;
import nyu.cs6103.courtwatch.account.LoginThrottle;
import nyu.cs6103.courtwatch.account.PepperedPasswordEncoder;

@Configuration
public class SecurityConfig {

    /** Everything the pages use comes from this site; synthetic test photos are drawn on a canvas (blob: URLs). */
    static final String CONTENT_SECURITY_POLICY = "default-src 'self'; script-src 'self' 'unsafe-inline'; "
            + "style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; connect-src 'self'; object-src 'none'; "
            + "base-uri 'self'; form-action 'self'; frame-ancestors 'none'";

    @Bean
    PasswordEncoder passwordEncoder(CourtWatchProperties properties) {
        return new PepperedPasswordEncoder(properties.passwordPepper());
    }

    @Bean
    UserDetailsService userDetailsService(AccountRepository accounts) {
        return username -> {
            // The principal is always the email, whichever of email or permit number was typed.
            Account account = accounts.findByLogin(username)
                    .orElseThrow(() -> new UsernameNotFoundException("Account not found"));
            return User.withUsername(account.email())
                    .password(account.passwordHash())
                    .roles(account.role().name())
                    .disabled(account.status() != Account.Status.ACTIVE)
                    .build();
        };
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, LoginThrottle throttle) throws Exception {
        http
                .addFilterBefore(loginThrottleFilter(throttle), UsernamePasswordAuthenticationFilter.class)
                // Cookie-based CSRF token for the JavaScript pages; they echo it in X-XSRF-TOKEN.
                .csrf(csrf -> csrf.spa())
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/", "/*.html", "/css/**", "/js/**", "/img/**", "/favicon.ico", "/error").permitAll()
                        .requestMatchers("/api/public/**", "/api/auth/register", "/api/auth/verification-code", "/api/auth/csrf", "/api/auth/me",
                                "/actuator/health").permitAll()
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .formLogin(login -> login
                        .loginPage("/login.html")
                        .loginProcessingUrl("/api/auth/login")
                        .usernameParameter("email")
                        .passwordParameter("password")
                        .successHandler((request, response, authentication) -> {
                            throttle.recordSuccess(request.getParameter("email"), request.getRemoteAddr());
                            response.setStatus(HttpStatus.OK.value());
                            response.setContentType("application/json");
                            response.getWriter().write("{\"authenticated\":true}");
                        })
                        .failureHandler((request, response, exception) -> {
                            throttle.recordFailure(request.getParameter("email"), request.getRemoteAddr());
                            response.setStatus(HttpStatus.UNAUTHORIZED.value());
                            response.setContentType("application/json");
                            response.getWriter().write(
                                    "{\"error\":\"BAD_CREDENTIALS\",\"message\":\"Email or password is incorrect.\"}");
                        })
                        .permitAll())
                .logout(logout -> logout
                        .logoutUrl("/api/auth/logout")
                        .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)))
                // API callers get a status code instead of a redirect to the login page.
                .exceptionHandling(exceptions -> exceptions.defaultAuthenticationEntryPointFor(
                        new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED),
                        request -> request.getRequestURI().startsWith(request.getContextPath() + "/api/")))
                // On top of Spring Security's defaults (nosniff, no framing, no caching of signed-in pages): pages load
                // scripts, styles, and images only from this site (inline page scripts are allowed), full addresses do
                // not leak to other sites, and only this site may ask for the camera and the location.
                .headers(headers -> headers
                        .contentSecurityPolicy(csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY))
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                        .permissionsPolicyHeader(permissions -> permissions.policy(
                                "camera=(self), geolocation=(self), microphone=(), payment=(), usb=()")));

        return http.build();
    }

    /** Answers 429 before checking the password when this email and address have failed too often. */
    private static OncePerRequestFilter loginThrottleFilter(LoginThrottle throttle) {
        return new OncePerRequestFilter() {
            @Override
            protected boolean shouldNotFilter(HttpServletRequest request) {
                return !("POST".equals(request.getMethod()) && request.getRequestURI().endsWith("/api/auth/login"));
            }

            @Override
            protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                    throws ServletException, IOException {
                long wait = throttle.secondsBlocked(request.getParameter("email"), request.getRemoteAddr());
                if (wait > 0) {
                    response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
                    response.setHeader("Retry-After", Long.toString(wait));
                    response.setContentType("application/json");
                    response.getWriter().write("{\"error\":\"TOO_MANY_ATTEMPTS\",\"message\":"
                            + "\"Too many failed sign-ins. Try again in " + Math.max(1, wait / 60) + " minutes.\"}");
                    return;
                }
                chain.doFilter(request, response);
            }
        };
    }
}
