package stirling.software.SPDF.controller.api.misc;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.context.ApplicationContext;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.swagger.v3.oas.annotations.Hidden;

import jakarta.servlet.http.HttpServletRequest;

import lombok.extern.slf4j.Slf4j;

import stirling.software.SPDF.config.EndpointConfiguration;
import stirling.software.SPDF.config.EndpointConfiguration.EndpointAvailability;
import stirling.software.SPDF.config.InitialSetup;
import stirling.software.SPDF.controller.api.security.TimestampController;
import stirling.software.common.annotations.api.ConfigApi;
import stirling.software.common.configuration.AppConfig;
import stirling.software.common.configuration.interfaces.ShowAdminInterface;
import stirling.software.common.model.ApplicationProperties;
import stirling.software.common.service.ServerCertificateServiceInterface;
import stirling.software.common.service.UserServiceInterface;
import stirling.software.common.util.GeneralUtils;

@ConfigApi
@Hidden
@Slf4j
public class ConfigController {

    private final ApplicationProperties applicationProperties;
    private final ApplicationContext applicationContext;
    private final EndpointConfiguration endpointConfiguration;
    private final ServerCertificateServiceInterface serverCertificateService;
    private final UserServiceInterface userService;
    private final ShowAdminInterface showAdmin;
    private final stirling.software.SPDF.config.ExternalAppDepConfig externalAppDepConfig;

    public ConfigController(
            ApplicationProperties applicationProperties,
            ApplicationContext applicationContext,
            EndpointConfiguration endpointConfiguration,
            @org.springframework.beans.factory.annotation.Autowired(required = false)
                    ServerCertificateServiceInterface serverCertificateService,
            @org.springframework.beans.factory.annotation.Autowired(required = false)
                    UserServiceInterface userService,
            @org.springframework.beans.factory.annotation.Autowired(required = false)
                    ShowAdminInterface showAdmin,
            stirling.software.SPDF.config.ExternalAppDepConfig externalAppDepConfig) {
        this.applicationProperties = applicationProperties;
        this.applicationContext = applicationContext;
        this.endpointConfiguration = endpointConfiguration;
        this.serverCertificateService = serverCertificateService;
        this.userService = userService;
        this.showAdmin = showAdmin;
        this.externalAppDepConfig = externalAppDepConfig;
    }

    /**
     * Resolve the frontend URL the client should advertise to phones / share-link recipients.
     * Priority: explicit system.frontendUrl, then the Host the user is already using to reach this
     * server (works for Docker, reverse proxies, and bare-metal LANs), then a detected site-local
     * IPv4, then empty.
     */
    // visible for testing
    String resolveFrontendUrl(HttpServletRequest request, AppConfig appConfig) {
        String configured = applicationProperties.getSystem().getFrontendUrl();
        if (configured != null && !configured.isBlank()) {
            return configured;
        }
        if (request != null) {
            String host = request.getServerName();
            if (host != null && !host.isBlank() && !isLoopbackHost(host)) {
                String scheme = request.getScheme();
                int port = request.getServerPort();
                boolean defaultPort =
                        ("http".equals(scheme) && port == 80)
                                || ("https".equals(scheme) && port == 443);
                return defaultPort ? scheme + "://" + host : scheme + "://" + host + ":" + port;
            }
        }
        String localIp = GeneralUtils.getLocalNetworkIp();
        if (localIp != null) {
            String scheme = appConfig.getBackendUrl().startsWith("https") ? "https" : "http";
            return scheme + "://" + localIp + ":" + resolveEffectiveServerPort(appConfig);
        }
        return "";
    }

    /**
     * The port the embedded server is actually listening on. With {@code server.port=0} (an
     * ephemeral port, which the desktop bundle uses to dodge port clashes) the configured value
     * stays {@code "0"} while Spring publishes the real bound port as {@code local.server.port}
     * once the server is up. Advertised URLs (the mobile-scanner QR, share links) must carry the
     * real port - a literal {@code :0} is unreachable and browsers reject it as ERR_UNSAFE_PORT.
     */
    // visible for testing
    String resolveEffectiveServerPort(AppConfig appConfig) {
        String configured = appConfig.getServerPort();
        if (configured == null || "0".equals(configured.trim())) {
            String actual = applicationContext.getEnvironment().getProperty("local.server.port");
            if (actual != null && !actual.isBlank()) {
                return actual;
            }
        }
        return configured;
    }

