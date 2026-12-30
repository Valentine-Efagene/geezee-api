package com.geezee.api.config;

import com.geezee.api.auth.service.AuthService;
import com.geezee.api.web.ApiStatusException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** HTTP Basic (admin email + password) for browser access to {@code /docs}. */
@Component
class DocsBasicAuthFilter extends OncePerRequestFilter {
    private final AuthService auth;
    private final ApiRateLimits limits;

    DocsBasicAuthFilter(AuthService auth, ApiRateLimits limits) {
        this.auth = auth;
        this.limits = limits;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !DocsPaths.matches(request);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!hasAdmin()) {
            var header = request.getHeader("Authorization");
            if (header != null && header.regionMatches(true, 0, "Basic ", 0, 6)) {
                try {
                    limits.docs(request);
                } catch (ApiStatusException ex) {
                    response.setStatus(ex.status.value());
                    response.setContentType("text/plain;charset=UTF-8");
                    response.getWriter().write(ex.getMessage());
                    return;
                }
                Optional.ofNullable(decodeBasic(header.substring(6).trim()))
                        .flatMap(creds -> auth.authenticateAdminCredentials(creds.email(), creds.password()))
                        .ifPresent(session -> SecurityContextHolder.getContext().setAuthentication(
                                new UsernamePasswordAuthenticationToken(
                                        session,
                                        null,
                                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN")))));
            }
        }
        chain.doFilter(request, response);
    }

    private static boolean hasAdmin() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null
                && authentication.isAuthenticated()
                && authentication.getAuthorities().stream()
                        .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    private static Credentials decodeBasic(String encoded) {
        try {
            var decoded = new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8);
            int colon = decoded.indexOf(':');
            if (colon < 0) return null;
            return new Credentials(decoded.substring(0, colon), decoded.substring(colon + 1));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private record Credentials(String email, String password) {}
}