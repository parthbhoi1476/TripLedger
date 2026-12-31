package dev.parthbhoi.tripledger;

import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static dev.parthbhoi.tripledger.TripApi.*;
import static org.springframework.http.HttpStatus.*;

@Service
@Transactional
class TripService {
    private final TripRepository trips;
    private final EntryRepository entries;

    TripService(TripRepository trips, EntryRepository entries) {
        this.trips = trips;
        this.entries = entries;
    }

    @Transactional(readOnly = true)
    List<TripName> list() {
        return trips.findAllByOrderByIdDesc().stream().map(t -> new TripName(t.id(), t.name())).toList();
    }

    Snapshot create(NewTrip input) {
        List<String> members = input.members().stream().map(String::strip).toList();
        if (members.stream().map(s -> s.toLowerCase(Locale.ROOT)).distinct().count() != members.size()) {
            throw new ResponseStatusException(BAD_REQUEST, "Give each person a distinct name.");
        }
        Trip trip = trips.save(new Trip(input.name().strip(), members));
        return snapshot(trip);
    }

    @Transactional(readOnly = true)
    Snapshot read(long id) {
        return snapshot(trips.findById(id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Trip not found.")));
    }

    Snapshot addExpense(long id, UUID key, Expense request) {
        Trip trip = lock(id);
        List<String> members = trip.members();
        List<String> split = members.stream().filter(request.participants()::contains).toList();
        if (!members.contains(request.payer()) || request.participants().size() != split.size()) {
            throw new ResponseStatusException(BAD_REQUEST, "Choose trip members once each.");
        }
        return append(trip, key, new Posting(request.label().strip(), request.payer(), null, request.amountPaise(), split));
    }

    Snapshot recordPayment(long id, UUID key, Repayment request) {
        Trip trip = lock(id);
        if (request.from().equals(request.to()) || !trip.members().containsAll(List.of(request.from(), request.to()))) {
            throw new ResponseStatusException(BAD_REQUEST, "Choose two different trip members.");
        }
        return append(trip, key, new Posting("Repayment", request.from(), request.to(), request.amountPaise(), List.of()));
    }

    private Snapshot append(Trip trip, UUID key, Posting posting) {
        // Check retries before validating the current balance. A successful payment changes it.
        var previous = entries.findByTripIdAndRequestId(trip.id(), key);
        if (previous.isPresent()) {
            if (!previous.get().posting().equals(posting)) {
                throw new ResponseStatusException(CONFLICT, "This request key was used for another entry.");
            }
            return snapshot(trip);
        }

        if (posting.repayment()) {
            var balances = snapshot(trip).ledger().balances();
            long limit = Math.min(-balances.get(posting.payer()), balances.get(posting.recipient()));
            if (posting.amountPaise() > limit) {
                throw new ResponseStatusException(CONFLICT, "Payment exceeds the open balance. Refresh the trip.");
            }
        }
        entries.save(new LedgerEntry(trip.id(), key, posting));
        return snapshot(trip);
    }

    Snapshot undoLatest(long id, long entryId) {
        Trip trip = lock(id);
        var active = entries.findByTripIdAndUndoneFalseOrderByIdDesc(id);
        // Earlier changes could invalidate subsequent payments. Remove only the current head.
        if (active.isEmpty() || active.getFirst().id() != entryId) {
            throw new ResponseStatusException(CONFLICT, "Only the latest entry can be undone. Refresh the trip.");
        }
        active.getFirst().undo();
        return snapshot(trip);
    }

    private Trip lock(long id) {
        // Serialize all changes to one trip while unrelated trips can proceed independently.
        return trips.lockById(id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Trip not found."));
    }

    private Snapshot snapshot(Trip trip) {
        List<LedgerEntry> active = entries.findByTripIdAndUndoneFalseOrderByIdDesc(trip.id());
        var postings = active.stream().map(LedgerEntry::posting).toList();
        var ledger = Ledger.calculate(trip.members(), postings);
        List<Item> items = new ArrayList<>();
        for (int i = 0; i < active.size(); i++) {
            LedgerEntry e = active.get(i);
            Posting p = postings.get(i);
            items.add(new Item(e.id(), e.recordedAt(), p.label(), p.payer(), p.recipient(),
                    p.amountPaise(), p.repayment() ? Map.of() : p.shares()));
        }
        return new Snapshot(trip.id(), trip.name(), trip.members(), ledger, items);
    }
}
