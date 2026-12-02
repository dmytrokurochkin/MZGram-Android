package org.mzgram.utils;

public final class MZCountries {

    private MZCountries() {
    }

    /** Countries MZGram leaves out of its country lists. */
    public static boolean isHidden(String iso2) {
        return "RU".equalsIgnoreCase(iso2);
    }
}
