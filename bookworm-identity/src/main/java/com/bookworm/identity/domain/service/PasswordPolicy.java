package com.bookworm.identity.domain.service;

import java.util.ArrayList;
import java.util.List;

/** Password rules of the API contract: 10 to 72 characters with a lower, upper, digit and symbol. */
public final class PasswordPolicy {

    private PasswordPolicy() {
    }

    /** Names of the rules the password breaks. Empty when it is acceptable. */
    public static List<String> violations(String password, String email) {
        List<String> v = new ArrayList<>();
        if (password == null || password.length() < 10) {
            v.add("MIN_LENGTH_10");
            return v;
        }
        if (password.length() > 72) {
            v.add("MAX_LENGTH_72");
        }
        if (password.chars().noneMatch(Character::isLowerCase)) {
            v.add("LOWERCASE_REQUIRED");
        }
        if (password.chars().noneMatch(Character::isUpperCase)) {
            v.add("UPPERCASE_REQUIRED");
        }
        if (password.chars().noneMatch(Character::isDigit)) {
            v.add("DIGIT_REQUIRED");
        }
        if (password.chars().allMatch(Character::isLetterOrDigit)) {
            v.add("SYMBOL_REQUIRED");
        }
        if (email != null && !email.isBlank() && password.toLowerCase().contains(email.toLowerCase())) {
            v.add("MUST_NOT_CONTAIN_EMAIL");
        }
        return v;
    }
}
