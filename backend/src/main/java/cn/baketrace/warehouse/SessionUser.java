package cn.baketrace.warehouse;

import jakarta.servlet.http.HttpSession;

public record SessionUser(String username, String role, Long storeId, String displayName) {
    public static final String KEY = "baketrace.user";

    public static SessionUser require(HttpSession session) {
        if (session != null && session.getAttribute(KEY) instanceof SessionUser user) return user;
        throw ApiProblem.unauthorized();
    }
}
