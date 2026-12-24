package stirling.software.accounts.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class UsernamesTest {

    @ParameterizedTest
    @ValueSource(strings = {"sam", "Sam.Lee", "sam@example.com", "zoë", "山田", "a", "sam_"})
    void acceptsOrdinaryNames(String name) {
        assertThat(Usernames.requireValid(name)).isEqualTo(name);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(
            strings = {"", " ", "..", "a/b", "a\\b", "a:b", "sam.", ".sam", "two words", "a\nb"})
    void refusesNamesUnsafeAsAFolderOrJobKey(String name) {
        assertThatExceptionOfType(AccountProblem.class)
                .isThrownBy(() -> Usernames.requireValid(name))
                .extracting(AccountProblem::getCode)
                .isEqualTo("username_invalid");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Anonymous",
                "anonymousUser",
                "ANONYMOUSUSER",
                "all_users",
                "System",
                "stirling-pdf-backend-api-user"
            })
    void refusesNamesTheApplicationUsesItself(String name) {
        assertThatExceptionOfType(AccountProblem.class)
                .isThrownBy(() -> Usernames.requireValid(name))
                .extracting(AccountProblem::getCode)
                .isEqualTo("username_reserved");
    }

    @Test
    void comparesWithoutCase() {
        assertThat(Usernames.key(" Sam ")).isEqualTo(Usernames.key("sAM"));
    }

    @Test
    void refusesNamesOverTheLimit() {
        assertThat(Usernames.requireValid("a".repeat(Usernames.MAX_LENGTH))).isNotEmpty();
        assertThatExceptionOfType(AccountProblem.class)
                .isThrownBy(() -> Usernames.requireValid("a".repeat(Usernames.MAX_LENGTH + 1)));
    }
}
