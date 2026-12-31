package dev.parthbhoi.tripledger;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A bill has a list of participants. A repayment has a single recipient instead. */
record Posting(String label, String payer, String recipient, long amountPaise, List<String> participants) {
    Posting {
        participants = List.copyOf(participants);
        if (amountPaise <= 0 || (recipient == null && participants.isEmpty())
                || (recipient != null && (!participants.isEmpty() || recipient.equals(payer)))) {
            throw new IllegalArgumentException("Invalid bill or repayment");
        }
    }

    boolean repayment() { return recipient != null; }

    Map<String, Long> shares() {
        if (repayment()) return Map.of(recipient, amountPaise);
        long each = amountPaise / participants.size();
        long remainder = amountPaise % participants.size();
        Map<String, Long> result = new LinkedHashMap<>();
        // Extra paise go to the first participants in the trip's original member order.
        for (int i = 0; i < participants.size(); ++i) {
            result.put(participants.get(i), each + (i < remainder ? 1 : 0));
        }
        return result;
    }
}
