package stirling.software.common.model;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.annotation.PostConstruct;

import lombok.Data;
import lombok.ToString;
import lombok.extern.slf4j.Slf4j;

import stirling.software.common.configuration.InstallationPathConfig;
import stirling.software.common.configuration.YamlPropertySourceFactory;
import stirling.software.common.model.exception.UnsupportedProviderException;
import stirling.software.common.model.oauth2.GitHubProvider;
import stirling.software.common.model.oauth2.GoogleProvider;
import stirling.software.common.model.oauth2.KeycloakProvider;
import stirling.software.common.model.oauth2.Provider;
import stirling.software.common.service.SsrfProtectionService.SsrfProtectionLevel;
import stirling.software.common.util.ValidationUtils;

@Data
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@ConfigurationProperties(prefix = "")
public class ApplicationProperties {

    private Legal legal = new Legal();
    private Security security = new Security();
    private System system = new System();
    private Storage storage = new Storage();
    private Ui ui = new Ui();
    private Endpoints endpoints = new Endpoints();
    private Metrics metrics = new Metrics();
    private AutomaticallyGenerated automaticallyGenerated = new AutomaticallyGenerated();

    private Telegram telegram = new Telegram();

    private Premium premium = new Premium();

    private AutoPipeline autoPipeline = new AutoPipeline();
    private ProcessExecutor processExecutor = new ProcessExecutor();
    private InternalApi internalApi = new InternalApi();
    private Cluster cluster = new Cluster();
    private Policies policies = new Policies();

    @Bean
    public PropertySource<?> dynamicYamlPropertySource(ConfigurableEnvironment environment)
            throws IOException {
        String configPath = InstallationPathConfig.getSettingsPath();
        log.debug("Attempting to load settings from: {}", configPath);

        File file = new File(configPath);
        if (!file.exists()) {
            log.error("Warning: Settings file does not exist at: {}", configPath);
        }

        Resource resource = new FileSystemResource(configPath);
        if (!resource.exists()) {
            throw new FileNotFoundException("Settings file not found at: " + configPath);
        }

        EncodedResource encodedResource = new EncodedResource(resource);
        PropertySource<?> propertySource =
                new YamlPropertySourceFactory().createPropertySource(null, encodedResource);

        boolean saasActive = Arrays.asList(environment.getActiveProfiles()).contains("saas");
        if (saasActive) {
            // Saas-pinned values in application-saas.properties must beat settings.yml.
            environment.getPropertySources().addLast(propertySource);
        } else {
            environment.getPropertySources().addFirst(propertySource);
        }

        // Names only: values include secrets such as security.scimToken.
        log.debug(
                "Loaded property keys: {}",
                propertySource instanceof EnumerablePropertySource<?> keys
                        ? Arrays.toString(keys.getPropertyNames())
                        : propertySource.getName());

        return propertySource;
    }

    /**
     * Initialize fileUploadLimit from environment variables if not set in settings.yml. Supports
     * SYSTEMFILEUPLOADLIMIT (format: "100MB") and SYSTEM_MAXFILESIZE (format: "100" in MB).
     */
    @PostConstruct
    public void initializeFileUploadLimitFromEnv() {
        // Only override if fileUploadLimit is not already set in settings.yml
        if (system.getFileUploadLimit() == null || system.getFileUploadLimit().isEmpty()) {
            String fileUploadLimit = null;

            // Check SYSTEMFILEUPLOADLIMIT first (format: "100MB", "1GB", etc.)
            String systemFileUploadLimit = java.lang.System.getenv("SYSTEMFILEUPLOADLIMIT");
            if (systemFileUploadLimit != null && !systemFileUploadLimit.trim().isEmpty()) {
                fileUploadLimit = systemFileUploadLimit.trim();
                log.info("Setting fileUploadLimit from SYSTEMFILEUPLOADLIMIT: {}", fileUploadLimit);
            } else {
                // Check SYSTEM_MAXFILESIZE (format: number in MB, e.g., "100")
                String systemMaxFileSize = java.lang.System.getenv("SYSTEM_MAXFILESIZE");
                if (systemMaxFileSize != null && !systemMaxFileSize.trim().isEmpty()) {
                    try {
                        // Validate it's a number
                        long sizeInMB = Long.parseLong(systemMaxFileSize.trim());
                        if (sizeInMB > 0 && sizeInMB <= 999) {
                            fileUploadLimit = sizeInMB + "MB";
                            log.info(
                                    "Setting fileUploadLimit from SYSTEM_MAXFILESIZE: {}MB",
                                    sizeInMB);
                        } else {
                            log.warn(
                                    "SYSTEM_MAXFILESIZE value {} is out of valid range (1-999), ignoring",
                                    sizeInMB);
                        }
                    } catch (NumberFormatException e) {
                        log.warn(
                                "SYSTEM_MAXFILESIZE value '{}' is not a valid number, ignoring",
                                systemMaxFileSize);
                    }
                }
            }

            if (fileUploadLimit != null) {
                system.setFileUploadLimit(fileUploadLimit);
            }
        }
    }

    @Data
    public static class AutoPipeline {
        private String outputFolder;
        private FileReadiness fileReadiness = new FileReadiness();

        /**
         * Configuration for the {@link stirling.software.common.util.FileReadinessChecker}.
         * Controls how the pipeline determines whether a file is fully written and stable before
         * processing begins.
         */
        @Data
        public static class FileReadiness {
            /**
             * Master toggle. When {@code false} every readiness check is skipped and all files are
             * considered immediately ready (preserves legacy behaviour).
             */
            private boolean enabled = true;

