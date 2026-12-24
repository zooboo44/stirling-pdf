package stirling.software.common.configuration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.snakeyaml.engine.v2.api.LoadSettings;

import stirling.software.common.util.YamlHelper;

class SupersededDefaultsTest {

    private static final String LEGAL_TEMPLATE =
            "legal:\n  termsAndConditions: ''\n  privacyPolicy: ''\n";

    private YamlHelper yaml(String value) {
        return new YamlHelper(LoadSettings.builder().build(), value);
    }

    @Test
    void upstreamsLegalUrls_areCleared() {
        YamlHelper settings =
                yaml(
                        "legal:\n"
                                + "  termsAndConditions: https://www.stirlingpdf.com/terms\n"
                                + "  privacyPolicy: https://www.stirling.com/privacy-policy\n");
        YamlHelper template = yaml(LEGAL_TEMPLATE);

        assertTrue(new ConfigInitializer().upgradeSupersededDefaults(settings, template));
        template.updateValuesFromYaml(settings, template);

        assertEquals("", template.getValueByExactKeyPath("legal", "termsAndConditions"));
        assertEquals("", template.getValueByExactKeyPath("legal", "privacyPolicy"));
    }

    @Test
    void upstreamsOlderTermsUrl_isCleared() {
        YamlHelper settings =
                yaml(
                        "legal:\n"
                                + "  termsAndConditions:"
                                + " https://www.stirlingpdf.com/terms-and-conditions\n");

        assertTrue(
                new ConfigInitializer().upgradeSupersededDefaults(settings, yaml(LEGAL_TEMPLATE)));
        assertEquals("", settings.getValueByExactKeyPath("legal", "termsAndConditions"));
    }

    @Test
    void legalUrlsTheAdminChanged_areKept() {
        YamlHelper settings =
                yaml(
                        "legal:\n"
                                + "  termsAndConditions: https://example.com/terms\n"
                                + "  privacyPolicy: ''\n");
        YamlHelper template = yaml(LEGAL_TEMPLATE);

        assertFalse(new ConfigInitializer().upgradeSupersededDefaults(settings, template));
        template.updateValuesFromYaml(settings, template);

        assertEquals(
                "https://example.com/terms",
                template.getValueByExactKeyPath("legal", "termsAndConditions"));
        assertEquals("", template.getValueByExactKeyPath("legal", "privacyPolicy"));
    }
}
