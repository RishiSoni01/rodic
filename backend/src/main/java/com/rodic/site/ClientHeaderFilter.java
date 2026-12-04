package com.rodic.site;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.Set;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * A non-simple header prevents cross-origin browser forms using cached Basic credentials. No CORS
 * mutation access is granted.
 */
final class ClientHeaderFilter extends OncePerRequestFilter {
  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    if (request.getRequestURI().startsWith("/api/")
        && !Set.of("GET", "HEAD", "OPTIONS").contains(request.getMethod())
        && request.getHeader("X-Rodic-Client") == null) {
      response.setStatus(403);
      response.setContentType("application/problem+json");
      response.getWriter().write("{\"status\":403,\"detail\":\"X-Rodic-Client header required\"}");
      return;
    }
    chain.doFilter(request, response);
  }
}
