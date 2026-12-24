package stirling.software.accounts.audit;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.context.SecurityContextHolderFilter;

import stirling.software.accounts.core.ConditionalOnLogin;
import stirling.software.accounts.core.CurrentAccount;

@Configuration
@ConditionalOnLogin
class AuditConfiguration {

    /**
     * Spring Security applies this to every chain. The filter is not a bean, because the servlet
     * container would also run it outside the chains.
     */
    @Bean
    Customizer<HttpSecurity> toolRequestRecording(
            ToolRoutes routes, CurrentAccount currentAccount, AuditLog auditLog) {
        ToolRequestFilter filter = new ToolRequestFilter(routes, currentAccount, auditLog);
        return http -> http.addFilterAfter(filter, SecurityContextHolderFilter.class);
    }
}
