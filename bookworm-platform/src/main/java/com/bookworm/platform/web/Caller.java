package com.bookworm.platform.web;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a controller parameter of type {@code CallerPrincipal} and says who may call. The credentials are read from
 * {@code Authorization: Bearer} (members) or {@code X-Guest-Token} (guests); {@code X-Store-Id} becomes the store scope.
 */
@Documented
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
public @interface Caller {

    enum Mode {
        /** A signed-in member. Missing, invalid or guest credentials give 401. */
        MEMBER,
        /** A signed-in member or a guest session. Anything else gives 401. */
        MEMBER_OR_GUEST,
        /** Public operation that personalises the answer: no credentials gives {@code null}, bad ones give 401. */
        OPTIONAL
    }

    Mode value() default Mode.MEMBER;
}
