package stirling.software.accounts.audit;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletResponse;

import lombok.RequiredArgsConstructor;

import stirling.software.accounts.core.AccountEvent;
import stirling.software.accounts.core.AuditRecord;
import stirling.software.accounts.core.AuditRecordRepository;
import stirling.software.accounts.core.ConditionalOnLogin;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * The parameters are read as text because the application answers a failed conversion with a 500.
 */
@RestController
@ConditionalOnLogin
@RequestMapping("/api/v1/accounts")
@RequiredArgsConstructor
class AuditController {

    static final int MAX_PAGE_SIZE = 200;
    static final int EXPORT_BATCH_SIZE = 1_000;

    // The id settles the order of records made at the same moment.
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "at", "id");

    private final AuditRecordRepository records;
    private final ObjectMapper objectMapper;

    record AuditPage(List<AuditItem> items, int page, int size, long total) {}

    /**
     * @param details a JSON object, empty when there is nothing to add
     */
    record AuditItem(
            UUID id,
            Instant at,
            String actor,
            String action,
            String target,
            AccountEvent.Outcome outcome,
            String clientIp,
            JsonNode details) {}

    /** The size in the answer is the one applied, which is at most {@link #MAX_PAGE_SIZE}. */
    @GetMapping("/audit")
    AuditPage list(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String actor,
            @RequestParam(required = false) String action,
            @RequestParam(defaultValue = "0") String page,
            @RequestParam(defaultValue = "50") String size) {
        AuditFilter filter = AuditFilter.parse(from, to, actor, action);
        int pageNumber = number("page", page, 0);
        int pageSize = Math.min(number("size", size, 1), MAX_PAGE_SIZE);
        if ((long) pageNumber * pageSize > Integer.MAX_VALUE) {
            throw AuditFilter.invalid("page is too large.");
        }
        Page<AuditRecord> found =
                records.findAll(
                        filter.toSpecification(),
                        PageRequest.of(pageNumber, pageSize, NEWEST_FIRST));
        return new AuditPage(
                found.stream().map(this::toItem).toList(),
                pageNumber,
                pageSize,
                found.getTotalElements());
    }

    private static int number(String name, String value, int min) {
        try {
            int number = Integer.parseInt(value.strip());
            if (number >= min) {
                return number;
            }
        } catch (NumberFormatException e) {
            // Reported below, like a number that is too small.
        }
        throw AuditFilter.invalid(name + " must be a whole number of at least " + min + ".");
    }

    private AuditItem toItem(AuditRecord entry) {
        String details = entry.getDetails();
        return new AuditItem(
                entry.getId(),
                entry.getAt(),
                entry.getActor(),
                entry.getAction(),
                entry.getTarget(),
                entry.getOutcome(),
                entry.getClientIp(),
                details == null ? objectMapper.createObjectNode() : objectMapper.readTree(details));
    }

    /** Holds one batch in memory and no database connection while the client reads. */
    @GetMapping("/audit.csv")
    void export(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String actor,
            @RequestParam(required = false) String action,
            HttpServletResponse response)
            throws IOException {
        Specification<AuditRecord> filter =
                AuditFilter.parse(from, to, actor, action).toSpecification();
        List<AuditRecord> batch = nextBatch(filter, null);

        response.setContentType("text/csv");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"audit.csv\"");
        PrintWriter out = response.getWriter();
        out.write(
                CsvRow.of(
                        "id", "at", "actor", "action", "target", "outcome", "clientIp", "details"));
        while (!batch.isEmpty()) {
            for (AuditRecord entry : batch) {
                out.write(toRow(entry));
            }
            // The writer hides a closed connection; without this the export would read on.
            if (out.checkError()) {
                throw new IOException("The client stopped reading the audit export");
            }
            batch =
                    batch.size() < EXPORT_BATCH_SIZE
                            ? List.of()
                            : nextBatch(filter, batch.getLast());
        }
    }

    /**
     * Continues below the last record rather than at an offset, so records added or removed
     * meanwhile neither repeat nor skip a row.
     */
    private List<AuditRecord> nextBatch(Specification<AuditRecord> filter, AuditRecord last) {
        Specification<AuditRecord> remaining = last == null ? filter : filter.and(after(last));
        return records.findBy(
                remaining, query -> query.sortBy(NEWEST_FIRST).limit(EXPORT_BATCH_SIZE).all());
    }

    // The first condition is implied by the second, but only the first can use the index on "at".
    private static Specification<AuditRecord> after(AuditRecord last) {
        return (root, query, builder) ->
                builder.and(
                        builder.lessThanOrEqualTo(root.get("at"), last.getAt()),
                        builder.or(
                                builder.lessThan(root.get("at"), last.getAt()),
                                builder.lessThan(root.get("id"), last.getId())));
    }

    private static String toRow(AuditRecord entry) {
        return CsvRow.of(
                entry.getId().toString(),
                entry.getAt().toString(),
                entry.getActor(),
                entry.getAction(),
                entry.getTarget(),
                entry.getOutcome().name(),
                entry.getClientIp(),
                entry.getDetails());
    }
}
