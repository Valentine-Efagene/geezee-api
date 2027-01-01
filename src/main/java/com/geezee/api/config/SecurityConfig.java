package com.geezee.api.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.geezee.api.auth.domain.SessionUser;
import com.geezee.api.auth.service.TokenService;
import com.geezee.api.users.domain.UserRole;
import com.geezee.api.web.ErrorResponse;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration(proxyBeanMethods = false)
public class SecurityConfig {
    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, TokenService tokens, ObjectMapper json, GeezeeProperties config,
                                    DocsBasicAuthFilter docsBasicAuth) throws Exception {
        var bearerAuth = new OncePerRequestFilter() {
            @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                                      FilterChain chain) throws IOException, ServletException {
                var header = request.getHeader("Authorization");
                if (header != null && !header.regionMatches(true, 0, "Basic ", 0, 6)) {
                    tokens.authenticate(header).ifPresent(session -> {
                        var access = session.role() == UserRole.ADMIN
                                && (session.secondFactor() || !config.auth().requireAdminSecondFactor())
                                ? List.of(new SimpleGrantedAuthority("ROLE_ADMIN")) : List.<SimpleGrantedAuthority>of();
                        SecurityContextHolder.getContext().setAuthentication(
                                new UsernamePasswordAuthenticationToken(session, null, access));
                    });
                }
                chain.doFilter(request, response);
            }
        };
        return http.csrf(csrf -> csrf.disable()).cors(Customizer.withDefaults())
                .requestCache(c -> c.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(e -> e.authenticationEntryPoint((req,res,ex) -> {
                    if (DocsPaths.matches(req)) {
                        res.setHeader("WWW-Authenticate", "Basic realm=\"Geezee API docs\"");
                        if (DocsPaths.prefersHtml(req)) {
                            res.setStatus(HttpStatus.UNAUTHORIZED.value());
                            res.setCharacterEncoding("UTF-8");
                            res.setContentType("text/plain;charset=UTF-8");
                            res.getWriter().write("Admin sign-in required.");
                            return;
                        }
                        error(json, res, HttpStatus.UNAUTHORIZED, "Unauthorized");
                        return;
                    }
                    res.setHeader("WWW-Authenticate", "Bearer realm=\"geezee\"");
                    error(json, res, HttpStatus.UNAUTHORIZED, "Unauthorized");
                }).accessDeniedHandler((req,res,ex) -> {
                    var user = SecurityContextHolder.getContext().getAuthentication();
                    if (user != null && user.getPrincipal() instanceof SessionUser session && session.role() == UserRole.ADMIN)
                        error(json, res, new ErrorResponse(HttpStatus.FORBIDDEN.value(),
                                "Turn on two-step sign-in to use the dashboard", "SECOND_FACTOR_REQUIRED", null));
                    else error(json, res, HttpStatus.FORBIDDEN, "Forbidden");
                }))
                .addFilterBefore(bearerAuth, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(docsBasicAuth, UsernamePasswordAuthenticationFilter.class)
                .authorizeHttpRequests(a -> a
                        .dispatcherTypeMatchers(jakarta.servlet.DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/home", "/collections", "/products", "/products/*", "/products/*/reviews", "/catalog/filters",
                                "/settings/checkout", "/settings/store", "/geo/*/states", "/geo/*/*/cities",
                                "/health/live", "/health/ready", "/orders/by-reference/*", "/rider/handoff/*").permitAll()
                        // Claude signs in and reads here with its own tokens, which nothing else accepts.
                        .requestMatchers("/mcp", "/.well-known/oauth-protected-resource", "/.well-known/oauth-protected-resource/mcp",
                                "/.well-known/oauth-authorization-server", "/connectors/claude/oauth/*").permitAll()
                        .requestMatchers("/docs", "/docs/**", "/swagger-ui", "/swagger-ui/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/auth/sign-up", "/auth/token", "/auth/token/second-factor", "/auth/google", "/auth/token/refresh",
                                "/auth/token/revoke", "/auth/confirm-email", "/auth/resend-confirmation",
                                "/auth/forgot-password", "/auth/reset-password", "/checkout", "/checkout/quote", "/orders/*/payment", "/orders/*/cancel", "/orders/*/receipt", "/orders/*/reviews", "/orders/*/reviews/*", "/orders/view", "/orders/track",
                                "/rider/handoff/*/confirm", "/webhooks/paystack").permitAll()
                        .requestMatchers("/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .build();
    }

    @Bean OpenAPI geezeeOpenApi() {
        return new OpenAPI().info(new Info().title("Geezee API").version("0.1.0"))
                .components(new Components().addSecuritySchemes("access-token",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")));
    }

    @Bean OpenApiCustomizer authenticatedRoutes() {
        return api -> api.getPaths().forEach((path,item) -> {
            if (path.startsWith("/admin/") || List.of("/me","/auth/change-password","/orders/mine","/checkout").contains(path) || path.startsWith("/wishlist") || path.startsWith("/me/"))
                item.readOperations().forEach(operation -> {
                    if (path.equals("/checkout")) operation.addSecurityItem(new SecurityRequirement());
                    operation.addSecurityItem(new SecurityRequirement().addList("access-token"));
                });
        });
    }

    private static void error(ObjectMapper json, HttpServletResponse response, HttpStatus status, String message)
            throws IOException {
        error(json, response, new ErrorResponse(status.value(), message));
    }

    private static void error(ObjectMapper json, HttpServletResponse response, ErrorResponse body) throws IOException {
        response.setStatus(body.statusCode());
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/json");
        response.getWriter().write(json.writeValueAsString(body));
    }
}
