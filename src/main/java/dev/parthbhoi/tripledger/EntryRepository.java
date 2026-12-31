package dev.parthbhoi.tripledger;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface EntryRepository extends JpaRepository<LedgerEntry, Long> {
    List<LedgerEntry> findByTripIdAndUndoneFalseOrderByIdDesc(long tripId);
    Optional<LedgerEntry> findByTripIdAndRequestId(long tripId, UUID requestId);
}
