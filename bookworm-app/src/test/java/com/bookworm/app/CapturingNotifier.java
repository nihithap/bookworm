package com.bookworm.app;

import com.bookworm.identity.application.port.MemberNotifier;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/** Keeps the one-time tokens that would be mailed, by e-mail address. */
@Primary
@Component
class CapturingNotifier implements MemberNotifier {

    final Map<String, String> verification = new ConcurrentHashMap<>();
    final Map<String, String> passwordReset = new ConcurrentHashMap<>();

    @Override
    public void sendEmailVerification(UUID memberId, String email, String firstName, String token) {
        verification.put(email, token);
    }

    @Override
    public void sendPasswordReset(UUID memberId, String email, String firstName, String token) {
        passwordReset.put(email, token);
    }
}
