package edu.campus.venue;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Locale;
import java.util.Map;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.session.HttpSessionEventPublisher;

@Configuration
public class SecurityConfig {
    @Bean PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }
    @Bean UserDetailsService userDetailsService(UserRepository users) {
        return username -> {
            String normalized = username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
            return users.findByUsername(normalized).map(u -> User.withUsername(u.username)
                    .password(u.passwordHash).roles(u.role).build()).orElseThrow(() -> new UsernameNotFoundException("用户不存在"));
        };
    }
    @Bean SessionRegistry sessionRegistry() { return new SessionRegistryImpl(); }
    @Bean HttpSessionEventPublisher sessionEvents() { return new HttpSessionEventPublisher(); }
    @Bean SecurityFilterChain security(HttpSecurity http, ObjectMapper mapper, UserRepository users,
                                      SessionRegistry sessions) throws Exception {
        http.csrf(c -> c.csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()));
        http.sessionManagement(session -> session.maximumSessions(-1).sessionRegistry(sessions)
                .expiredSessionStrategy(event -> {
                    var response = event.getResponse();
                    response.setStatus(HttpStatus.UNAUTHORIZED.value());
                    response.setContentType("application/json;charset=UTF-8");
                    mapper.writeValue(response.getWriter(), Map.of("message", "会话已失效，请重新登录"));
                }));
        http.authorizeHttpRequests(a -> a.requestMatchers("/auth/login", "/auth/csrf", "/auth/register", "/auth/password-reset-request", "/auth/recovery/**").permitAll()
                .requestMatchers("/api/admin/**").access((authentication, context) -> {
                    var principal = authentication.get();
                    boolean allowed = principal != null && principal.isAuthenticated()
                            && principal.getPrincipal() instanceof UserDetails
                            && users.findByUsername(principal.getName()).filter(user -> user.role.equals("ADMIN")).isPresent();
                    return new AuthorizationDecision(allowed);
                })
                .requestMatchers("/api/**", "/auth/me").authenticated().anyRequest().permitAll());
        http.formLogin(f -> f.loginProcessingUrl("/auth/login")
                .successHandler((req, res, auth) -> { res.setContentType("application/json;charset=UTF-8"); mapper.writeValue(res.getWriter(), Map.of("message", "登录成功")); })
                .failureHandler((req, res, e) -> { res.setStatus(401); res.setContentType("application/json;charset=UTF-8"); mapper.writeValue(res.getWriter(), Map.of("message", "账号或密码不正确")); }));
        http.logout(l -> l.logoutUrl("/auth/logout").invalidateHttpSession(true).deleteCookies("JSESSIONID")
                .logoutSuccessHandler((req, res, auth) -> res.setStatus(204)));
        http.exceptionHandling(e -> e.authenticationEntryPoint((req, res, ex) -> {
            res.setStatus(HttpStatus.UNAUTHORIZED.value()); res.setContentType("application/json;charset=UTF-8"); mapper.writeValue(res.getWriter(), Map.of("message", "请先登录"));
        }).accessDeniedHandler((req, res, ex) -> {
            res.setStatus(403); res.setContentType("application/json;charset=UTF-8"); mapper.writeValue(res.getWriter(), Map.of("message", "无操作权限或会话已过期，请刷新后重试"));
        }));
        return http.build();
    }
}
