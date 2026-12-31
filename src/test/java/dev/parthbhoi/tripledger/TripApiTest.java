package dev.parthbhoi.tripledger;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TripApiTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    private static final String BILL = """
        {"label":"Train","payer":"A","amountPaise":10000,"participants":["C","B","A"]}
        """;
    private static final String PAYMENT = """
        {"from":"B","to":"A","amountPaise":3333}
        """;

    private long newTrip() throws Exception {
        return call(post("/api/trips").contentType("application/json")
                .content("""
                    {"name":"Pune","members":["A","B","C"]}
                    """), 201).get("id").asLong();
    }

    private MockHttpServletRequestBuilder write(long id, String endpoint, String body, UUID key) {
        return post("/api/trips/" + id + "/" + endpoint).contentType("application/json")
                .content(body).header("Idempotency-Key", key);
    }

    private JsonNode call(MockHttpServletRequestBuilder request, int statusCode) throws Exception {
        var response = mvc.perform(request).andExpect(status().is(statusCode)).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray());
    }

    @Test
    void validatesTripsAndMemberNames() throws Exception {
        mvc.perform(post("/api/trips").contentType("application/json")
                .content("""
                    {"name":"Delhi","members":[" A ","a"]}
                    """)).andExpect(status().isBadRequest());
        mvc.perform(get("/api/trips/0")).andExpect(status().isNotFound());
        mvc.perform(post("/api/trips").contentType("application/json")
                .content("""
                    {"name":"Trip","members":["A"]}
                    """)).andExpect(status().isBadRequest());
    }

    @Test
    void rejectsBadMoneyAndParticipants() throws Exception {
        long id = newTrip();
        for (String amount : new String[]{"0", "-1", "1.4", "100000001"}) {
            call(write(id, "expenses", BILL.replace("10000", amount), UUID.randomUUID()), 400);
        }
        for (String member : new String[]{"D", "B"}) {
            call(write(id, "expenses", BILL.replace("C", member), UUID.randomUUID()), 400);
        }
        mvc.perform(post("/api/trips/" + id + "/expenses").contentType("application/json").content(BILL))
                .andExpect(status().isBadRequest());
        assertThat(call(get("/api/trips/" + id), 200).get("entries").size()).isZero();
    }

    @Test
    void retriesAreScopedToATripAndConflictingPayloadsFail() throws Exception {
        long id = newTrip();
        var key = UUID.randomUUID();
        var first = call(write(id, "expenses", BILL, key), 200);
        assertThat(first.at("/entries/0/shares/A").asLong()).isEqualTo(3334L);
        assertThat(call(write(id, "expenses", BILL, key), 200).get("entries").size()).isOne();
        call(write(id, "expenses", BILL.replace("Train", "Bus"), key), 409);
        call(write(id, "expenses", BILL, key), 200);
        call(write(newTrip(), "expenses", BILL, key), 200);
    }

    @Test
    void paymentReplayAfterUndoDoesNotResurrectIt() throws Exception {
        long id = newTrip();
        var first = call(write(id, "expenses", BILL, UUID.randomUUID()), 200);
        var key = UUID.randomUUID();
        var paid = call(write(id, "repayments", PAYMENT, key), 200);
        assertThat(paid.at("/ledger/balances/B").asLong()).isZero();
        call(write(id, "repayments", PAYMENT, key), 200);
        call(write(id, "repayments", PAYMENT, UUID.randomUUID()), 409);
        String path = "/api/trips/" + id + "/entries/";
        call(delete(path + first.at("/entries/0/id").asLong()), 409);
        call(delete(path + paid.at("/entries/0/id").asLong()), 200);
        var replay = call(write(id, "repayments", PAYMENT, key), 200);
        assertThat(replay.at("/ledger/balances/B").asLong()).isEqualTo(-3333L);
        assertThat(replay.get("entries").size()).isOne();
    }

    @Test
    void partialPaymentChangesBothBalancesButNotSpending() throws Exception {
        long id = newTrip();
        call(write(id, "expenses", BILL, UUID.randomUUID()), 200);
        call(write(id, "repayments", PAYMENT.replace("3333", "3334"), UUID.randomUUID()), 409);
        var result = call(write(id, "repayments", PAYMENT.replace("3333", "2000"), UUID.randomUUID()), 200);
        assertThat(result.at("/ledger/totalPaise").asLong()).isEqualTo(10000L);
        assertThat(result.at("/ledger/balances/A").asLong()).isEqualTo(4666L);
        assertThat(result.at("/ledger/balances/B").asLong()).isEqualTo(-1333L);
    }

    @Test
    void simultaneousWritesCannotDuplicateAnExpenseOrOverpay() throws Exception {
        long id = newTrip();
        var key = UUID.randomUUID();
        assertThat(race(id, "expenses", BILL, key, key)).containsExactly(200, 200);
        assertThat(call(get("/api/trips/" + id), 200).get("entries").size()).isOne();
        assertThat(race(id, "repayments", PAYMENT, UUID.randomUUID(), UUID.randomUUID()))
                .containsExactlyInAnyOrder(200, 409);
        assertThat(call(get("/api/trips/" + id), 200).get("entries").size()).isEqualTo(2);
    }

    private int[] race(long id, String path, String body, UUID... keys) throws Exception {
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var tasks = new java.util.ArrayList<Future<Integer>>();
            for (UUID key : keys) {
                tasks.add(pool.submit(() -> {
                    start.await(5, TimeUnit.SECONDS);
                    return mvc.perform(write(id, path, body, key)).andReturn().getResponse().getStatus();
                }));
            }
            return new int[]{tasks.getFirst().get(10, TimeUnit.SECONDS), tasks.getLast().get(10, TimeUnit.SECONDS)};
        }
    }
}
