package stirling.software.common.configuration;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mockStatic;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;

import stirling.software.common.util.GeneralUtils;
import stirling.software.common.util.YamlHelper;

/**
 * End-to-end check of the container-restart path. {@link ConfigInitializer#ensureConfigExists()} is
 * what runs on every startup, merging the on-disk settings.yml with the bundled
 * settings.yml.template. These tests exercise it against the real template on the classpath to
 * prove admin-saved settings survive a restart - the bug behind "the SSO auto-login button resets
 * every time the container resets".
 */
class ConfigInitializerRestartTest {

    private static String read(Path settings, String... keyPath) throws IOException {
        return String.valueOf(new YamlHelper(settings).getValueByExactKeyPath(keyPath));
    }

    @Test
    void storageIsOnAtFirstBoot(@TempDir Path tmp) throws Exception {
        Path settings = tmp.resolve("settings.yml");
        try (MockedStatic<InstallationPathConfig> paths =
                mockStatic(InstallationPathConfig.class)) {
            paths.when(InstallationPathConfig::getSettingsPath).thenReturn(settings.toString());
            paths.when(InstallationPathConfig::getCustomSettingsPath)
                    .thenReturn(tmp.resolve("custom_settings.yml").toString());

            new ConfigInitializer().ensureConfigExists();

            assertEquals("true", read(settings, "storage", "enabled"));
        }
    }

    @ParameterizedTest
    @CsvSource(
            value = {"-,-", "false,-", "-,false", "false,false", "true,false", "false,true"},
            nullValues = "-")
    void storageOptOutsSurviveUpgradeAndRestart(
            String storageEnabled, String signingEnabled, @TempDir Path tmp) throws Exception {
        Path settings = tmp.resolve("settings.yml");
        // Startup replaces files shorter than 31 lines instead of merging their settings.
        Files.writeString(
                settings,
                "# Existing installation\n".repeat(32)
                        + "storage:\n  provider: local\n"
                        + (storageEnabled == null ? "" : "  enabled: " + storageEnabled + "\n")
                        + (signingEnabled == null
                                ? ""
                                : "  signing:\n    enabled: " + signingEnabled + "\n"));
        try (MockedStatic<InstallationPathConfig> paths =
                mockStatic(InstallationPathConfig.class)) {
            paths.when(InstallationPathConfig::getSettingsPath).thenReturn(settings.toString());
            paths.when(InstallationPathConfig::getCustomSettingsPath)
                    .thenReturn(tmp.resolve("custom_settings.yml").toString());
            ConfigInitializer initializer = new ConfigInitializer();

            for (int restart = 0; restart < 2; restart++) {
                initializer.ensureConfigExists();
                assertEquals(
                        storageEnabled == null ? "true" : storageEnabled,
                        read(settings, "storage", "enabled"));
                // Settings this fork does not have are dropped.
                assertNull(new YamlHelper(settings).getValueByExactKeyPath("storage", "signing"));
            }
        }
    }

    @Test
    void customMetadata_persistsAcrossRestart(@TempDir Path tmp) throws Exception {
        Path settings = tmp.resolve("settings.yml");
        Path custom = tmp.resolve("custom_settings.yml");

        try (MockedStatic<InstallationPathConfig> paths =
                mockStatic(InstallationPathConfig.class)) {
            paths.when(InstallationPathConfig::getSettingsPath).thenReturn(settings.toString());
            paths.when(InstallationPathConfig::getCustomSettingsPath).thenReturn(custom.toString());

            ConfigInitializer init = new ConfigInitializer();

            // First boot: settings.yml created from the bundled template (camelCase, default off).
            init.ensureConfigExists();
            assertEquals(
                    "false",
                    read(
                            settings,
                            "premium",
                            "proFeatures",
                            "customMetadata",
                            "autoUpdateMetadata"));

            GeneralUtils.saveKeyToSettings(
                    "premium.proFeatures.customMetadata.autoUpdateMetadata", true);
            GeneralUtils.saveKeyToSettings("premium.proFeatures.customMetadata.author", "acme");

            // Container restart: ensureConfigExists merges the saved file with the template again.
            init.ensureConfigExists();

            assertEquals(
                    "true",
                    read(
                            settings,
                            "premium",
                            "proFeatures",
                            "customMetadata",
                            "autoUpdateMetadata"));
            assertEquals(
                    "acme", read(settings, "premium", "proFeatures", "customMetadata", "author"));
        }
    }

    /** Saving part of a nested block must not reset the rest of it at the next restart. */
    @Test
    void partialSave_keepsSiblingsAcrossRestart(@TempDir Path tmp) throws Exception {
        Path settings = tmp.resolve("settings.yml");
        Path custom = tmp.resolve("custom_settings.yml");

        try (MockedStatic<InstallationPathConfig> paths =
                mockStatic(InstallationPathConfig.class)) {
            paths.when(InstallationPathConfig::getSettingsPath).thenReturn(settings.toString());
            paths.when(InstallationPathConfig::getCustomSettingsPath).thenReturn(custom.toString());

            ConfigInitializer init = new ConfigInitializer();
            init.ensureConfigExists();
            GeneralUtils.saveKeyToSettings("system.mobileScannerSettings.pageFormat", "letter");
            init.ensureConfigExists();

            GeneralUtils.saveKeyToSettings("system.mobileScannerSettings.stretchToFit", true);
            GeneralUtils.saveKeyToSettings(
                    "system.mobileScannerSettings", Map.of("convertToPdf", false));
            init.ensureConfigExists();

            assertEquals("letter", read(settings, "system", "mobileScannerSettings", "pageFormat"));
            assertEquals("true", read(settings, "system", "mobileScannerSettings", "stretchToFit"));
            assertEquals(
                    "false", read(settings, "system", "mobileScannerSettings", "convertToPdf"));
            assertEquals(
                    "full", read(settings, "system", "mobileScannerSettings", "imageResolution"));
        }
    }

    @Test
    void legacyPascalCaseConfig_isMigratedAndPreservedOnRestart(@TempDir Path tmp)
            throws Exception {
        Path settings = tmp.resolve("settings.yml");
        Path custom = tmp.resolve("custom_settings.yml");

        try (MockedStatic<InstallationPathConfig> paths =
                mockStatic(InstallationPathConfig.class)) {
            paths.when(InstallationPathConfig::getSettingsPath).thenReturn(settings.toString());
            paths.when(InstallationPathConfig::getCustomSettingsPath).thenReturn(custom.toString());

            ConfigInitializer init = new ConfigInitializer();

            // Seed a full settings.yml as an old install would have written it.
            init.ensureConfigExists();
            String legacy =
                    Files.readString(settings)
                            .replace("\r\n", "\n")
                            .replace("autoUpdateMetadata: false", "autoUpdateMetadata: true")
                            .replace("customMetadata:", "CustomMetadata:");
            Files.writeString(settings, legacy);

            // Upgrade restart.
            init.ensureConfigExists();

            // Carried forward to the new key; the old one is gone.
            assertEquals(
                    "true",
                    read(
                            settings,
                            "premium",
                            "proFeatures",
                            "customMetadata",
                            "autoUpdateMetadata"));
            assertNull(
                    new YamlHelper(settings)
                            .getValueByExactKeyPath("premium", "proFeatures", "CustomMetadata"));
        }
    }
}
