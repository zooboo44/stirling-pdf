package stirling.software.accounts.audit;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;

import jakarta.persistence.criteria.Predicate;

import stirling.software.accounts.core.AccountProblem;
import stirling.software.accounts.core.AuditRecord;
import stirling.software.accounts.core.Usernames;

/**
 * Which records to return. Null leaves a condition out.
 *
 * @param from inclusive
 * @param to exclusive, so consecutive ranges neither overlap nor leave a gap
 * @param actor a whole username, in any case
 * @param action a whole action name
 */
record AuditFilter(Instant from, Instant to, String actor, String action) {

    /**
     * Reads query parameters, treating blank ones as absent.
     *
     * @throws AccountProblem 400 if a time is not ISO-8601 or the range is reversed
     */
    static AuditFilter parse(String from, String to, String actor, String action) {
        AuditFilter filter =
                new AuditFilter(
                        instant("from", from), instant("to", to), text(actor), text(action));
        if (filter.from != null && filter.to != null && filter.from.isAfter(filter.to)) {
            throw invalid("from must not be later than to.");
        }
        return filter;
    }

    static AccountProblem invalid(String message) {
        return new AccountProblem(HttpStatus.BAD_REQUEST, "invalid_filter", message);
    }

    private static Instant instant(String name, String value) {
        String text = text(value);
        if (text == null) {
            return null;
        }
        try {
            return Instant.parse(text);
        } catch (DateTimeParseException e) {
            throw invalid(name + " must be an ISO-8601 instant such as 2026-01-31T00:00:00Z.");
        }
    }

    private static String text(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    Specification<AuditRecord> toSpecification() {
        return (root, query, builder) -> {
            List<Predicate> conditions = new ArrayList<>();
            if (from != null) {
                conditions.add(builder.greaterThanOrEqualTo(root.get("at"), from));
            }
            if (to != null) {
                conditions.add(builder.lessThan(root.get("at"), to));
            }
            if (actor != null) {
                conditions.add(
                        builder.equal(builder.lower(root.get("actor")), Usernames.key(actor)));
            }
            if (action != null) {
                conditions.add(builder.equal(root.get("action"), action));
            }
            return builder.and(conditions.toArray(Predicate[]::new));
        };
    }
}
