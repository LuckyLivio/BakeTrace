package cn.baketrace.warehouse;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
class ApiAccess implements WebMvcConfigurer, HandlerInterceptor {
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String route = request.getMethod() + " " + request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        response.setHeader("Cache-Control", "no-store");
        if (request.getMethod().equals("POST") && "cross-site".equals(request.getHeader("Sec-Fetch-Site"))) {
            throw ApiProblem.forbidden("ACCESS_DENIED", "请从本机工作台提交");
        }
        if (route.equals("POST /api/auth/login")) return true;
        var user = SessionUser.require(request.getSession(false));
        boolean quality = "QUALITY".equals(user.role());
        boolean warehouse = "WAREHOUSE".equals(user.role());
        boolean store = "STORE".equals(user.role());
        boolean allowed = switch (route) {
            case "GET /api/auth/me", "POST /api/auth/logout" -> true;
            case "POST /api/receipts", "POST /api/productions", "POST /api/shipments" -> warehouse;
            case "GET /api/items", "GET /api/lots", "GET /api/output-items", "GET /api/stores",
                 "GET /api/documents/{type}/{no}", "GET /api/recalls", "GET /api/recalls/{number}" -> warehouse || quality;
            case "GET /api/complaints" -> store || quality;
            case "POST /api/complaints", "GET /api/complaints/matches",
                 "GET /api/tasks", "GET /api/tasks/{id}", "POST /api/tasks/{id}/receipt" -> store;
            case "POST /api/investigations/compare/preview", "GET /api/investigations", "POST /api/investigations", "GET /api/investigations/{id}",
                 "GET /api/investigations/compare", "POST /api/investigations/{id}/preview", "POST /api/recalls" -> quality;
            default -> false;
        };
        if (!allowed) throw ApiProblem.forbidden("ACCESS_DENIED", "当前账号没有此操作权限");
        return true;
    }
}
