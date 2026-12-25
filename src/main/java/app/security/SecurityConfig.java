package app.security;

import app.repository.AccountRepository;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;

import java.io.IOException;
import java.util.Locale;

@Configuration
public class SecurityConfig {

    @Bean
    PasswordEncoder passwordEncoder() {
        return Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8();
    }

    @Bean
    ApplicationRunner initializeAdmin(AccountRepository accounts, PasswordEncoder encoder,
                                      @Value("${ADMIN_PASSWORD:}") String password) {
        return args -> {
            if (password.isEmpty()) {
                return;
            }
            if (password.isBlank() || password.length() < 8 || password.length() > 128) {
                throw new IllegalArgumentException("ADMIN_PASSWORD должен содержать от 8 до 128 символов");
            }
            accounts.initializeAdmin(encoder.encode(password));
        };
    }

    @Bean
    UserDetailsService users(AccountRepository accounts) {
        return username -> accounts.findById(username.toLowerCase(Locale.ROOT))
                .filter(account -> account.isEnabled())
                .map(account -> User.withUsername(account.getUsername())
                        .password(account.getPasswordHash())
                        .roles(account.getRole().name())
                        .build())
                .orElseThrow(() -> new UsernameNotFoundException("Неверный логин или пароль"));
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http) throws Exception {
        AuthenticationEntryPoint unauthorized = (request, response, exception) -> {
            response.setHeader("WWW-Authenticate", "Basic realm=\"vehicle-rental\", charset=\"UTF-8\"");
            error(response, 401, "Требуется авторизация");
        };

        return http
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(cache -> cache.disable())
                .logout(logout -> logout.disable())
                // curl не отправляет браузерные заголовки. Для браузера оставляем защиту CSRF.
                .csrf(csrf -> csrf.ignoringRequestMatchers(request ->
                        request.getHeader("Origin") == null
                                && request.getHeader("Sec-Fetch-Site") == null
                                && request.getHeader("Referer") == null))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/ping").permitAll()
                        .requestMatchers(HttpMethod.POST, "/register").permitAll()
                        .requestMatchers("/admin/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/vehicles").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/vehicles/*").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/vehicles/*").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .httpBasic(basic -> basic.authenticationEntryPoint(unauthorized))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(unauthorized)
                        .accessDeniedHandler((request, response, exception) ->
                                error(response, 403, "Недостаточно прав")))
                .build();
    }

    private void error(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"error\":\"" + message + "\"}");
    }
}