            /**
             * How long (in milliseconds) a file must remain unmodified before it is considered
             * stable. Files modified more recently than this threshold are skipped and retried on
             * the next scan cycle. Default: 5 000 ms (5 seconds).
             */
            private long settleTimeMillis = 5000;

            /**
             * How long (in milliseconds) to pause between two consecutive file-size reads when
             * checking whether a file is still being written. If the size differs between the two
             * reads the file is considered unstable. This catches active copies on Linux/macOS
             * where advisory locking alone cannot detect a mid-copy file. Default: 500 ms.
             */
            private long sizeCheckDelayMillis = 500;

            /**
             * Optional list of file extensions (without the leading dot, case-insensitive) that are
             * allowed through the readiness check. An empty list means all extensions are accepted.
             * Example: {@code ["pdf", "tiff"]} will skip any file whose extension is not {@code
             * pdf} or {@code tiff}.
             */
            private List<String> allowedExtensions = new java.util.ArrayList<>();
        }
    }

    @Data
    public static class Policies {
        /**
         * Absolute directories that policy folder input sources and output sinks may read from or
         * write to. Empty (the default) disables folder access except to implicitly defined
         * folders, such as server storage folders (if enabled) and the pipeline watched folders.
         * Stirling's own config directory is always off-limits, and folder access is always
         * disabled in SaaS mode regardless of this list. Processing folders let every authenticated
         * user, not only team leaders, read and replace files under these roots.
         */
        private List<String> allowedFolderRoots = new java.util.ArrayList<>();

        /**
         * How many of one sweep's runs may execute at once; further runs queue, visible as pending.
         * A folder dispatched all at once piles up at the pipeline's slowest tool and nothing
         * visibly finishes until the end, so the cap keeps completions arriving steadily. The
         * default suits API-bound pipelines; turn it down for a heavyweight local engine, 0 =
         * unbounded.
         */
        private int sweepConcurrency = 6;

        /** How often (seconds) the schedule trigger checks for policies whose schedule is due. */
        private long scheduleSweepSeconds = 60;

        /**
         * Seconds between safety-net sweeps of server processing folders; minimum one second.
         * Placement sweeps the folder itself, so this only catches what this instance never saw.
         */
        private long storageFolderSweepSeconds = 60;

        /**
         * How often (seconds) the folder-watch trigger reconciles its watch registrations and
         * re-runs every folder-watch policy as a safety net for filesystem events that were missed
         * (NFS, bind mounts, inotify-queue overflow).
         */
        private long watchReconcileSeconds = 300;

        /**
         * How long (milliseconds) the folder-watch trigger keeps draining filesystem events after
         * the first, so a burst from a single file copy coalesces into one run instead of many.
         */
        private long watchQuietPeriodMs = 500;

        /**
         * SSE emitter timeout (milliseconds) for streamed runs; generous for long multi-step runs.
         */
        private long streamTimeoutMs = 1800000;

        /**
         * How long (minutes) a finished run's in-memory state is retained before eviction,
         * mirroring the job-result expiry so rich run state does not outlive the process. Active
         * and paused runs are kept regardless of age.
         */
        private int runExpiryMinutes = 30;

        /**
         * Most steps one pipeline or policy run may have, covering {@code
         * /api/v1/pipeline/handleData} as well as policies; 0 = unlimited.
         */
        private int maxSteps = 50;

        /**
         * Most files one step of a pipeline or policy run may produce before the run is aborted; 0
         * = unlimited. A step answering with a ZIP multiplies the files the next step is called on,
         * so without a cap a few split steps fan out into millions of tool calls.
         */
        private int maxFilesPerStep = 10000;

        /**
         * Whether a policy S3 source's custom endpoint may resolve to a loopback, link-local, or
         * private address. Off by default so a user-supplied endpoint cannot be pointed at internal
         * services (e.g. the cloud metadata address); enable for a self-hosted MinIO or other
         * in-network object store.
         */
        private boolean allowPrivateS3Endpoints = false;

        /**
         * Whether a network source's host (SFTP, FTP, or SMB) may resolve to a loopback,
         * link-local, or private address. Off by default so a connection cannot be pointed at
         * internal services; enable for an on-network file server (e.g. an internal SFTP drop or a
         * Samba share).
         */
        private boolean allowPrivateNetworkSources = false;

        /**
         * Hostnames (exact, case-insensitive) that a network source may use even when they resolve
         * to a private or local address and {@code allowPrivateNetworkSources} is off. Lets shared
         * infra allow one named on-prem file server without opening every internal host.
         */
        private List<String> allowedPrivateNetworkHosts = new java.util.ArrayList<>();

        /**
         * Whether an API/Purview/ConsignO integration's base URL may resolve to a loopback,
         * link-local, or private address. Off by default: unlike S3 connections, any user may
         * create one of these, so without this gate a user could point a connection at the cloud
         * metadata address and have the server fetch it for them. Enable only when integrations
         * genuinely live inside the network (e.g. an on-prem ConsignO or an internal API gateway).
         */
        private boolean allowPrivateApiEndpoints = false;

