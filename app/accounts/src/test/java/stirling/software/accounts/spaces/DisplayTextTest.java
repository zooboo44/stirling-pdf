package stirling.software.accounts.spaces;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class DisplayTextTest {

    @ParameterizedTest
    @CsvSource({
        "report.pdf, report.pdf",
        "../../etc/passwd, passwd",
        "C:\\temp\\a.pdf, a.pdf",
        "a/b\\c.pdf, c.pdf",
        ".profile, .profile",
        "' a b.pdf ', a b.pdf",
    })
    void keepsOnlyTheLastPartOfAPath(String raw, String expected) {
        assertThat(DisplayText.fileName(raw)).isEqualTo(expected);
    }

    @Test
    void removesCharactersThatHideOrBreakText() {
        assertThat(DisplayText.fileName("a\r\n\u0000\u007f\u0085\u2028b.pdf")).isEqualTo("ab.pdf");
        assertThat(DisplayText.fileName("report-\u202Efdp.exe")).isEqualTo("report-fdp.exe");
        assertThat(DisplayText.fileName("a\uD83Db.pdf")).isEqualTo("ab.pdf");
        assertThat(DisplayText.fileName("\uD83D\uDCC4.pdf")).isEqualTo("\uD83D\uDCC4.pdf");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " ", ".", "..", "a/", "a/..", "\u0000", ". ."})
    void namesAFileThatHasNoUsableName(String raw) {
        assertThat(DisplayText.fileName(raw)).isEqualTo("unnamed");
    }

    @Test
    void shortensLongNamesButKeepsTheExtension() {
        assertThat(DisplayText.fileName("a".repeat(300) + ".pdf")).hasSize(255).endsWith("a.pdf");
        assertThat(DisplayText.fileName("a." + "b".repeat(300))).hasSize(255);
        String emoji = DisplayText.fileName("\uD83D\uDCC4".repeat(200) + ".pdf");
        assertThat(emoji).hasSize(254).endsWith("\uD83D\uDCC4.pdf");
    }

    @Test
    void acceptsOnlyAPlainContentType() {
        assertThat(DisplayText.contentType("application/pdf; charset=utf-8"))
                .isEqualTo("application/pdf");
        for (String raw : new String[] {null, "", "nonsense", "*/*", "a/b\r\nX: y"}) {
            assertThat(DisplayText.contentType(raw)).isEqualTo("application/octet-stream");
        }
    }
}
