package com.bookworm.identity.infrastructure.port;

import com.bookworm.identity.application.port.MemberNotifier;
import com.bookworm.identity.config.AuthProperties;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Default notifier: records that a token was issued, without the e-mail address. With
 * {@code bookworm.auth.log-tokens=true} (development only) the token itself is logged.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LoggingMemberNotifier implements MemberNotifier {

    private final AuthProperties props;

    @Override
    public void sendEmailVerification(UUID memberId, String email, String firstName, String token) {
        log.info("Verification token issued for member {}{}", memberId, props.logTokens() ? " token=" + token : "");
    }

    @Override
    public void sendPasswordReset(UUID memberId, String email, String firstName, String token) {
        log.info("Password reset token issued for member {}{}", memberId, props.logTokens() ? " token=" + token : "");
    }
}