        /**
         * Whether administrators may define their own API integrations - a free-form base URL,
         * path, body and headers - as opposed to only using the built-in vendor presets (Purview,
         * ConsignO, S3). On by default, and admin-only regardless: a custom integration can point
         * the server at any host, so it is authoring power, not self-serve.
         *
         * <p>Turning this off stops new custom integrations being created or edited. Ones that
         * already exist keep running, because a policy that silently stopped calling out would be a
         * worse surprise than one that keeps working; disable the connection itself to stop it.
         */
        private boolean allowCustomApiIntegrations = true;

        private long webhookMaxBytes = 104857600L;
    }

    /** Cluster backplane config, bound under the top-level {@code cluster.*} prefix. */
    @Data
    public static class Cluster {

        /** Master switch. When {@code false} (default) the in-process backplane is wired. */
        private boolean enabled = false;

        /** Backplane implementation selector. Valid values: {@code inprocess} | {@code valkey}. */
        private String backplane = "inprocess";

        /**
         * {@code local} | {@code s3}. Distinct from {@code storage.provider} (persistent uploads);
         * shares the {@code storage.s3.*} credentials when set to {@code s3}.
         */
        private String artifactStore = "local";

        private Valkey valkey = new Valkey();
        private Node node = new Node();

        // A bare 'valkey:' key in settings.yml binds null; re-seed rather than hand one back.
        public Valkey getValkey() {
            if (valkey == null) {
                valkey = new Valkey();
            }
            return valkey;
        }

        private transient String cachedNodeId;
        private transient String cachedNodeName;

        public NodeRole resolvedRole() {
            if (node == null || node.getRole() == null) {
                return NodeRole.BOTH;
            }
            String value = node.getRole().trim().toUpperCase(Locale.ROOT);
            try {
                return NodeRole.valueOf(value);
            } catch (IllegalArgumentException ex) {
                return NodeRole.BOTH;
            }
        }

        public synchronized String resolvedNodeId() {
            if (node != null && node.getId() != null && !node.getId().isBlank()) {
                return node.getId();
            }
            if (cachedNodeId == null) {
                cachedNodeId = UUID.randomUUID().toString();
            }
            return cachedNodeId;
        }

        /**
         * Stable per-node label for CLIENT SETNAME: {@code cluster.node.id}, else hostname, else
         * {@link #resolvedNodeId()}. The first two survive a restart; the UUID fallback does not.
         */
        // No lock unlike resolvedNodeId: a hostname race recomputes the same value, not a new id.
        public String resolvedNodeName() {
            if (node != null && node.getId() != null && !node.getId().isBlank()) {
                return node.getId();
            }
            if (cachedNodeName == null) {
                cachedNodeName = localHostname();
            }
            return cachedNodeName != null ? cachedNodeName : resolvedNodeId();
        }

        /**
         * {@code HOSTNAME}, {@code COMPUTERNAME}, then the resolved local host name; null when none
         * is available. Never throws: hostname resolution depends on DNS, and a missing name must
         * never fail startup.
         */
        public static String localHostname() {
            String env = java.lang.System.getenv("HOSTNAME");
            if (env == null || env.isBlank()) {
                env = java.lang.System.getenv("COMPUTERNAME");
            }
            if (env != null && !env.isBlank()) {
                return env.trim();
            }
            try {
                String host = InetAddress.getLocalHost().getHostName();
                return host != null && !host.isBlank() ? host.trim() : null;
            } catch (Exception ex) {
                return null;
            }
        }

        public enum NodeRole {
            WEB,
            WORKER,
            BOTH
        }

        @Data
        public static class Valkey {
            /**
             * {@code redis://} or {@code rediss://} URL; read ONLY in standalone mode. Excluded
             * from toString because it can carry userinfo credentials.
             */
            @ToString.Exclude private String url = "";

            /**
             * {@code standalone} | {@code sentinel} | {@code cluster}; blank auto-resolves (see
             * {@link #resolvedMode()}). {@code url} is read only in standalone mode.
             */
            private String mode = "";

            /** Data-node username; overrides any userinfo in {@link #url}. */
            private String username = "";

            /** Data-node password; overrides any userinfo in {@link #url}. */
            @ToString.Exclude private String password = "";

            /** Valkey Cluster seed nodes as {@code host:port}. Read only when mode is cluster. */
            private List<String> nodes = new ArrayList<>();

            /** Max MOVED/ASK redirects the cluster client follows before failing a command. */
            private int maxRedirects = 3;

            /**
             * Periodic cluster topology refresh interval in milliseconds. Adaptive refresh on
             * MOVED/ASK/reconnect is always on; this is the backstop when no redirect is seen.
             */
            private long topologyRefreshMs = 30000;

            /**
             * CLIENT SETNAME applied to every connection so Valkey monitoring can attribute load to
             * a node. Blank (default) = {@code stirling-} + {@code Cluster.resolvedNodeName()}.
             */
            private String clientName = "";

            /**
             * Per-command timeout in milliseconds. Bounds every backplane call so a slow or
             * partitioned Valkey cannot stall request threads.
             */
            private long commandTimeoutMs = 2000;

            private Sentinel sentinel = new Sentinel();
            private Tls tls = new Tls();
            private Pool pool = new Pool();

            // A bare 'sentinel:'/'tls:'/'pool:'/'nodes:' key in settings.yml binds null. Re-seed
            // the default here so no call site has to guard, and none can forget to.
            public Sentinel getSentinel() {
                if (sentinel == null) {
                    sentinel = new Sentinel();
                }
                return sentinel;
            }

