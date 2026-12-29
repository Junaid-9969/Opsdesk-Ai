package com.opsdesk.auth;

import com.opsdesk.auth.dto.ChangePasswordRequest;
import com.opsdesk.auth.dto.CurrentUserDto;
import com.opsdesk.auth.dto.LoginRequest;
import com.opsdesk.common.web.ApiPaths;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Authentication endpoints. Everything except {@code GET /csrf} and {@code POST /login} requires a session.
 *
 * <pre>
 *   GET  /api/v1/auth/csrf             204   sets the XSRF-TOKEN cookie; call once before the first POST
 *   POST /api/v1/auth/login            200   body {email, password} -> CurrentUser, sets the HttpOnly session cookie
 *   POST /api/v1/auth/logout           204
 *   GET  /api/v1/auth/me               200   CurrentUser
 *   POST /api/v1/auth/change-password  204   body {currentPassword, newPassword}
 * </pre>
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    /** The CSRF filter writes the XSRF-TOKEN cookie on this response; there is nothing else to return. */
    @GetMapping("/csrf")
    public ResponseEntity<Void> csrf() {
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @PostMapping("/login")
    public CurrentUserDto login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest,
                                HttpServletResponse httpResponse) {
        return authService.login(request, httpRequest, httpResponse);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        authService.logout(request);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public CurrentUserDto me() {
        return authService.me();
    }

    @PostMapping("/change-password")
    public ResponseEntity<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request,
                                               HttpServletRequest httpRequest) {
        authService.changePassword(request, httpRequest);
        return ResponseEntity.noContent().build();
    }
}
