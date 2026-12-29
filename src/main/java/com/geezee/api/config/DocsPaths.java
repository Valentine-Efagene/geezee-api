package com.geezee.api.config;

import jakarta.servlet.http.HttpServletRequest;

final class DocsPaths {
    private DocsPaths() {}

    static boolean matches(String path) {
        return "/docs".equals(path) || path.startsWith("/docs/") || path.startsWith("/swagger-ui");
    }

    static boolean matches(HttpServletRequest request) {
        return matches(request.getRequestURI());
    }

    static boolean prefersHtml(HttpServletRequest request) {
        String accept = request.getHeader("Accept");
        return accept != null && accept.contains("text/html");
    }
}