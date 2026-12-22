package org.ymxs;

import java.util.List;

/** A number as a word, for a test that compares a number written as a word
 *  with the real one. */
final class Words {

    private static final List<String> WORDS = List.of("zero", "one", "two", "three",
            "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve",
            "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen",
            "nineteen", "twenty");

    private Words() {
    }

    /** {@code number} as a word, from zero to twenty. */
    static String of(int number) {
        if (number < 0 || number >= WORDS.size()) {
            throw new IllegalArgumentException("the words here are zero to twenty, and "
                    + number + " is outside them");
        }
        return WORDS.get(number);
    }
}
