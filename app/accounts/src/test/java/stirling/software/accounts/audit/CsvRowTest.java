package stirling.software.accounts.audit;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CsvRowTest {

    @Test
    void quotesEveryCell() {
        assertThat(CsvRow.of("plain", "a,b", "say \"hi\"", "two\r\nlines", null, ""))
                .isEqualTo("\"plain\",\"a,b\",\"say \"\"hi\"\"\",\"two\r\nlines\",\"\",\"\"\r\n");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "=1+1",
                "+1",
                "-1",
                "@SUM(A1)",
                "\tplain",
                "\rplain",
                "\nplain",
                "  =1+1",
                "\t=1+1",
                "\r\n@SUM(A1)",
                "\u00A0=1+1",
                "\u200B=1+1",
                "\uFEFF=1+1",
                "\u0000=1+1",
                "\uFF1D1+1",
                " \uFF20SUM(A1)"
            })
    void neutralisesFormulas(String value) {
        assertThat(CsvRow.of(value)).isEqualTo("\"'" + value + "\"\r\n");
    }

    @Test
    void keepsQuotesInsideANeutralisedFormulaEscaped() {
        assertThat(CsvRow.of("=HYPERLINK(\"http://x\",\"y\")"))
                .isEqualTo("\"'=HYPERLINK(\"\"http://x\"\",\"\"y\"\")\"\r\n");
    }

    @ParameterizedTest
    @ValueSource(strings = {"a=1", "sam+work@example.com", "2026-01-01", " padded", "{\"a\":1}"})
    void leavesOrdinaryTextAlone(String value) {
        assertThat(CsvRow.of(value)).startsWith("\"" + value.charAt(0)).doesNotContain("'");
    }
}