            public Tls getTls() {
                if (tls == null) {
                    tls = new Tls();
                }
                return tls;
            }

            public Pool getPool() {
                if (pool == null) {
                    pool = new Pool();
                }
                return pool;
            }

            public List<String> getNodes() {
                if (nodes == null) {
                    nodes = new ArrayList<>();
                }
                return nodes;
            }

            /**
             * Explicit {@link #mode} wins; blank infers SENTINEL from sentinel.master, CLUSTER from
             * nodes, else STANDALONE, and throws when both are set (ambiguous).
             */
            public ValkeyMode resolvedMode() {
                if (mode != null && !mode.isBlank()) {
                    try {
                        return ValkeyMode.valueOf(mode.trim().toUpperCase(Locale.ROOT));
                    } catch (IllegalArgumentException ex) {
                        throw new IllegalStateException(
                                "cluster.valkey.mode has unknown value '"
                                        + mode
                                        + "'. Valid values: standalone | sentinel | cluster.",
                                ex);
                    }
                }
                String master = getSentinel().getMaster();
                boolean sentinelConfigured = master != null && !master.isBlank();
                boolean clusterConfigured = !getNodes().isEmpty();
                if (sentinelConfigured && clusterConfigured) {
                    throw new IllegalStateException(
                            "cluster.valkey.mode is not set but both"
                                    + " cluster.valkey.sentinel.master and cluster.valkey.nodes are"
                                    + " configured. Set cluster.valkey.mode explicitly to"
                                    + " 'sentinel' or 'cluster'.");
                }
                if (sentinelConfigured) {
                    return ValkeyMode.SENTINEL;
                }
                if (clusterConfigured) {
                    return ValkeyMode.CLUSTER;
                }
                return ValkeyMode.STANDALONE;
            }

            public enum ValkeyMode {
                STANDALONE,
                SENTINEL,
                CLUSTER
            }

            @Data
            public static class Sentinel {
                /** Monitored primary name, i.e. the name in {@code sentinel monitor <name> ...}. */
                private String master = "";

                /** Sentinel endpoints as {@code host:port}; sentinel's default port is 26379. */
                private List<String> nodes = new ArrayList<>();

                /** Username for the SENTINEL connections. Separate from the data-node username. */
                private String username = "";

                /**
                 * Password for the SENTINEL connections. Separate from the data-node password -
                 * setting only {@code cluster.valkey.password} does NOT authenticate to sentinels.
                 */
                @ToString.Exclude private String password = "";

                // A bare 'nodes:' key binds null.
                public List<String> getNodes() {
                    if (nodes == null) {
                        nodes = new ArrayList<>();
                    }
                    return nodes;
                }
            }

            @Data
            public static class Tls {
                /**
                 * Force TLS. Required in sentinel/cluster mode, which have no {@code rediss://} URL
                 * to carry the scheme; in standalone it is OR-ed with the scheme, never overridden.
                 */
                private boolean enabled = false;

                /**
                 * When {@code true}, skip Valkey/Redis TLS certificate verification (dev/test
                 * only). Leave {@code false} in production.
                 */
                private boolean skipCertVerification = false;
            }

            @Data
            public static class Pool {
                /**
                 * Pooling for dedicated connections. Backplane traffic multiplexes over the shared
                 * native connection, so the pool backs only that one connection today.
                 */
                private boolean enabled = true;

                /**
                 * Max pooled connections; at least 2, one is held by the shared native connection.
                 * Headroom for a future dedicated path - raising it changes no current throughput.
                 */
                private int maxActive = 16;

                /** Max idle connections kept in the pool. Keep equal to maxActive. */
                private int maxIdle = 16;

                /**
                 * Connections kept warm. Default 0: backplane traffic runs on the shared native
                 * connection, so warm pooled sockets would idle unused on every node.
                 */
                private int minIdle = 0;

                /**
                 * Max wait for a pooled connection. Never 0/negative: negative blocks forever and
                 * defeats commandTimeoutMs, 0 fails the borrow instantly once the pool is drained.
                 */
                private long maxWaitMillis = 2000;

                /** Idle-evictor interval. minIdle is only honoured while the evictor runs. */
                private long timeBetweenEvictionRunsMillis = 30000;

                /**
                 * Validate on borrow. Cheap (no round trip - Lettuce checks isOpen) but it only
                 * rejects explicitly closed connections; a disconnected, reconnecting one is open.
                 */
                private boolean testOnBorrow = true;
            }
        }

        @Data
        public static class Node {
            /** Optional explicit node id. Blank = auto-generated UUID at startup. */
            private String id = "";

            /** {@code web} | {@code worker} | {@code both}. */
            private String role = "both";

            /**
             * Internal cluster address advertised in the instance registry (host:port). Blank =
             * derived at startup.
             */
            private String internalAddress = "";

            /** {@code http} | {@code https} - scheme used when peers call this node. */
            private String scheme = "http";

            /** Heartbeat publish interval for the instance registry, in milliseconds. */
            private long heartbeatIntervalMs = 5000;
        }
    }

    /**
     * HTTP timeouts for loopback calls to internal Stirling API endpoints, used by the AI workflow
     * executor and the pipeline processor. A bounded read timeout prevents a hung tool (e.g. an
     * infinite loop in a PDF processing service) from stalling the entire chat workflow forever.
     * Tools that legitimately need longer than the read timeout should be invoked through the async
     * job executor instead of synchronously.
     */
    @Data
    public static class InternalApi {
        private int connectTimeoutSeconds = 10;
        private int readTimeoutSeconds = 300;
    }

