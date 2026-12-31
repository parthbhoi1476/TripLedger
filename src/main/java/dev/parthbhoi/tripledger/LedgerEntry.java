package dev.parthbhoi.tripledger;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "ledger_entries")
class LedgerEntry {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private long tripId;
    private UUID requestId;
    private String label;
    private String payer;
    private String recipient;
    private long amountPaise;
    private Instant recordedAt;
    private boolean undone;

    @ElementCollection
    @CollectionTable(name = "entry_participants", joinColumns = @JoinColumn(name = "entry_id"))
    @Column(name = "member_name")
    @OrderColumn(name = "split_order")
    private List<String> participants = new ArrayList<>();

    protected LedgerEntry() {}

    LedgerEntry(long tripId, UUID requestId, Posting posting) {
        this.tripId = tripId;
        this.requestId = requestId;
        this.label = posting.label();
        this.payer = posting.payer();
        this.recipient = posting.recipient();
        this.amountPaise = posting.amountPaise();
        this.participants.addAll(posting.participants());
        this.recordedAt = Instant.now();
    }

    Posting posting() { return new Posting(label, payer, recipient, amountPaise, participants); }
    long id() { return id; }
    UUID requestId() { return requestId; }
    Instant recordedAt() { return recordedAt; }
    boolean undone() { return undone; }
    void undo() { undone = true; }
}
