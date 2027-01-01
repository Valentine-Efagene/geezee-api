package com.geezee.api.config;

import com.geezee.api.web.ApiStatusException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.text.Normalizer;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

@Component
public class ApiRateLimits implements HandlerInterceptor {
    private static final String TRACK = "/orders/track";
    private record Window(long expires, int count) {}
    private final ConcurrentHashMap<String,Window> windows = new ConcurrentHashMap<>();
    private final AtomicLong lastSweep = new AtomicLong();

    @Override public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod) || "OPTIONS".equals(request.getMethod())) return true;
        var path = String.valueOf(request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE));
        if (path.startsWith("/health/") || path.startsWith("/docs") || path.equals("/webhooks/paystack")) return true;
        // Claude calls for everyone from a few shared addresses, so each connection has its own limit instead.
        if (path.equals("/mcp")) return true;
        int max = 100;
        long seconds = 60;
        if (path.equals("/orders/by-reference/{reference}")) max = 30;
        if (path.equals("/me/export")) { max = 10; seconds = 3600; }
        if ("POST".equals(request.getMethod())) {
            switch (path) {
                case "/auth/sign-up" -> { max = 10; seconds = 3600; }
                case "/auth/token", "/auth/token/second-factor", "/auth/google" -> { max = 30; seconds = 900; }
                case "/checkout" -> max = 20;
                case "/orders/{id}/payment" -> max = 30;
                case "/orders/{id}/cancel", "/orders/{id}/receipt", "/orders/{id}/reviews", "/orders/{id}/reviews/photo-url" -> { max = 20; seconds = 900; }
                case "/rider/handoff/{token}/confirm" -> { max = 20; seconds = 900; }
                default -> { }
            }
        }
        take("request|" + request.getMethod() + "|" + path + "|" + request.getRemoteAddr(),max,seconds);
        if (path.equals(TRACK)) take(failedTracking(request),20,900);
        return true;
    }

    /** An open tracking page asks again every half minute, so only wrong guesses count towards its limit. */
    @Override public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        if (TRACK.equals(request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE)) && response.getStatus() < 400)
            windows.computeIfPresent(failedTracking(request),(k,w) -> new Window(w.expires(),w.count()-1));
    }

    private static String failedTracking(HttpServletRequest request) { return "failed|" + TRACK + "|" + request.getRemoteAddr(); }

    public void account(HttpServletRequest request, String email) {
        var normalized = Normalizer.normalize(email.trim(),Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
        take("account|" + request.getRequestURI() + "|" + request.getRemoteAddr() + "|" + normalized,5,900);
    }

    public void claude(String connectionId) { take("claude|" + connectionId,120,60); }

    /** The docs take an admin's password too, so guesses there are limited as well. */
    void docs(HttpServletRequest request) { take("docs|" + request.getRemoteAddr(),30,900); }

    private void take(String key, int limit, long seconds) {
        long now = System.currentTimeMillis();
        long previous = lastSweep.get();
        if (now - previous > 60_000 && lastSweep.compareAndSet(previous,now))
            windows.entrySet().removeIf(entry -> entry.getValue().expires() <= now);
        var bucket = windows.compute(key,(k,w) -> w == null || w.expires() <= now
                ? new Window(now + seconds * 1000,1)
                : w.count() > limit ? w : new Window(w.expires(),w.count()+1));
        if (bucket.count() > limit) {
            throw new ApiStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many attempts. Wait a few minutes and try again.");
        }
    }
}