    @Data
    public static class Legal {
        private String termsAndConditions;
        private String privacyPolicy;
        private String accessibilityStatement;
        private String cookiePolicy;
        private String impressum;
        private LoginAgreement loginAgreement = new LoginAgreement();

        @Data
        public static class LoginAgreement {
            private boolean enabled = false;
            private boolean showInAnonymousMode = true;
            private String fallbackText = "";
        }
    }

    @Data
    public static class Security {
        private boolean enableLogin;
        private boolean honorOwnerPasswords = true;
        private boolean blockSignedPdfEdits = false;
        private InitialLogin initialLogin = new InitialLogin();
        private OAUTH2 oauth2 = new OAUTH2();
        private int loginAttemptCount;
        private long loginResetTimeMinutes;
        // Days to keep the audit log; 0 or less keeps it forever.
        private int auditRetentionDays = 90;
        private String loginMethod = "all";
        private String customGlobalAPIKey;
        private Validation validation = new Validation();
        private Timestamp timestamp = new Timestamp();
        private String xFrameOptions = "DENY";

        public enum LoginMethods {
            ALL("all"),
            NORMAL("normal"),
            OAUTH2("oauth2");

            private String method;

            LoginMethods(String method) {
                this.method = method;
            }

            @Override
            public String toString() {
                return method;
            }
        }

        public boolean isUserPass() {
            return (loginMethod.equalsIgnoreCase(LoginMethods.NORMAL.toString())
                    || loginMethod.equalsIgnoreCase(LoginMethods.ALL.toString()));
        }

        public boolean isOauth2Active() {
            return (oauth2 != null
                    && oauth2.getEnabled()
                    && (loginMethod.equalsIgnoreCase(LoginMethods.OAUTH2.toString())
                            || loginMethod.equalsIgnoreCase(LoginMethods.ALL.toString())));
        }

        @Data
        public static class InitialLogin {
            private String username;
            @ToString.Exclude private String password;
        }

        @Data
        public static class OAUTH2 {
            private Boolean enabled = false;
            private String issuer;
            private String clientId;
            @ToString.Exclude private String clientSecret;
            private Boolean autoCreateUser = true;
            private Boolean blockRegistration = false;
            private String useAsUsername;
            private Collection<String> scopes = new ArrayList<>();
            private String provider;
            private Client client = new Client();

            // Opt-in public URL for OAuth2 callbacks; blank keeps building them from each request.
            private String redirectBaseUrl;

            /**
             * When true, the OAuth2/OIDC login flow logs the full set of ID token and UserInfo
             * claims at INFO level (and again at ERROR level if the username attribute cannot be
             * resolved). Used to diagnose provider misconfiguration (for example ADFS not returning
             * an {@code email} claim). WARNING: writes PII (sub, email, name) to application logs.
             * Leave disabled in production; enable only while actively troubleshooting and disable
             * again afterwards.
             */
            private Boolean debugLogging = false;

            public void setScopes(String scopes) {
                List<String> scopesList =
                        Arrays.stream(scopes.split(",")).map(String::trim).toList();
                this.scopes.addAll(scopesList);
            }

            protected boolean isValid(String value, String name) {
                return value != null && !value.trim().isEmpty();
            }

            protected boolean isValid(Collection<String> value, String name) {
                return value != null && !value.isEmpty();
            }

            public boolean isSettingsValid() {
                return !ValidationUtils.isStringEmpty(this.issuer)
                        && !ValidationUtils.isStringEmpty(this.clientId)
                        && !ValidationUtils.isStringEmpty(this.clientSecret)
                        && !ValidationUtils.isCollectionEmpty(this.scopes)
                        && !ValidationUtils.isStringEmpty(this.useAsUsername);
            }

            @Data
            public static class Client {
                private GoogleProvider google = new GoogleProvider();
                private GitHubProvider github = new GitHubProvider();
                private KeycloakProvider keycloak = new KeycloakProvider();

                public Provider get(String registrationId) throws UnsupportedProviderException {
                    return switch (registrationId.toLowerCase(Locale.ROOT)) {
                        case "google" -> getGoogle();
                        case "github" -> getGithub();
                        case "keycloak" -> getKeycloak();
                        default ->
                                throw new UnsupportedProviderException(
                                        "Logout from the provider "
                                                + registrationId
                                                + " is not supported. Report it at"
                                                + " https://github.com/Stirling-Tools/Stirling-PDF/issues");
                    };
                }
            }
        }

        @Data
        public static class Validation {
            private Trust trust = new Trust();
            private boolean allowAIA = false;
            private Aatl aatl = new Aatl();
            private Eutl eutl = new Eutl();
            private Revocation revocation = new Revocation();

            @Data
            public static class Trust {
                private boolean serverAsAnchor = true;
                private boolean useSystemTrust = true;
                private Boolean useOSTrust;
                private boolean useMozillaBundle = true;
                private boolean useAATL = false;
                private boolean useEUTL = false;

                /**
                 * {@code useOSTrust}, where null means on in the desktop app and off on a server.
                 */
                public boolean trustsOSRoots() {
                    return useOSTrust != null
                            ? useOSTrust
                            : Boolean.getBoolean("STIRLING_PDF_TAURI_MODE");
                }
            }

            @Data
            public static class Aatl {
                private String url = "https://trustlist.adobe.com/tl.pdf";
            }

