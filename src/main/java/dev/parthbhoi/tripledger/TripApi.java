package dev.parthbhoi.tripledger;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/trips")
class TripApi {
    record NewTrip(@NotBlank @Size(max = 60) String name,
                   @NotNull @Size(min = 2, max = 24) List<@NotBlank @Size(max = 32) String> members) {}
    record Expense(@NotBlank @Size(max = 80) String label,
                   @NotBlank @Size(max = 32) String payer,
                   @Min(1) @Max(100_000_000) long amountPaise,
                   @NotEmpty @Size(max = 24) List<@NotBlank @Size(max = 32) String> participants) {}
    record Repayment(@NotBlank @Size(max = 32) String from, @NotBlank @Size(max = 32) String to,
                     @Min(1) @Max(1_000_000_000_000L) long amountPaise) {}
    record TripName(long id, String name) {}
    record Item(long id, Instant recordedAt, String label, String payer, String recipient,
                long amountPaise, Map<String, Long> shares) {}
    record Snapshot(long id, String name, List<String> members, Ledger ledger, List<Item> entries) {}

    private final TripService service;

    TripApi(TripService service) { this.service = service; }

    @GetMapping
    List<TripName> list() { return service.list(); }

    @PostMapping(consumes = "application/json")
    @ResponseStatus(HttpStatus.CREATED)
    Snapshot create(@Valid @RequestBody NewTrip trip) { return service.create(trip); }

    @GetMapping("/{id}")
    Snapshot read(@PathVariable long id) { return service.read(id); }

    @PostMapping(path = "/{id}/expenses", consumes = "application/json")
    Snapshot add(@PathVariable long id, @RequestHeader("Idempotency-Key") UUID key,
                 @Valid @RequestBody Expense expense) {
        return service.addExpense(id, key, expense);
    }

    @PostMapping(path = "/{id}/repayments", consumes = "application/json")
    Snapshot record(@PathVariable long id, @RequestHeader("Idempotency-Key") UUID key,
                    @Valid @RequestBody Repayment repayment) {
        return service.recordPayment(id, key, repayment);
    }

    @DeleteMapping("/{id}/entries/{entryId}")
    Snapshot undo(@PathVariable long id, @PathVariable long entryId) {
        return service.undoLatest(id, entryId);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail invalid(MethodArgumentNotValidException ex) {
        var error = ex.getBindingResult().getFieldErrors().getFirst();
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                error.getField() + " " + error.getDefaultMessage());
    }
}
