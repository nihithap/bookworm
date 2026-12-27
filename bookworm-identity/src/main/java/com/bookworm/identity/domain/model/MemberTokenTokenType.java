package com.bookworm.identity.domain.model;

/** Allowed values of {@code identity.member_token.token_type} (CHECK constraint). */
public enum MemberTokenTokenType {
    EMAIL_VERIFY,
    PASSWORD_RESET
}
