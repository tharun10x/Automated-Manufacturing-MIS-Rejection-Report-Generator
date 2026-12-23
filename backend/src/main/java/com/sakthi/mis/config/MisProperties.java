package com.sakthi.mis.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.List;

@ConfigurationProperties(prefix = "mis")
public record MisProperties(
        @DefaultValue("Plant MIS") String companyName,
        @DefaultValue("Foundry & Machine Shop") String plantName,
        @DefaultValue("./storage/reports") String storageDir,
        @DefaultValue("http://localhost:5173,http://127.0.0.1:5173") String corsOrigins,
        @DefaultValue Schedule schedule,
        @DefaultValue Mail mail,
        @DefaultValue Alerts alerts,
        @DefaultValue Security security) {

    public record Schedule(@DefaultValue("true") boolean enabled,
                           @DefaultValue("Asia/Kolkata") String zone,
                           @DefaultValue("0 0 9 * * MON") String weeklyCron,
                           @DefaultValue("0 0 9 2 * *") String monthlyCron) {}

    public record Mail(@DefaultValue("false") boolean enabled,
                       @DefaultValue("mis-reports@plant.local") String from) {}

    public record Alerts(@DefaultValue("5.0") double rejectionThresholdPct) {}

    /** initialPassword: password for the users created on first start; blank = random, printed in the log. */
    /**
     * Sign-in settings. mode=local (default) checks passwords stored in MIS; mode=ad checks them against the
     * company Active Directory, while roles and access still come from the MIS user list.
     */
    public record Security(String initialPassword,
                           @DefaultValue("local") AuthMode mode,
                           String adDomain,
                           String adUrl,
                           String adRootDn,
                           @DefaultValue("admin") List<String> localAccounts) {

        public enum AuthMode { LOCAL, AD }

        public boolean adMode() { return mode == AuthMode.AD; }

        /** In AD mode, these MIS accounts keep a local password (break-glass access if AD is unreachable). */
        public boolean hasLocalPassword(String username) {
            return !adMode() || localAccounts.contains(username);
        }
    }
}
