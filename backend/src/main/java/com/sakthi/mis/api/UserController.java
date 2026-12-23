package com.sakthi.mis.api;

import com.sakthi.mis.domain.AppUser;
import com.sakthi.mis.security.CurrentUser;
import com.sakthi.mis.security.Role;
import com.sakthi.mis.security.UserService;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** User administration (ADMIN only, enforced in SecurityConfig). Password hashes never leave the server. */
@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService users;
    private final CurrentUser currentUser;

    public UserController(UserService users, CurrentUser currentUser) {
        this.users = users;
        this.currentUser = currentUser;
    }

    /** localPassword=false means the user signs in with Active Directory, so MIS cannot set their password. */
    public record UserView(Long id, String username, String displayName, Role role, boolean active,
                           LocalDateTime createdAt, LocalDateTime lastLoginAt, boolean localPassword) {}

    private UserView view(AppUser u) {
        return new UserView(u.getId(), u.getUsername(), u.getDisplayName(), u.getRole(), u.isActive(),
                u.getCreatedAt(), u.getLastLoginAt(), users.hasLocalPassword(u.getUsername()));
    }

    public record CreateUser(String username, String displayName, Role role, String password) {}
    public record UpdateUser(String displayName, Role role, Boolean active) {}
    public record PasswordReset(String password) {}

    @GetMapping
    public List<UserView> list() {
        return users.list().stream().map(this::view).toList();
    }

    @PostMapping
    public UserView create(@RequestBody CreateUser req) {
        return view(users.create(req.username(), req.displayName(), req.role(), req.password()));
    }

    @PutMapping("/{id}")
    public UserView update(@PathVariable Long id, @RequestBody UpdateUser req) {
        return view(users.update(id, req.displayName(), req.role(), req.active(), currentUser.username()));
    }

    @PostMapping("/{id}/password")
    public Map<String, String> resetPassword(@PathVariable Long id, @RequestBody PasswordReset req) {
        users.resetPassword(id, req.password());
        return Map.of("status", "Password reset");
    }
}