            @Data
            public static class Eutl {
                private String lotlUrl = "https://ec.europa.eu/tools/lotl/eu-lotl.xml";
                private boolean acceptTransitional = false;
            }

            @Data
            public static class Revocation {
                private String mode = "none";
                private boolean hardFail = false;
            }
        }

        @Data
        public static class Timestamp {
            private String defaultTsaUrl = "http://timestamp.digicert.com";
            private List<String> customTsaUrls = new ArrayList<>();
        }
    }

    @Data
    public static class System {
        private String defaultLocale;
        private boolean googlevisibility;
        private boolean showUpdate = true;
        private boolean showUpdateOnlyAdmin = true;
        private boolean showSettingsWhenNoLogin = true;
        private boolean customHTMLFiles;
        private String tessdataDir;
        private boolean enableAlphaFunctionality;
        private Boolean enableAnalytics;
        // True when absent: older and read-only settings files belong to servers already set up.
        private boolean setupCompleted = true;
        private Boolean enablePosthog;
        private Boolean enableScarf;
        private Boolean enableDesktopInstallSlide = true;
        private boolean enableEasterEggs = true;
        private boolean enableFeedback = true;
        private String logFormat = "text";
        private Datasource datasource;
        private boolean disableSanitize;
        private int maxDPI = 500;
        private int maxPdfaConversionPages = 20_000;
        private int maxImageMegapixels;
        private boolean enableUrlToPDF;
        private Html html = new Html();
        private CustomPaths customPaths = new CustomPaths();
        private String fileUploadLimit;
        private TempFileManagement tempFileManagement = new TempFileManagement();
        private List<String> corsAllowedOrigins = new ArrayList<>();
        private String backendUrl; // Backend base URL for SAML/OAuth/API callbacks (e.g.
        // 'http://localhost:8080', 'https://api.example.com'). Required for
        // SSO.
        private String frontendUrl; // Frontend URL for invite email links (e.g.

        // 'https://app.example.com'). If not set, falls back to backendUrl.
        private boolean enableMobileScanner = true; // Enable mobile phone QR code upload feature
        private boolean enableMobileSignature =
                true; // Enable drawing signatures on a phone via QR code
        private MobileScannerSettings mobileScannerSettings = new MobileScannerSettings();
        private ServerCertificate serverCertificate = new ServerCertificate();

        @Data
        public static class MobileScannerSettings {
            private boolean convertToPdf = true; // Whether to automatically convert images to PDF
            private String imageResolution = "full"; // Options: "full", "reduced"
            private String pageFormat = "A4"; // Options: "keep", "A4", "letter"
            private boolean stretchToFit = false; // Whether to stretch image to fill page
        }

        @Data
        public static class ServerCertificate {
            private boolean enabled =
                    true; // Enable server-side "Sign with Stirling-PDF" certificate
            private String organizationName = "Stirling PDF Inc";
            private int validity = 365; // Certificate validity in days
            private boolean regenerateOnStartup =
                    false; // Generate a new certificate on each startup
        }

        public boolean isAnalyticsEnabled() {
            return this.enableAnalytics != null && this.enableAnalytics;
        }

        public boolean isPosthogEnabled() {
            // Treat null as enabled when analytics is enabled
            return this.isAnalyticsEnabled() && (this.enablePosthog == null || this.enablePosthog);
        }

        public boolean isScarfEnabled() {
            // Treat null as enabled when analytics is enabled
            return this.isAnalyticsEnabled() && (this.enableScarf == null || this.enableScarf);
        }
    }

    @Data
    public static class Storage {
        private boolean enabled = true;
        private Local local = new Local();

        @Data
        public static class Local {
            private String basePath = InstallationPathConfig.getPath() + "storage";
        }
    }

    @Data
    public static class CustomPaths {
        private Pipeline pipeline = new Pipeline();
        private Operations operations = new Operations();

        @Data
        public static class Pipeline {
            private String pipelineDir;
            private String watchedFoldersDir;
            private List<String> watchedFoldersDirs = new ArrayList<>();
            private String finishedFoldersDir;
            private String webUIConfigsDir;
        }

        @Data
        public static class Operations {
            private String ocrmypdf;
        }
    }

    @Data
    public static class TempFileManagement {
        @JsonProperty("baseTmpDir")
        private String baseTmpDir = "";

        private String systemTempDir = "";
        private String prefix = "stirling-pdf-";
        private long cleanupIntervalMinutes = 30;
        private boolean startupCleanup = true;
        private boolean cleanupSystemTemp = false;

        @JsonIgnore
        public String getBaseTmpDir() {
            if (baseTmpDir != null && !baseTmpDir.isEmpty()) {
                return baseTmpDir;
            }
            String tmp = java.lang.System.getProperty("java.io.tmpdir");
            return new File(tmp, "stirling-pdf").getPath();
        }
    }

    @Data
    public static class Html {
        private UrlSecurity urlSecurity = new UrlSecurity();

        @Data
        public static class UrlSecurity {
            private boolean enabled = true;
            private SsrfProtectionLevel level = SsrfProtectionLevel.MEDIUM; // MAX, MEDIUM, OFF
            private List<String> allowedDomains = new ArrayList<>();
            private List<String> blockedDomains = new ArrayList<>();
            private List<String> internalTlds =
                    Arrays.asList(".local", ".internal", ".corp", ".home");
            private boolean blockPrivateNetworks = true;
            private boolean blockLocalhost = true;
            private boolean blockLinkLocal = true;
            private boolean blockCloudMetadata = true;
        }
    }

