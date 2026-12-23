package com.sakthi.mis.security;

import com.sakthi.mis.config.MisProperties;
import com.sakthi.mis.domain.AppUser;
import com.sakthi.mis.repo.AppUserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** User accounts: create, update, password changes, and the rules that keep at least one admin able to sign in. */
@Service
public class UserService {

    private static final Pattern USERNAME = Pattern.compile("[a-z0-9._-]{3,40}");
    static final int MIN_PASSWORD = 8;

    private final AppUserRepository users;
    private final PasswordEncoder encoder;
    private final MisProperties.Security security;

    public UserService(AppUserRepository users, PasswordEncoder encoder, MisProperties props) {
        this.users = users;
        this.encoder = encoder;
        this.security = props.security();
    }

    /** False for Active Directory users in AD mode: their password lives in AD, not in MIS. */
    public boolean hasLocalPassword(String username) {
        return security.hasLocalPassword(username);
    }

    public String authMode() {
        return security.adMode() ? "ad" : "local";
    }

    private void requireLocalPassword(String username) {
        if (!hasLocalPassword(username))
            throw new IllegalArgumentException("The password for " + username + " is managed in Active Directory");
    }

    public List<AppUser> list() {
        return users.findAllByOrderByUsername();
    }

    public AppUser byUsername(String username) {
        return users.findByUsername(username).orElseThrow(() -> new IllegalArgumentException("User " + username + " not found"));
    }

    @Transactional
    public AppUser create(String username, String displayName, Role role, String password) {
        String name = normaliseUsername(username);
        if (!USERNAME.matcher(name).matches())
            throw new IllegalArgumentException("Username must be 3-40 characters: lower-case letters, digits, '.', '_' or '-'");
        if (users.existsByUsername(name)) throw new IllegalArgumentException("Username " + name + " already exists");
        AppUser u = new AppUser();
        u.setUsername(name);
        u.setDisplayName(requireDisplayName(displayName));
        u.setRole(requireRole(role));
        // AD users get an unguessable placeholder hash; it is never checked because AD verifies their password.
        u.setPasswordHash(hasLocalPassword(name) ? encode(password) : encoder.encode(randomSecret()));
        u.setCreatedAt(LocalDateTime.now());
        return users.save(u);
    }

    @Transactional
    public AppUser update(Long id, String displayName, Role role, Boolean active, String actingUsername) {
        AppUser u = get(id);
        boolean self = u.getUsername().equals(actingUsername);
        if (displayName != null) u.setDisplayName(requireDisplayName(displayName));
        if (role != null && role != u.getRole()) {
            if (self) throw new IllegalArgumentException("You cannot change your own role");
            guardLastAdmin(u);
            u.setRole(role);
        }
        if (active != null && active != u.isActive()) {
            if (self && !active) throw new IllegalArgumentException("You cannot disable your own account");
            if (!active) guardLastAdmin(u);
            u.setActive(active);
        }
        return users.save(u);
    }

    @Transactional
    public void resetPassword(Long id, String password) {
        AppUser u = get(id);
        requireLocalPassword(u.getUsername());
        u.setPasswordHash(encode(password));
        users.save(u);
    }

    @Transactional
    public void changeOwnPassword(String username, String current, String next) {
        requireLocalPassword(username);
        AppUser u = byUsername(username);
        if (current == null || !encoder.matches(current, u.getPasswordHash()))
            throw new IllegalArgumentException("Current password is incorrect");
        if (next != null && next.equals(current))
            throw new IllegalArgumentException("New password must be different from the current one");
        u.setPasswordHash(encode(next));
        users.save(u);
    }

    @Transactional
    public void recordLogin(String username) {
        users.findByUsername(username).ifPresent(u -> { u.setLastLoginAt(LocalDateTime.now()); users.save(u); });
    }

    private static String randomSecret() {
        byte[] b = new byte[32];
        new SecureRandom().nextBytes(b);
        return HexFormat.of().formatHex(b);
    }

    public static String normaliseUsername(String username) {
        return username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
    }

    private AppUser get(Long id) {
        return users.findById(id).orElseThrow(() -> new IllegalArgumentException("User " + id + " not found"));
    }

    private void guardLastAdmin(AppUser u) {
        if (u.getRole() == Role.ADMIN && u.isActive() && users.countByRoleAndActiveTrue(Role.ADMIN) <= 1)
            throw new IllegalArgumentException("At least one active admin is required");
    }

    private String encode(String password) {
        if (password == null || password.length() < MIN_PASSWORD)
            throw new IllegalArgumentException("Password must be at least " + MIN_PASSWORD + " characters");
        if (password.length() > 72) throw new IllegalArgumentException("Password must be at most 72 characters");
        return encoder.encode(password);
    }

    private static String requireDisplayName(String s) {
        if (s == null || s.isBlank()) throw new IllegalArgumentException("Display name is required");
        if (s.trim().length() > 100) throw new IllegalArgumentException("Display name must be at most 100 characters");
        return s.trim();
    }

    private static Role requireRole(Role role) {
        if (role == null) throw new IllegalArgumentException("Role is required: VIEWER, OFFICER, APPROVER or ADMIN");
        return role;
    }
}
