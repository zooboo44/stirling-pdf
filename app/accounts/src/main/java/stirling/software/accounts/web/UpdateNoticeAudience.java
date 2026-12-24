package stirling.software.accounts.web;

import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

import stirling.software.accounts.core.ConditionalOnLogin;
import stirling.software.accounts.core.CurrentAccount;
import stirling.software.common.configuration.interfaces.ShowAdminInterface;
import stirling.software.common.model.ApplicationProperties;

@Component
@ConditionalOnLogin
@RequiredArgsConstructor
class UpdateNoticeAudience implements ShowAdminInterface {

    private final ApplicationProperties properties;
    private final CurrentAccount currentAccount;

    /** Callers read this as "may the current user see update notices". */
    @Override
    public boolean getShowUpdateOnlyAdmins() {
        return !properties.getSystem().isShowUpdateOnlyAdmin() || currentAccount.isAdmin();
    }
}
