package dev.ippre.api;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
class Correlation extends OncePerRequestFilter {
    private static final Logger LOG = LoggerFactory.getLogger(Correlation.class);
    static final String HEADER = "X-Correlation-ID";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        var correlation = UUID.randomUUID();
        request.setAttribute(HEADER, correlation);
        response.setHeader(HEADER, correlation.toString());
        response.setHeader("Cache-Control", "no-store");
        try {
            chain.doFilter(request, response);
        } finally {
            LOG.info("correlation={} status={}", correlation, response.getStatus());
        }
    }
}
