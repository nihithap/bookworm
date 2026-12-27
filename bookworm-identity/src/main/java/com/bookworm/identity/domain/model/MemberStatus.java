package com.bookworm.identity.domain.model;

/** Allowed values of {@code identity.member.status} (CHECK constraint). */
public enum MemberStatus {
    REGISTERED,
    ACTIVE,
    LOCKED,
    SUSPENDED,
    DEACTIVATED
}
