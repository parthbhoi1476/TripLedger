# TripLedger

**Split shared travel expenses and see who still owes whom.** Built with Java 21, Spring Boot, Spring Data JPA, Flyway and PostgreSQL. A local H2 database makes the first run self-contained.

Imagine four students heading to a hackathon. One books the trains, another pays for the hotel, and only two stop for coffee. TripLedger splits each bill among the people who shared it, then calculates the repayments needed to settle the whole trip.

![TripLedger showing a fictional Delhi hackathon trip with five expenses and three suggested repayments](docs/dashboard.png)

## Try it locally

Install a JDK 21 and clone this repository. The Maven wrapper downloads Maven and the required dependencies on the first run.

```sh
git clone https://github.com/parthbhoi1476/TripLedger.git
cd TripLedger
```

| Environment | Start | Run all tests and package |
| --- | --- | --- |
| Windows PowerShell | `./mvnw.cmd spring-boot:run` | `./mvnw.cmd clean verify` |
| macOS or Linux | `./mvnw spring-boot:run` | `./mvnw clean verify` |

Open [localhost:8080](http://localhost:8080). You can also open `pom.xml` in IntelliJ IDEA and run `TripLedgerApplication`.

1. Open **Team dinner** in the fictional Delhi Hackathon trip. The four shares add up to ₹1,185.50 even though the bill does not divide evenly.
2. Use **Add expense** to enter a ₹100 cab ride. Select three people, save it, then expand the entry to check their shares.
3. Click **Record** beside a suggested repayment. Enter a smaller amount to see the remaining debt. Total spending stays the same.
4. Try **Undo latest**, create a new trip or use **Print statement** to save a PDF from your browser.

The application keeps its local database under `data/`, excluded from Git. It is designed for one organiser on a trusted machine and binds to the loopback address. There are no accounts or access controls. Keep it local. Recording a repayment only updates the ledger and never moves money.

## How the Java backend works

| Design decision | Implementation |
| --- | --- |
| Exact splits | [Posting](src/main/java/dev/parthbhoi/tripledger/Posting.java) divides integer paise. For ₹100 split three ways, the first participant in the trip's original order owes ₹33.34 and the others ₹33.33 each. Reordering the request makes no difference. |
| Repayment plan | [Ledger](src/main/java/dev/parthbhoi/tripledger/Ledger.java) matches the largest outstanding debtor and creditor using two priority queues. Each transfer clears at least one balance. For *n* members, planning takes O(n log n) time and at most *n* − 1 transfers. The greedy plan does not guarantee the fewest possible transfers. |
| Concurrent requests | [TripService](src/main/java/dev/parthbhoi/tripledger/TripService.java) locks the trip row inside a transaction before checking a request key or available balance. Different trips use separate locks. [Database constraints](src/main/resources/db/migration/V1__ledger.sql) also enforce unique keys per trip. |
| Corrections | Only the latest active entry can be undone. Its request key remains reserved, so an old network retry cannot bring it back. |
| Small-group trade-offs | The service rebuilds each snapshot from active entries. This keeps the math easy to audit. A long-lived ledger would benefit from pagination and incremental balance summaries. |

An expense credits its payer and debits the selected participants. A repayment credits its sender and debits its recipient. The sum of all balances must always be zero. A positive balance means the member should receive money.

## REST API

[Open the IntelliJ HTTP Client examples](docs/requests.http) to run a complete sequence with assertions. All amounts are integer paise in INR. Send JSON bodies with `Content-Type: application/json`.

| Method | Path | Behaviour |
| --- | --- | --- |
| GET | `/api/trips` | List trips, newest first |
| POST | `/api/trips` | Create a named trip with 2 to 24 distinct members |
| GET | `/api/trips/{id}` | Read entries, shares, balances and suggested transfers |
| POST | `/api/trips/{id}/expenses` | Add an expense up to ₹10,00,000 with one or more participants |
| POST | `/api/trips/{id}/repayments` | Record a full or partial repayment between members |
| DELETE | `/api/trips/{id}/entries/{entryId}` | Undo the latest entry if its ID still matches |

Use a fresh UUID in the `Idempotency-Key` header for each new expense or repayment. Retry the same operation with the same key to receive the current snapshot without another write. A conflicting payload, overpayment or stale undo returns HTTP 409. Trip creation does not deduplicate requests.

## PostgreSQL

The default file database is sufficient for the demo. To use an empty PostgreSQL database instead, set the following environment variables in your shell or IDE and restart. Flyway applies the schema and sample trip on the first run.

| Variable | Value |
| --- | --- |
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://localhost:5432/tripledger` |
| `SPRING_DATASOURCE_USERNAME` | Database user |
| `SPRING_DATASOURCE_PASSWORD` | Local database password |

## Tests

- [LedgerTest](src/test/java/dev/parthbhoi/tripledger/LedgerTest.java) checks uneven splits, a one-paisa expense and a payer covering others. It also generates 500 reproducible trips and verifies that following each proposed plan brings every balance to zero.
- [TripApiTest](src/test/java/dev/parthbhoi/tripledger/TripApiTest.java) exercises validation, retries, partial repayments, undo and two concurrent writers against a real database through Spring MockMvc.

Tests default to in-memory H2. To repeat them against PostgreSQL, start a fresh shell without application datasource overrides. Set `TRIP_TEST_URL`, `TRIP_TEST_USER` and `TRIP_TEST_PASSWORD` for a **disposable test database** and run the verification command above. The suite inserts test records.

---

[Parth Bhoi](https://github.com/parthbhoi1476) · Java backend development
