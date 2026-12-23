package com.sakthi.mis.security;

import java.util.Arrays;
import java.util.List;

/**
 * Roles in increasing order of authority. Each role implies every role below it,
 * so an APPROVER can also do everything an OFFICER and a VIEWER can.
 */
public enum Role {
    VIEWER,    // dashboard, previews, report archive and downloads
    OFFICER,   // + PMS imports and report generation
    APPROVER,  // + report remarks and approval
    ADMIN;     // + distribution lists, run-now and user management

    /** Spring authorities for this role and every role it implies, e.g. ROLE_OFFICER, ROLE_VIEWER. */
    public List<String> authorities() {
        return Arrays.stream(values()).filter(r -> r.ordinal() <= ordinal()).map(r -> "ROLE_" + r.name()).toList();
    }
}