    private static boolean isLoopbackHost(String host) {
        return "localhost".equalsIgnoreCase(host)
                || "127.0.0.1".equals(host)
                || "::1".equals(host)
                || "0:0:0:0:0:0:0:1".equals(host);
    }

    @GetMapping("/app-config")
    public ResponseEntity<Map<String, Object>> getAppConfig(HttpServletRequest request) {
        Map<String, Object> configData = new HashMap<>();

        try {
            // Add dependency check status
            configData.put("dependenciesReady", externalAppDepConfig.isDependenciesChecked());

            // Get AppConfig bean
            AppConfig appConfig = applicationContext.getBean(AppConfig.class);

            // Extract key configuration values from AppConfig
            // Note: Frontend expects "baseUrl" field name for compatibility
            configData.put("baseUrl", appConfig.getBackendUrl());
            configData.put("contextPath", appConfig.getContextPath());
            configData.put("serverPort", resolveEffectiveServerPort(appConfig));

            configData.put("frontendUrl", resolveFrontendUrl(request, appConfig));

            // Add mobile scanner settings
            configData.put(
                    "enableMobileScanner",
                    applicationProperties.getSystem().isEnableMobileScanner());
            configData.put(
                    "enableMobileSignature",
                    applicationProperties.getSystem().isEnableMobileSignature());
            configData.put(
                    "mobileScannerConvertToPdf",
                    applicationProperties.getSystem().getMobileScannerSettings().isConvertToPdf());
            configData.put(
                    "mobileScannerImageResolution",
                    applicationProperties
                            .getSystem()
                            .getMobileScannerSettings()
                            .getImageResolution());
            configData.put(
                    "mobileScannerPageFormat",
                    applicationProperties.getSystem().getMobileScannerSettings().getPageFormat());
            configData.put(
                    "mobileScannerStretchToFit",
                    applicationProperties.getSystem().getMobileScannerSettings().isStretchToFit());

            // Extract values from ApplicationProperties
            configData.put("appNameNavbar", applicationProperties.getUi().getAppNameNavbar());
            configData.put("languages", applicationProperties.getUi().getLanguages());
            configData.put("defaultLocale", applicationProperties.getSystem().getDefaultLocale());

            // User preference defaults
            configData.put(
                    "defaultToolPanelMode",
                    applicationProperties.getUi().getDefaultToolPanelMode());
            configData.put(
                    "defaultStartupView", applicationProperties.getUi().getDefaultStartupView());
            configData.put(
                    "defaultHideUnavailableTools",
                    applicationProperties.getUi().isDefaultHideUnavailableTools());
            configData.put(
                    "defaultHideUnavailableConversions",
                    applicationProperties.getUi().isDefaultHideUnavailableConversions());

            // Hide disabled tools settings
            configData.put(
                    "hideDisabledToolsGoogleDrive",
                    applicationProperties.getUi().getHideDisabledTools().isGoogleDrive());
            configData.put(
                    "hideDisabledToolsMobileQRScanner",
                    applicationProperties.getUi().getHideDisabledTools().isMobileQRScanner());

            // Google Drive backend settings (only if enabled)
            ApplicationProperties.Premium.ProFeatures.GoogleDrive googleDrive =
                    applicationProperties.getPremium().getProFeatures().getGoogleDrive();
            if (googleDrive.isEnabled()) {
                configData.put("googleDriveEnabled", true);
                configData.put("googleDriveClientId", googleDrive.getClientId());
                configData.put("googleDriveApiKey", googleDrive.getApiKey());
                configData.put("googleDriveAppId", googleDrive.getAppId());
            }

            // Security settings
            // The user service is missing when the accounts module is not on the classpath.
            boolean enableLogin =
                    applicationProperties.getSecurity().isEnableLogin() && userService != null;
            configData.put("enableLogin", enableLogin);

            ApplicationProperties.Premium.ProFeatures.Microsoft microsoft =
                    applicationProperties.getPremium().getProFeatures().getMicrosoft();
            if (microsoft.isEnabled()) {
                configData.put("microsoftEnabled", true);
                configData.put("microsoftClientId", microsoft.getClientId());
                configData.put("microsoftTenant", microsoft.getTenant());
                configData.put(
                        "microsoftGraphUrl",
                        applicationContext
                                .getEnvironment()
                                .getProperty(
                                        "stirling.microsoft.graph-url",
                                        "https://graph.microsoft.com/v1.0"));
                configData.put("microsoftAllowEditorSaves", microsoft.isAllowEditorSaves());
            }
            configData.put(
                    "honorOwnerPasswords",
                    applicationProperties.getSecurity().isHonorOwnerPasswords());
            configData.put(
                    "blockSignedPdfEdits",
                    applicationProperties.getSecurity().isBlockSignedPdfEdits());
            configData.put(
                    "showSettingsWhenNoLogin",
                    applicationProperties.getSystem().isShowSettingsWhenNoLogin());

            // SSO Provider settings
            boolean enableOAuth =
                    applicationProperties.getSecurity().getOauth2() != null
                            && applicationProperties.getSecurity().getOauth2().getEnabled();
            configData.put("enableOAuth", enableOAuth);

            // Shared spaces
            configData.put(
                    "storageEnabled",
                    enableLogin && applicationProperties.getStorage().isEnabled());

            // Check if user is admin using UserServiceInterface
            boolean isAdmin = false;
            if (userService != null) {
                try {
                    isAdmin = userService.isCurrentUserAdmin();
                } catch (Exception e) {
                    // If there's an error, isAdmin remains false
                }
            }
            configData.put("isAdmin", isAdmin);

            // Check if this is a new server (version was 0.0.0 before initialization)
            configData.put("isNewServer", InitialSetup.isNewServer());
            configData.put("setupCompleted", applicationProperties.getSystem().isSetupCompleted());

            // Check if the current user is a first-time user
            boolean isNewUser =
                    false; // Default to false when security is disabled or user not found
            if (userService != null) {
                try {
                    isNewUser = userService.isCurrentUserFirstLogin();
                } catch (Exception e) {
                    // If there's an error, assume not new user for safety
                    isNewUser = false;
                }
            }
            configData.put("isNewUser", isNewUser);

            // System settings
            configData.put(
                    "enableAlphaFunctionality",
                    applicationProperties.getSystem().isEnableAlphaFunctionality());
            boolean shouldShowUpdate =
                    applicationProperties.getSystem().isShowUpdate()
                            && (showAdmin == null || showAdmin.getShowUpdateOnlyAdmins());
            configData.put("shouldShowUpdate", shouldShowUpdate);
            configData.put(
                    "enableAnalytics", applicationProperties.getSystem().getEnableAnalytics());
            configData.put("enablePosthog", applicationProperties.getSystem().getEnablePosthog());
            configData.put("enableScarf", applicationProperties.getSystem().getEnableScarf());
            configData.put(
                    "enableDesktopInstallSlide",
                    applicationProperties.getSystem().getEnableDesktopInstallSlide());
            configData.put(
                    "enableEasterEggs", applicationProperties.getSystem().isEnableEasterEggs());
            configData.put("enableFeedback", applicationProperties.getSystem().isEnableFeedback());

            // AI Engine settings
            ApplicationProperties.AiEngine aiEngineConfig = applicationProperties.getAiEngine();
            configData.put("aiEngineEnabled", aiEngineConfig.isEnabled());
            // Per-capability flags let the UI hide individual AI tools an admin has turned off.
            ApplicationProperties.AiEngine.Features aiFeatures = aiEngineConfig.getFeatures();
            configData.put(
                    "aiFeatures",
                    Map.ofEntries(
                            Map.entry("chat", aiFeatures.isChat()),
                            Map.entry("documentQuestions", aiFeatures.isDocumentQuestions()),
                            Map.entry("createPdf", aiFeatures.isCreatePdf()),
                            Map.entry("mathAuditor", aiFeatures.isMathAuditor()),
                            Map.entry("pdfComment", aiFeatures.isPdfComment()),
                            Map.entry("classify", aiFeatures.isClassify())));

            // Timestamp TSA settings — single source of truth for presets + admin URLs
            ApplicationProperties.Security.Timestamp tsConfig =
                    applicationProperties.getSecurity().getTimestamp();
            configData.put("timestampDefaultTsaUrl", tsConfig.getDefaultTsaUrl());
            configData.put("timestampCustomTsaUrls", tsConfig.getCustomTsaUrls());
            configData.put("timestampTsaPresets", TimestampController.TSA_PRESETS);

            // Server certificate settings
            configData.put(
                    "serverCertificateEnabled",
                    serverCertificateService != null && serverCertificateService.isEnabled());

            // Hardware-backed signing (Windows store / USB PKCS#11 tokens) is only viable on the
            // desktop bundle, where the backend runs locally in the user's session. The Tauri
            // bundle signals this via STIRLING_PDF_TAURI_MODE (machineType is Server-jar there);
            // the bare-jar desktop launcher signals it via a Client-* machineType.
            boolean hardwareSigningAvailable =
                    Boolean.parseBoolean(System.getProperty("STIRLING_PDF_TAURI_MODE", "false"));
            if (!hardwareSigningAvailable && applicationContext.containsBean("machineType")) {
                String mt = applicationContext.getBean("machineType", String.class);
                hardwareSigningAvailable = mt != null && mt.startsWith("Client-");
            }
            configData.put("hardwareSigningAvailable", hardwareSigningAvailable);

            // Legal settings
            configData.put(
                    "termsAndConditions", applicationProperties.getLegal().getTermsAndConditions());
            configData.put("privacyPolicy", applicationProperties.getLegal().getPrivacyPolicy());
            configData.put("cookiePolicy", applicationProperties.getLegal().getCookiePolicy());
            configData.put("impressum", applicationProperties.getLegal().getImpressum());
            configData.put(
                    "accessibilityStatement",
                    applicationProperties.getLegal().getAccessibilityStatement());

            // Add version and machine info for update checking
            try {
                if (applicationContext.containsBean("appVersion")) {
                    configData.put(
                            "appVersion", applicationContext.getBean("appVersion", String.class));
                }
                if (applicationContext.containsBean("machineType")) {
                    configData.put(
                            "machineType", applicationContext.getBean("machineType", String.class));
                }
                if (applicationContext.containsBean("activeSecurity")) {
                    configData.put(
                            "activeSecurity",
                            applicationContext.getBean("activeSecurity", Boolean.class));
                }
            } catch (Exception e) {
                // Version/machine info not available
            }

            return ResponseEntity.ok(configData);

        } catch (Exception e) {
            // Return basic config if there are any issues
            configData.put("error", "Unable to retrieve full configuration");
            return ResponseEntity.ok(configData);
        }
    }