    @Data
    public static class Datasource {
        private boolean enableCustomDatabase;
        private String customDatabaseUrl;
        private String type;
        private String hostName;
        private Integer port;
        private String name;
        private String username;
        @ToString.Exclude private String password;
    }

    public enum Driver {
        H2("h2"),
        POSTGRESQL("postgresql"),
        ORACLE("oracle"),
        MYSQL("mysql");

        private final String driverName;

        Driver(String driverName) {
            this.driverName = driverName;
        }

        @Override
        public String toString() {
            return """
            Driver {
              driverName='%s'
            }
            """
                    .formatted(driverName);
        }
    }

    @Data
    public static class Ui {
        private String appNameNavbar;
        private List<String> languages;
        // Options: "sidebar" (default) or "fullscreen"
        private String defaultToolPanelMode = "sidebar";
        // Options: "tools" (default), "read", or "automate"
        private String defaultStartupView = "tools";
        private boolean defaultHideUnavailableTools = false;
        private boolean defaultHideUnavailableConversions = false;
        private HideDisabledTools hideDisabledTools = new HideDisabledTools();

        public String getAppNameNavbar() {
            return appNameNavbar != null && !appNameNavbar.trim().isEmpty() ? appNameNavbar : null;
        }

        public String getDefaultToolPanelMode() {
            if ("fullscreen".equalsIgnoreCase(defaultToolPanelMode)) {
                return "fullscreen";
            }
            return "sidebar";
        }

        public String getDefaultStartupView() {
            if ("read".equalsIgnoreCase(defaultStartupView)) {
                return "read";
            }
            if ("automate".equalsIgnoreCase(defaultStartupView)) {
                return "automate";
            }
            return "tools";
        }

        @Data
        public static class HideDisabledTools {
            private boolean googleDrive = false;
            private boolean mobileQRScanner = false;
        }
    }

    @Data
    public static class Endpoints {
        private List<String> toRemove;
        private List<String> groupsToRemove;
    }

    @Data
    public static class Metrics {
        private boolean enabled = true;
    }

    @Data
    public static class AutomaticallyGenerated {
        @ToString.Exclude private String key;
        private String UUID;
        private String appVersion;
        private Boolean isNewServer;
    }

    /**
     * Telegram bot configuration properties.
     *
     * @since 2.2.x
     */
    @Data
    public static class Telegram {
        private Boolean enabled = false;
        @ToString.Exclude private String botToken;
        private String botUsername;
        private String pipelineInboxFolder = "telegram";
        private Boolean customFolderSuffix = true;
        private Boolean enableAllowUserIDs = true;
        private List<Long> allowUserIDs = new ArrayList<>();
        private Boolean enableAllowChannelIDs = true;
        private List<Long> allowChannelIDs = new ArrayList<>();
        private long processingTimeoutSeconds = 180;
        private long pollingIntervalMillis = 2000;
        private Feedback feedback = new Feedback();

        /**
         * Configuration for feedback messages sent by the Telegram bot.
         *
         * @since 2.2.x
         */
        @Data
        public static class Feedback {
            private Channel channel = new Channel();
            private User user = new User();

            /**
             * Channel-specific feedback settings.
             *
             * @since 2.2.x
             */
            @Data
            public static class Channel {
                /**
                 * Set to {@code false} to hide/suppress "no valid document" feedback messages to
                 * the channel (to avoid spam).
                 */
                private Boolean noValidDocument = true;

                /**
                 * Set to {@code false} to hide/suppress generic error feedback messages to the
                 * channel (to avoid spam).
                 */
                private Boolean errorMessage = true;

                /**
                 * Set to {@code false} to hide/suppress processing error feedback messages to the
                 * channel (to avoid spam).
                 */
                private Boolean errorProcessing = true;

                /**
                 * Set to {@code false} to hide/suppress "processing" feedback messages to the
                 * channel (to avoid spam).
                 */
                private Boolean processing = true;
            }

            /**
             * User-specific feedback settings.
             *
             * @since 2.2.x
             */
            @Data
            public static class User {
                /**
                 * Set to {@code false} to hide/suppress "no valid document" feedback messages to
                 * users (to avoid spam).
                 */
                private Boolean noValidDocument = true;

                /**
                 * Set to {@code false} to hide/suppress generic error feedback messages to users
                 * (to avoid spam).
                 */
                private Boolean errorMessage = true;

                /**
                 * Set to {@code false} to hide/suppress processing error feedback messages to users
                 * (to avoid spam).
                 */
                private Boolean errorProcessing = true;

                /**
                 * Set to {@code false} to hide/suppress "processing" feedback messages to users (to
                 * avoid spam).
                 */
                private Boolean processing = true;
            }
        }
    }

    @Data
    public static class Premium {
        private ProFeatures proFeatures = new ProFeatures();

        @Data
        public static class ProFeatures {
            private boolean database;
            private CustomMetadata customMetadata = new CustomMetadata();
            private GoogleDrive googleDrive = new GoogleDrive();
            private Microsoft microsoft = new Microsoft();

            @Data
            public static class GoogleDrive {
                private boolean enabled = false;
                private String clientId = "";
                private String apiKey = "";
                private String appId = "";
                @ToString.Exclude private String clientSecret = "";
                private boolean allowAccountConnections = true;
                private String accountScope = "drive";

