package org.satmaestro.orbit;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Reads a two-line element set (TLE) into {@link OmmElements}, so that elements published as text
 * (SatNOGS DB) go through the same path as the OMM elements of CelesTrak.
 *
 * <p>The lines are read column by column, following the fixed layout of the format, and both
 * checksums are verified. The catalogue number written in the lines is only checked for form:
 * five digits, or the Alpha-5 form ({@code A0000} = 100000, up to {@code Z9999} = 339999) used for
 * numbers that do not fit in five digits. The satellite's number is given by the caller, because
 * a catalogue may attach to a satellite the lines of another object: SatNOGS DB gives a satellite
 * with a temporary number (98xxx, 99xxx) the lines of the tracked object it is thought to be.
 *
 * <p>Orekit can parse the text too ({@code new TLE(line1, line2)}), but it builds a {@code TLE}
 * directly; reading into {@link OmmElements} keeps the visibility prefilter and the rest of the
 * code unchanged. The tests check that both readings give the same elements.
 */
public final class TleLines {

    /** Alpha-5 letters: A to Z without I and O, worth 10 to 33. */
    private static final String ALPHA5_LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZ";

    private static final DateTimeFormatter EPOCH_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSSSS");
    private static final BigDecimal MICROS_PER_DAY = BigDecimal.valueOf(86_400_000_000L);

    private TleLines() {}

    /**
     * @param noradId the satellite's catalogue number, which may differ from the one in the lines
     * @param name    object name; a leading {@code "0 "} (line zero of the three-line form) is removed
     * @param line1   first line, 69 characters
     * @param line2   second line, 69 characters
     * @param source  who produced the element set, kept in {@link OmmElements#source()}
     * @param retrievedAt when the lines were downloaded, kept in {@link OmmElements#retrievedAt()}
     * @throws IllegalArgumentException if the lines do not follow the format
     */
    public static OmmElements parse(
            int noradId, String name, String line1, String line2, String source, Instant retrievedAt) {
        String l1 = checkLine(line1, '1');
        String l2 = checkLine(line2, '2');
        int catalogue1 = catalogueNumber(l1.substring(2, 7));
        int catalogue2 = catalogueNumber(l2.substring(2, 7));
        if (catalogue1 != catalogue2) {
            throw new IllegalArgumentException(
                    "the two lines describe different objects: " + catalogue1 + " and " + catalogue2);
        }

        try {
            return new OmmElements(
                    noradId,
                    cleanName(name),
                    objectId(l1.substring(9, 17)),
                    epoch(l1.substring(18, 32)),
                    Double.parseDouble(l2.substring(52, 63).trim()),
                    Double.parseDouble("0." + l2.substring(26, 33).trim()),
                    Double.parseDouble(l2.substring(8, 16).trim()),
                    Double.parseDouble(l2.substring(17, 25).trim()),
                    Double.parseDouble(l2.substring(34, 42).trim()),
                    Double.parseDouble(l2.substring(43, 51).trim()),
                    impliedDecimal(l1.substring(53, 61)),
                    Double.parseDouble(l1.substring(33, 43).trim()),
                    impliedDecimal(l1.substring(44, 52)),
                    l1.charAt(7) == ' ' ? 'U' : l1.charAt(7),
                    digitOrZero(l1.charAt(62)),
                    intOrZero(l1.substring(64, 68)),
                    intOrZero(l2.substring(63, 68)),
                    source,
                    retrievedAt);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("unreadable number in the lines: " + e.getMessage(), e);
        }
    }

    /**
     * Reads the 5-character catalogue number field: five digits, or a letter followed by four
     * digits (Alpha-5).
     */
    public static int catalogueNumber(String field) {
        String value = field.trim();
        if (value.matches("\\d{1,5}")) {
            return Integer.parseInt(value);
        }
        if (value.length() == 5 && value.substring(1).matches("\\d{4}")) {
            int letter = ALPHA5_LETTERS.indexOf(value.charAt(0));
            if (letter >= 0) {
                return (letter + 10) * 10_000 + Integer.parseInt(value.substring(1));
            }
        }
        throw new IllegalArgumentException("invalid catalogue number field: '" + field + "'");
    }

