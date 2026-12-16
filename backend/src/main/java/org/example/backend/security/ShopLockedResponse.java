package org.example.backend.security;

import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

/**
 * The 403 a locked shop gets. A distinct code so the frontend can tell "this
 * shop is on hold" from an ordinary forbidden and show the hold screen.
 */
final class ShopLockedResponse {

    static final String CODE = "SHOP_LOCKED";

    private ShopLockedResponse() {
    }

    static void write(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write("{\"code\":\"" + CODE + "\",\"message\":\"This shop is on hold. Please contact FullShelf.\"}");
    }
}
