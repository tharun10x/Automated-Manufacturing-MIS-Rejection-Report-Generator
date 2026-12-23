package com.sakthi.mis.security;

import com.sakthi.mis.config.MisProperties;
import com.sakthi.mis.repo.AppUserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;

/**
 * Creates the initial users on first start (empty app_user table): one per role.
 * Their password is mis.security.initial-password (env MIS_SECURITY_INITIAL_PASSWORD) if set; otherwise a
 * random password is generated per user and printed once in the startup log. Change them after first sign-in.
 */
@Component
public class UserBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(UserBootstrap.class);

    private record Seed(String username, String displayName, Role role) {}

    private static final Seed[] SEEDS = {
            new Seed("admin", "MIS Administrator", Role.ADMIN),
            new Seed("approver", "Quality Head", Role.APPROVER),
            new Seed("officer", "Production Officer", Role.OFFICER),
            new Seed("viewer", "Plant Viewer", Role.VIEWER),
    };

    private final AppUserRepository users;
    private final UserService userService;
    private final MisProperties props;

    public UserBootstrap(AppUserRepository users, UserService userService, MisProperties props) {
        this.users = users;
        this.userService = userService;
        this.props = props;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (users.count() > 0) return;
        String configured = props.security().initialPassword();
        StringBuilder out = new StringBuilder();
        for (Seed s : SEEDS) {
            // In AD mode only the break-glass local accounts are seeded; everyone else signs in with AD.
            if (!props.security().hasLocalPassword(s.username())) continue;
            String password = configured != null && !configured.isBlank() ? configured : randomPassword();
            userService.create(s.username(), s.displayName(), s.role(), password);
            out.append(String.format("%n    %-9s %-9s %s", s.username(), s.role(),
                    configured != null && !configured.isBlank() ? "(mis.security.initial-password)" : password));
        }
        log.warn("Created initial MIS users. Sign in and change these passwords:{}", out);
    }

    private static String randomPassword() {
        String alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
        SecureRandom r = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 14; i++) sb.append(alphabet.charAt(r.nextInt(alphabet.length())));
        return sb.toString();
    }
}