    private static String checkLine(String line, char lineNumber) {
        if (line == null) {
            throw new IllegalArgumentException("line " + lineNumber + " is missing");
        }
        String trimmed = line.stripTrailing();
        if (trimmed.length() != 69 || trimmed.charAt(0) != lineNumber || trimmed.charAt(1) != ' ') {
            throw new IllegalArgumentException("line " + lineNumber + " is not a TLE line: '" + line + "'");
        }
        int expected = trimmed.charAt(68) - '0';
        if (checksum(trimmed) != expected) {
            throw new IllegalArgumentException("wrong checksum on line " + lineNumber + ": '" + line + "'");
        }
        return trimmed;
    }

    /** Sum of the digits of the first 68 characters, each minus sign counting 1, modulo 10. */
    private static int checksum(String line) {
        int sum = 0;
        for (int i = 0; i < 68; i++) {
            char c = line.charAt(i);
            if (Character.isDigit(c)) {
                sum += c - '0';
            } else if (c == '-') {
                sum += 1;
            }
        }
        return sum % 10;
    }

    private static String cleanName(String name) {
        if (name == null) {
            return "";
        }
        String trimmed = name.trim();
        return trimmed.startsWith("0 ") ? trimmed.substring(2).trim() : trimmed;
    }

    /** {@code 98067A} becomes {@code 1998-067A}, as in OMM; blank stays blank. */
    private static String objectId(String field) {
        String value = field.trim();
        if (!value.matches("\\d{5}[A-Z]{1,3}")) {
            return "";
        }
        return fullYear(Integer.parseInt(value.substring(0, 2))) + "-" + value.substring(2);
    }

    /**
     * The epoch field is a 2-digit year and a day of the year with its fraction ({@code 08264.51782528}
     * is day 264 of 2008, 51.78% into the day). Rounded to the microsecond, like CelesTrak's OMM.
     */
    private static String epoch(String field) {
        int year = fullYear(Integer.parseInt(field.substring(0, 2)));
        BigDecimal dayOfYear = new BigDecimal(field.substring(2).trim());
        long micros = dayOfYear
                .subtract(BigDecimal.ONE)
                .multiply(MICROS_PER_DAY)
                .setScale(0, RoundingMode.HALF_EVEN)
                .longValueExact();
        return LocalDateTime.of(year, 1, 1, 0, 0).plusNanos(micros * 1_000L).format(EPOCH_FORMAT);
    }

    /** Two-digit years: 57 to 99 are 1957 to 1999, 00 to 56 are 2000 to 2056 (the TLE convention). */
    private static int fullYear(int twoDigits) {
        return twoDigits < 57 ? 2000 + twoDigits : 1900 + twoDigits;
    }

    /**
     * Fields such as {@code -11606-4} with an implied leading decimal point: -0.11606e-4.
     * Used for B* and the second derivative of the mean motion.
     */
    private static double impliedDecimal(String field) {
        String value = field.trim();
        if (value.isEmpty()) {
            return 0.0;
        }
        String sign = "";
        if (value.charAt(0) == '-' || value.charAt(0) == '+') {
            sign = value.charAt(0) == '-' ? "-" : "";
            value = value.substring(1);
        }
        int exponentAt = Math.max(value.lastIndexOf('-'), value.lastIndexOf('+'));
        if (exponentAt <= 0) {
            return Double.parseDouble(sign + "0." + value);
        }
        return Double.parseDouble(sign + "0." + value.substring(0, exponentAt) + "e" + value.substring(exponentAt));
    }

    private static int digitOrZero(char c) {
        return Character.isDigit(c) ? c - '0' : 0;
    }

    private static int intOrZero(String field) {
        String value = field.trim();
        return value.isEmpty() ? 0 : Integer.parseInt(value);
    }
}
