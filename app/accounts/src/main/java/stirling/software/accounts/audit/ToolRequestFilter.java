package stirling.software.accounts.audit;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import org.springframework.http.HttpStatus;

import jakarta.servlet.AsyncContext;
import jakarta.servlet.AsyncEvent;
import jakarta.servlet.AsyncListener;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import stirling.software.accounts.core.AccountEvent;
import stirling.software.accounts.core.AccountPrincipal;
import stirling.software.accounts.core.CurrentAccount;

/**
 * Records who asked for which tool, how it ended and how long it took. Looks at the request line
 * only: reading a parameter could consume the body.
 *
 * <p>Runs near the outside of the security chains, so it sees the requests they refuse, but inside
 * the filter that clears the security context, so it can still tell who was refused.
 *
 * <p>A request handled asynchronously is recorded when its response completes. A tool started as a
 * background job is recorded when the job is accepted.
 */
@Slf4j
@RequiredArgsConstructor
class ToolRequestFilter extends HttpFilter {

    static final String TOOL_REQUEST = "tool.request";

    private static final long serialVersionUID = 1L;
    private static final String CALL = ToolRequestFilter.class.getName() + ".call";

    private final transient ToolRoutes routes;
    private final transient CurrentAccount currentAccount;
    private final transient AuditLog auditLog;

    @Override
    protected void doFilter(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (request.getDispatcherType() == DispatcherType.REQUEST) {
            Optional<String> route = findRoute(request);
            if (route.isEmpty()) {
                chain.doFilter(request, response);
                return;
            }
            Call call = new Call(route.get(), request, response);
            request.setAttribute(CALL, call);
            try {
                run(call, request, response, chain);
            } finally {
                call.principal = currentAccount.principal().orElse(null);
                // Jetty does not report completion of a request that failed after its response
                // was committed, so a failure must be recorded here even if it is asynchronous.
                if (!call.async || call.failed) {
                    record(call);
                }
            }
        } else if (request.getDispatcherType() == DispatcherType.ASYNC
                && request.getAttribute(CALL) instanceof Call call) {
            try {
                run(call, request, response, chain);
            } finally {
                if (call.failed) {
                    record(call);
                }
            }
        } else {
            chain.doFilter(request, response);
        }
    }

    private Optional<String> findRoute(HttpServletRequest request) {
        try {
            return routes.find(request);
        } catch (RuntimeException e) {
            log.warn("Could not tell whether a request is for a tool; not recording it", e);
            return Optional.empty();
        }
    }

    private void run(
            Call call, HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        boolean completed = false;
        try {
            chain.doFilter(new AsyncAwareRequest(request, call), response);
            completed = true;
        } finally {
            if (!completed) {
                call.failed = true;
            }
        }
    }

    private void record(Call call) {
        if (!call.recorded.compareAndSet(false, true)) {
            return;
        }
        try {
            auditLog.addToolRequest(call.toEvent());
        } catch (RuntimeException e) {
            log.error("Could not record a tool request", e);
        }
    }

    /** One tool request, across all the dispatches that serve it. */
    private static final class Call {

        private final String route;
        private final String method;
        private final String clientIp;
        private final HttpServletResponse response;
        private final long startNanos = System.nanoTime();
        private final AtomicBoolean recorded = new AtomicBoolean();

        // Asynchronous requests move between threads.
        private volatile AccountPrincipal principal;
        private volatile boolean async;
        private volatile boolean failed;

        Call(String route, HttpServletRequest request, HttpServletResponse response) {
            this.route = route;
            this.method = request.getMethod();
            this.clientIp = request.getRemoteAddr();
            this.response = response;
        }

        AccountEvent toEvent() {
            int status = status();
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("method", method);
            details.put("status", status);
            details.put("durationMs", (System.nanoTime() - startNanos) / 1_000_000);
            details.put("via", via());
            boolean succeeded = !failed && status < HttpStatus.BAD_REQUEST.value();
            return new AccountEvent(
                    actor(),
                    TOOL_REQUEST,
                    route,
                    succeeded ? AccountEvent.Outcome.SUCCESS : AccountEvent.Outcome.FAILURE,
                    clientIp,
                    details);
        }

        // The container turns an exception into a 500 only after the filters have returned.
        private int status() {
            return failed && !response.isCommitted()
                    ? HttpStatus.INTERNAL_SERVER_ERROR.value()
                    : response.getStatus();
        }

        private String actor() {
            if (principal == null) {
                return AccountEvent.ANONYMOUS;
            }
            return principal.accountId() == null ? AccountEvent.SYSTEM : principal.username();
        }

        private String via() {
            if (principal == null) {
                return "none";
            }
            return switch (principal.via()) {
                case SESSION -> "session";
                case API_KEY -> "key";
                case LOOPBACK -> "internal";
            };
        }
    }

    /**
     * Listens from the moment asynchronous handling starts. Checking after the chain returns would
     * be too late: the work may be done by then, and the request no longer counts as asynchronous.
     */
    private final class AsyncAwareRequest extends HttpServletRequestWrapper {

        private final Call call;

        AsyncAwareRequest(HttpServletRequest request, Call call) {
            super(request);
            this.call = call;
        }

        @Override
        public AsyncContext startAsync() {
            return listenTo(super.startAsync());
        }

        @Override
        public AsyncContext startAsync(ServletRequest request, ServletResponse response) {
            return listenTo(super.startAsync(request, response));
        }

        private AsyncContext listenTo(AsyncContext context) {
            // Starting again from an asynchronous dispatch passes the listener on by itself.
            if (!call.async) {
                call.async = true;
                context.addListener(new CompletionListener(call));
            }
            return context;
        }
    }

    @RequiredArgsConstructor
    private final class CompletionListener implements AsyncListener {

        private final Call call;

        @Override
        public void onComplete(AsyncEvent event) {
            record(call);
        }

        @Override
        public void onError(AsyncEvent event) {
            call.failed = true;
        }

        /** Spring still answers a request that timed out, and that answer has a status. */
        @Override
        public void onTimeout(AsyncEvent event) {}

        // The container drops its listeners here.
        @Override
        public void onStartAsync(AsyncEvent event) {
            event.getAsyncContext().addListener(this);
        }
    }
}
