package dev.parthbhoi.tripledger;

import java.util.*;

/** Pure integer accounting. Positive balances are owed to a member. */
record Ledger(long totalPaise, Map<String, Long> balances, List<Transfer> transfers) {
    record Transfer(String from, String to, long amountPaise) {}
    private record OpenBalance(String member, long amount) {}

    static Ledger calculate(List<String> members, List<Posting> postings) {
        Map<String, Long> balances = new LinkedHashMap<>();
        members.forEach(member -> balances.put(member, 0L));
        long total = 0;
        for (Posting p : postings) {
            if (!p.repayment()) total = Math.addExact(total, p.amountPaise());
            balances.merge(p.payer(), p.amountPaise(), Math::addExact);
            p.shares().forEach((member, share) -> balances.merge(member, -share, Math::addExact));
        }
        return new Ledger(total, Collections.unmodifiableMap(balances), settle(balances));
    }

    private static List<Transfer> settle(Map<String, Long> balances) {
        var largestFirst = Comparator.comparingLong(OpenBalance::amount).reversed()
                .thenComparing(OpenBalance::member);
        var owing = new PriorityQueue<>(largestFirst);
        var owed = new PriorityQueue<>(largestFirst);
        balances.forEach((member, balance) -> {
            if (balance < 0) owing.add(new OpenBalance(member, -balance));
            if (balance > 0) owed.add(new OpenBalance(member, balance));
        });

        List<Transfer> plan = new ArrayList<>();
        while (!owing.isEmpty()) {
            OpenBalance debtor = owing.remove();
            OpenBalance creditor = owed.remove();
            long amount = Math.min(debtor.amount(), creditor.amount());
            plan.add(new Transfer(debtor.member(), creditor.member(), amount));
            // At least one side is fully settled on every iteration.
            if (debtor.amount() > amount) owing.add(new OpenBalance(debtor.member(), debtor.amount() - amount));
            if (creditor.amount() > amount) owed.add(new OpenBalance(creditor.member(), creditor.amount() - amount));
        }
        return List.copyOf(plan);
    }
}
