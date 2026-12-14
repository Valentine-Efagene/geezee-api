package com.geezee.api.payments.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration(proxyBeanMethods = false)
class PaystackRawBodyFilter extends OncePerRequestFilter {
    static final String ATTRIBUTE = "geezee.paystack.rawBody";
    private static final int MAX_BYTES = 1024 * 1024;

    @Bean FilterRegistrationBean<PaystackRawBodyFilter> paystackBodyRegistration() {
        var bean = new FilterRegistrationBean<>(this);
        bean.addUrlPatterns("/webhooks/paystack","/webhooks/paystack/");
        bean.setOrder(0);
        return bean;
    }

    @Override protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"POST".equals(request.getMethod());
    }
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                              FilterChain chain) throws IOException, ServletException {
        byte[] raw = request.getInputStream().readNBytes(MAX_BYTES + 1);
        if (raw.length > MAX_BYTES) { response.sendError(413); return; }
        request.setAttribute(ATTRIBUTE,raw);
        chain.doFilter(request,response);
    }
}
