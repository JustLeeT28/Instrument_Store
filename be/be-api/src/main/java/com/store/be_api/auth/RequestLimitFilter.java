package com.store.be_api.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpHeaders;
import org.springframework.web.filter.OncePerRequestFilter;

public final class RequestLimitFilter extends OncePerRequestFilter {
    private final RequestLimits limits;

    public RequestLimitFilter(RequestLimits limits) {
        this.limits = limits;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        String path = org.springframework.web.util.UrlPathHelper.defaultInstance.getPathWithinApplication(request);
        // Keep signed gateway callbacks independent of customer traffic.
        if (!("POST".equals(request.getMethod()) && "/payments/payos/webhook".equals(path))) {
            long wait = limits.request(request.getRemoteAddr(), path);
            if (wait > 0) {
                response.setStatus(429);
                response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(wait));
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"message\":\"Quá nhiều yêu cầu. Vui lòng thử lại sau " + wait + " giây.\"}");
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
