package cn.baketrace.warehouse;

import java.util.Map;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
class LoginController {
    private final AccountService accounts;
    LoginController(AccountService accounts) { this.accounts = accounts; }

    record Credentials(String username, String password) {}

    @PostMapping("/login")
    ResponseEntity<?> login(@RequestBody Credentials input, HttpServletRequest request) {
        var user = accounts.authenticate(input.username(), input.password());
        if (user == null) return ResponseEntity.status(401).body(Map.of("code","INVALID_LOGIN","message","账号或密码错误"));
        var old = request.getSession(false);
        if (old != null) old.invalidate();
        request.getSession(true).setAttribute(SessionUser.KEY, user);
        return ResponseEntity.ok(user);
    }

    @GetMapping("/me")
    SessionUser me(HttpServletRequest request) { return SessionUser.require(request.getSession(false)); }

    @PostMapping("/logout")
    Map<String, Boolean> logout(HttpServletRequest request) {
        request.getSession(false).invalidate();
        return Map.of("ok", true);
    }
}
