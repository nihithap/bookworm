package com.bookworm.catalog.domain.service;

/** ISBN-13 validation. */
public final class Isbn {

    private Isbn() {
    }

    /** 13 digits whose weighted sum (weights 1, 3, 1, 3, ...) is a multiple of 10. */
    public static boolean isValid13(String isbn) {
        if (isbn == null || !isbn.matches("[0-9]{13}")) {
            return false;
        }
        int sum = 0;
        for (int i = 0; i < 13; i++) {
            sum += (isbn.charAt(i) - '0') * (i % 2 == 0 ? 1 : 3);
        }
        return sum % 10 == 0;
    }
}
