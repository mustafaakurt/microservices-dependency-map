package com.depmap.testbed.common.chaos;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Gelen HTTP isteklerine chaos uygular. Actuator ve admin uçları hariçtir: aksi halde %100 hatada
 * healthcheck düşer, konteyner yeniden başlar ve chaos'u geri almak için admin ucuna da ulaşılamaz.
 */
public class ChaosFilter extends OncePerRequestFilter {

    private final ChaosEngine engine;

    public ChaosFilter(ChaosEngine engine) {
        this.engine = engine;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return path.startsWith("/actuator") || path.startsWith("/admin");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            engine.apply();
        } catch (ChaosInjectedException e) {
            // 5xx durum kodu OTel agent'ın sunucu span'ini hata olarak işaretlemesi için yeterlidir.
            response.setStatus(HttpStatus.INTERNAL_SERVER_ERROR.value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding("UTF-8");
            response.getWriter().write("{\"status\":500,\"code\":\"CHAOS_INJECTED\",\"message\":\""
                    + e.getMessage() + "\"}");
            return;
        }
        chain.doFilter(request, response);
    }
}
