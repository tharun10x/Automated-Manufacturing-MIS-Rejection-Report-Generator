package com.sakthi.mis.security;

import com.sakthi.mis.domain.AppUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthenticationManager authManager;
    private final SecurityContextRepository contextRepository;
    private final LoginThrottle throttle;
    private final UserService userService;
    private final CurrentUser currentUser;

    public AuthController(AuthenticationManager authManager, SecurityContextRepository contextRepository,
                          LoginThrottle throttle, UserService userService, CurrentUser currentUser) {
        this.authManager = authManager;
        this.contextRepository = contextRepository;
        this.throttle = throttle;
        this.userService = userService;
        this.currentUser = currentUser;
    }

    public record LoginRequest(String username, String password) {}

    /** localPassword=false: the user signs in with Active Directory, so the password cannot be changed in MIS. */
    public record Me(String username, String displayName, Role role, boolean localPassword) {}

    private Me toMe(AppUser u) {
        return new Me(u.getUsername(), u.getDisplayName(), u.getRole(), userService.hasLocalPassword(u.getUsername()));
    }

    /** Public: tells the login page whether to ask for the company (AD) password or the MIS password. */
    public record Mode(String mode) {}

    @GetMapping("/mode")
    public Mode mode() {
        return new Mode(userService.authMode());
    }

    public record PasswordChange(String currentPassword, String newPassword) {}

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest req, HttpServletRequest request, HttpServletResponse response) {
        String username = UserService.normaliseUsername(req.username());
        if (throttle.isLocked(username)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(Map.of("error", "Too many failed attempts. Try again in a few minutes."));
        }
        Authentication auth;
        try {
            auth = authManager.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(username,
                    req.password() == null ? "" : req.password()));
        } catch (AuthenticationException e) {
            throttle.failed(username);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Invalid username or password"));
        }
        throttle.succeeded(username);

        // New session id on login (session fixation), then store the authenticated context in the session.
        if (request.getSession(false) != null) request.changeSessionId();
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(auth);
        SecurityContextHolder.setContext(context);
        contextRepository.saveContext(context, request, response);

        userService.recordLogin(username);
        return ResponseEntity.ok(toMe(userService.byUsername(username)));
    }

    @GetMapping("/me")
    public Me me() {
        return toMe(userService.byUsername(currentUser.username()));
    }

    @PostMapping("/password")
    public Map<String, String> changePassword(@RequestBody PasswordChange req) {
        userService.changeOwnPassword(currentUser.username(), req.currentPassword(), req.newPassword());
        return Map.of("status", "Password changed");
    }
}
