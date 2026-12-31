package dev.parthbhoi.tripledger;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class LedgerTest {
    private static final List<String> PEOPLE = List.of("A", "B", "C");

    @Test
    void dividesOneHundredRupeesWithoutLosingAPaisa() {
        var bill = new Posting("Cab", "A", null, 10_000, PEOPLE);
        assertThat(bill.shares()).isEqualTo(Map.of("A", 3334L, "B", 3333L, "C", 3333L));
        assertThat(Ledger.calculate(PEOPLE, List.of(bill)).balances())
                .isEqualTo(Map.of("A", 6666L, "B", -3333L, "C", -3333L));
    }

    @Test
    void handlesABillSmallerThanTheGroupSize() {
        var bill = new Posting("Rounding", "C", null, 1, PEOPLE);
        assertThat(bill.shares()).isEqualTo(Map.of("A", 1L, "B", 0L, "C", 0L));
    }

    @Test
    void payerMayCoverOthersWithoutTakingAShare() {
        var bill = new Posting("Tickets", "A", null, 101, List.of("B", "C"));
        var payment = new Posting("Repayment", "B", "A", 20, List.of());
        var result = Ledger.calculate(PEOPLE, List.of(bill, payment));
        assertThat(result.totalPaise()).isEqualTo(101);
        assertThat(result.balances()).isEqualTo(Map.of("A", 81L, "B", -31L, "C", -50L));
        assertThat(result.transfers()).containsExactly(new Ledger.Transfer("C", "A", 50),
                new Ledger.Transfer("B", "A", 31));
    }

    @Test
    void reproducibleRandomTripsConserveMoneyAndSettleCompletely() {
        var random = new Random(2026);
        for (int round = 0; round < 500; round++) {
            int n = random.nextInt(2, 25);
            var members = java.util.stream.IntStream.range(0, n).mapToObj(i -> "P" + i).toList();
            var bills = new ArrayList<Posting>();
            for (int i = 0; i < 20; i++) {
                var subset = new ArrayList<>(members);
                Collections.shuffle(subset, random);
                var bill = new Posting("Shared", members.get(random.nextInt(n)), null,
                        random.nextLong(1, 100_000_001), subset.subList(0, random.nextInt(1, n + 1)));
                assertThat(bill.shares().values().stream().mapToLong(Long::longValue).sum()).isEqualTo(bill.amountPaise());
                bills.add(bill);
            }
            Ledger result = Ledger.calculate(members, bills);
            assertThat(result.balances().values().stream().mapToLong(Long::longValue).sum()).isZero();
            assertThat(result.transfers()).hasSizeLessThan(n);
            result.transfers().forEach(t -> bills.add(new Posting("Repayment", t.from(), t.to(), t.amountPaise(), List.of())));
            var settled = Ledger.calculate(members, bills);
            assertThat(settled.transfers()).isEmpty();
            assertThat(settled.balances().values()).containsOnly(0L);
            assertThat(settled.totalPaise()).isEqualTo(result.totalPaise());
        }
    }
}