    @GetMapping("/endpoint-enabled")
    public ResponseEntity<Boolean> isEndpointEnabled(
            @RequestParam(name = "endpoint") String endpoint) {
        boolean enabled = endpointConfiguration.isEndpointEnabled(endpoint);
        return ResponseEntity.ok(enabled);
    }

    @GetMapping("/endpoints-enabled")
    public ResponseEntity<Map<String, Boolean>> areEndpointsEnabled(
            @RequestParam(name = "endpoints") String endpoints) {
        Map<String, Boolean> result = new HashMap<>();
        String[] endpointArray = endpoints.split(",");
        for (String endpoint : endpointArray) {
            String trimmedEndpoint = endpoint.trim();
            result.put(trimmedEndpoint, endpointConfiguration.isEndpointEnabled(trimmedEndpoint));
        }
        return ResponseEntity.ok(result);
    }

    @GetMapping("/endpoints-availability")
    public ResponseEntity<Map<String, EndpointAvailability>> getEndpointAvailability(
            @RequestParam(name = "endpoints", required = false) List<String> endpoints) {
        Collection<String> toCheck =
                (endpoints == null || endpoints.isEmpty())
                        ? endpointConfiguration.getAllEndpoints()
                        : endpoints;
        Map<String, EndpointAvailability> result = new HashMap<>();
        for (String endpoint : toCheck) {
            String trimmedEndpoint = endpoint.trim();
            result.put(
                    trimmedEndpoint,
                    endpointConfiguration.getEndpointAvailability(trimmedEndpoint));
        }
        return ResponseEntity.ok(result);
    }

    @GetMapping("/group-enabled")
    public ResponseEntity<Boolean> isGroupEnabled(@RequestParam(name = "group") String group) {
        boolean enabled = endpointConfiguration.isGroupEnabled(group);
        return ResponseEntity.ok(enabled);
    }
}
