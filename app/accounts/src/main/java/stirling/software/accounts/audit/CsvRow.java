package stirling.software.accounts.audit;

import java.util.Arrays;
import java.util.stream.Collectors;

/** Formats RFC 4180 rows that are also safe to open in a spreadsheet. */
final class CsvRow {

    // Includes the full-width forms, which spreadsheets in East Asian locales accept as well.
    private static final String FORMULA_STARTS = "=+-@\uFF1D\uFF0B\uFF0D\uFF20";
    private static final String CONTROL_STARTS = "\t\r\n";

    private CsvRow() {}

    /** Returns the row with its line end. Null becomes an empty cell. */
    static String of(String... cells) {
        return Arrays.stream(cells).map(CsvRow::cell).collect(Collectors.joining(",", "", "\r\n"));
    }

    private static String cell(String value) {
        if (value == null) {
            return "\"\"";
        }
        // An apostrophe makes a spreadsheet show the cell as text.
        String text = startsFormula(value) ? "'" + value : value;
        return '"' + text.replace("\"", "\"\"") + '"';
    }

    private static boolean startsFormula(String value) {
        if (value.isEmpty()) {
            return false;
        }
        if (CONTROL_STARTS.indexOf(value.charAt(0)) >= 0) {
            return true;
        }
        return value.chars()
                .filter(character -> !isIgnorable(character))
                .limit(1)
                .anyMatch(character -> FORMULA_STARTS.indexOf(character) >= 0);
    }

    private static boolean isIgnorable(int character) {
        return Character.isWhitespace(character)
                || Character.isSpaceChar(character)
                || Character.isISOControl(character)
                || Character.getType(character) == Character.FORMAT;
    }
}