                private static final Set<String> ACCOUNT_SCOPES =
                        Set.of("drive", "drive.file", "drive.readonly");

                public boolean accountConnectionsReady() {
                    return enabled
                            && allowAccountConnections
                            && !clientId.isBlank()
                            && !clientSecret.isBlank()
                            && validAccountScope() != null;
                }

                /** The trimmed {@code accountScope}, or null when it is not a Drive scope. */
                public String validAccountScope() {
                    String scope = accountScope == null ? "" : accountScope.trim();
                    return ACCOUNT_SCOPES.contains(scope) ? scope : null;
                }
            }

            @Data
            public static class Microsoft {
                private boolean enabled = false;
                private String clientId = "";
                private String tenant = "common";
                @ToString.Exclude private String clientSecret = "";
                private boolean allowAccountConnections = true;
                private boolean allowEditorSaves = true;
                private RightsManagement rightsManagement = new RightsManagement();

                public boolean accountConnectionsReady() {
                    return enabled
                            && allowAccountConnections
                            && !clientId.isBlank()
                            && !clientSecret.isBlank();
                }

                /**
                 * Every Purview protection code path is gated on this; off must behave as if
                 * absent.
                 */
                public boolean rightsManagementEnabled() {
                    return enabled && rightsManagement.isEnabled();
                }

                @Data
                public static class RightsManagement {
                    private boolean enabled = false;
                    private String helperPath = "/opt/stirling-mip/bin/stirling-mip";
                }
            }

            @Data
            public static class CustomMetadata {
                private boolean autoUpdateMetadata;
                private String author;
                private String creator;
                private String producer;

                public String getCreator() {
                    return creator == null || creator.trim().isEmpty() ? "Stirling-PDF" : creator;
                }

                public String getProducer() {
                    return producer == null || producer.trim().isEmpty()
                            ? "Stirling-PDF"
                            : producer;
                }
            }
        }
    }

    @Data
    public static class ProcessExecutor {
        private SessionLimit sessionLimit = new SessionLimit();
        private TimeoutMinutes timeoutMinutes = new TimeoutMinutes();

        @Data
        public static class SessionLimit {
            private int pythonOpenCvSessionLimit;
            private int installAppSessionLimit;
            private int qpdfSessionLimit;
            private int tesseractSessionLimit;
            private int ghostscriptSessionLimit;
            private int ocrMyPdfSessionLimit;
            private int ffmpegSessionLimit;
            private int officeConvertSessionLimit;

            public int getQpdfSessionLimit() {
                return qpdfSessionLimit > 0 ? qpdfSessionLimit : 2;
            }

            public int getTesseractSessionLimit() {
                return tesseractSessionLimit > 0 ? tesseractSessionLimit : 1;
            }

            public int getPythonOpenCvSessionLimit() {
                return pythonOpenCvSessionLimit > 0 ? pythonOpenCvSessionLimit : 8;
            }

            public int getInstallAppSessionLimit() {
                return installAppSessionLimit > 0 ? installAppSessionLimit : 1;
            }

            public int getGhostscriptSessionLimit() {
                return ghostscriptSessionLimit > 0 ? ghostscriptSessionLimit : 8;
            }

            public int getOcrMyPdfSessionLimit() {
                return ocrMyPdfSessionLimit > 0 ? ocrMyPdfSessionLimit : 2;
            }

            public int getFfmpegSessionLimit() {
                return ffmpegSessionLimit > 0 ? ffmpegSessionLimit : 2;
            }
        }

        @Data
        public static class TimeoutMinutes {
            private long officeConvertTimeoutMinutes;

            @JsonProperty("pythonOpenCvtimeoutMinutes")
            private long pythonOpenCvTimeoutMinutes;

            @JsonProperty("installApptimeoutMinutes")
            private long installAppTimeoutMinutes;

            private long tesseractTimeoutMinutes;
            private long qpdfTimeoutMinutes;
            private long ghostscriptTimeoutMinutes;
            private long ocrMyPdfTimeoutMinutes;
            private long ffmpegTimeoutMinutes;

            public long getTesseractTimeoutMinutes() {
                return tesseractTimeoutMinutes > 0 ? tesseractTimeoutMinutes : 30;
            }

            public long getQpdfTimeoutMinutes() {
                return qpdfTimeoutMinutes > 0 ? qpdfTimeoutMinutes : 30;
            }

            public long getOfficeConvertTimeoutMinutes() {
                return officeConvertTimeoutMinutes > 0 ? officeConvertTimeoutMinutes : 30;
            }

            public long getPythonOpenCvTimeoutMinutes() {
                return pythonOpenCvTimeoutMinutes > 0 ? pythonOpenCvTimeoutMinutes : 30;
            }

            public long getInstallAppTimeoutMinutes() {
                return installAppTimeoutMinutes > 0 ? installAppTimeoutMinutes : 60;
            }

            public long getGhostscriptTimeoutMinutes() {
                return ghostscriptTimeoutMinutes > 0 ? ghostscriptTimeoutMinutes : 30;
            }

            public long getOcrMyPdfTimeoutMinutes() {
                return ocrMyPdfTimeoutMinutes > 0 ? ocrMyPdfTimeoutMinutes : 30;
            }

            public long getFfmpegTimeoutMinutes() {
                return ffmpegTimeoutMinutes > 0 ? ffmpegTimeoutMinutes : 30;
            }
        }
    }
}
