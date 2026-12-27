package com.bookworm.identity.application.port;

import java.util.UUID;

/**
 * Delivers one-time tokens to a member. There is no notification module yet, so the default
 * implementation only logs. A real implementation (mail, SMS) replaces it without touching the service.
 */
public interface MemberNotifier {

    void sendEmailVerification(UUID memberId, String email, String firstName, String token);

    void sendPasswordReset(UUID memberId, String email, String firstName, String token);
}
