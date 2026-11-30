package cn.baketrace.warehouse;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:postings;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa", "spring.datasource.password="
})
@AutoConfigureMockMvc
@org.springframework.context.annotation.Import(WarehouseTestSession.class)
class PostingApiTest {
    @Autowired MockMvc http;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired PostingService posting;
    @Autowired ReceiptService receiving;

    @Test
    void traceActualInputRowsThroughTwoProductionsAndShipment() throws Exception {
        raw("FLOW-B", "25.750");
        var filling = production("P-FILLING", 2, "FLOW-F", "10.25",
                line("FLOW-B", "4.25"), line("FLOW-B", "6"));
        String first = number(submit("/productions", filling).andExpect(status().isCreated()));
        var cake = production("P-CAKE", 3, "FLOW-C", "4", line("FLOW-F", "10.25"));
        String second = number(submit("/productions", cake).andExpect(status().isCreated()));
        var outgoing = shipment("S-CAKE", 1, line("FLOW-C", "1"), line("FLOW-C", "2"));
        String last = number(submit("/shipments", outgoing).andExpect(status().isCreated()));
        assertThat(first).matches("SC-[0-9]+").isNotEqualTo(second);
        assertThat(last).matches("CK-[0-9]+");

        assertStock("FLOW-B", "15.5");
        assertStock("FLOW-F", "0");
        assertStock("FLOW-C", "1");
        assertThat(jdbc.queryForList("""
                SELECT pi.quantity FROM prod_input pi JOIN production p ON p.id = pi.production_id
                JOIN lot l ON l.id = pi.input_lot_id WHERE p.document_no = ? AND l.lot_no = ? ORDER BY pi.line_no
                """, BigDecimal.class, first, "FLOW-B")).containsExactly(decimal("4.250"), decimal("6.000"));
        assertThat(jdbc.queryForObject("""
                SELECT l.lot_no FROM production p JOIN prod_input pi ON pi.production_id = p.id
                JOIN lot l ON l.id = pi.input_lot_id WHERE p.document_no = ?
                """, String.class, second)).isEqualTo("FLOW-F");
        assertThat(jdbc.queryForList("""
                SELECT sl.quantity FROM shipment s JOIN ship_line sl ON sl.shipment_id = s.id
                JOIN lot l ON l.id = sl.lot_id WHERE s.document_no = ? AND s.store_id = 1 AND l.lot_no = 'FLOW-C'
                ORDER BY sl.line_no
                """, BigDecimal.class, last)).containsExactly(decimal("1.000"), decimal("2.000"));

        var equivalent = production("P-FILLING", 2, "FLOW-F", "10.250",
                line("FLOW-B", "4.250"), line("FLOW-B", "6.00"));
        submit("/productions", equivalent).andExpect(status().isOk()).andExpect(jsonPath("$.documentNo").value(first));
        submit("/shipments", outgoing).andExpect(status().isOk()).andExpect(jsonPath("$.documentNo").value(last));
        assertStock("FLOW-B", "15.5");
        assertStock("FLOW-C", "1");
    }

    @Test
    void reusedRequestIdIncludesHeaderAndOriginalOrderedRows() throws Exception {
        raw("COMPARE-B", "40");
        var first = line("COMPARE-B", "4");
        var second = line("COMPARE-B", "6");
        var initial = production("P-COMPARE", 3, "COMPARE-C", "6", first, second);
        submit("/productions", initial).andExpect(status().isCreated());
        var conflicts = List.of(production("P-COMPARE", 3, "COMPARE-C", "6", second, first),
                production("P-COMPARE", 3, "COMPARE-C", "6", line("COMPARE-B", "10")),
                production("P-COMPARE", 3, "COMPARE-C", "5", first, second),
                production("P-COMPARE", 3, "OTHER-C", "6", first, second),
                production("P-COMPARE", 2, "COMPARE-C", "6", first, second));
        for (var request : conflicts) {
            error("/productions", request, 409, "REQUEST_ID_CONFLICT");
        }
        error("/productions", production("P-OTHER", 3, "COMPARE-C", "6", first), 409, "LOT_NO_EXISTS");
        var x = line("COMPARE-C", "1");
        var y = line("COMPARE-C", "2");
        submit("/shipments", shipment("S-COMPARE", 1, x, y)).andExpect(status().isCreated());
        error("/shipments", shipment("S-COMPARE", 2, x, y), 409, "REQUEST_ID_CONFLICT");
        error("/shipments", shipment("S-COMPARE", 1, y, x), 409, "REQUEST_ID_CONFLICT");
        error("/shipments", shipment("S-COMPARE", 1, line("COMPARE-C", "3")), 409, "REQUEST_ID_CONFLICT");
        assertStock("COMPARE-B", "30");
        assertStock("COMPARE-C", "3");
    }

    @Test
    void totalsAreValidatedBeforePostingAndNoDocumentsLeak() throws Exception {
        raw("SHORT-B", "5");
        error("/productions", production("P-SHORT", 3, "SHORT-X", "2", line("SHORT-B", "3"), line("SHORT-B", "3")),
                409, "INSUFFICIENT_STOCK");
        assertStock("SHORT-B", "5");
        assertThat(count("SELECT COUNT(*) FROM lot WHERE lot_no = 'SHORT-X'")).isZero();
        assertThat(count("SELECT COUNT(*) FROM production WHERE request_id = 'P-SHORT'")).isZero();
        posting.produce(production("P-SHORT-SETUP", 3, "SHORT-C", "5", line("SHORT-B", "1")));
        error("/shipments", shipment("S-SHORT", 1, line("SHORT-C", "3"), line("SHORT-C", "3")),
                409, "INSUFFICIENT_STOCK");
        assertStock("SHORT-C", "5");
        assertThat(count("SELECT COUNT(*) FROM shipment WHERE request_id = 'S-SHORT'")).isZero();
    }

    @Test
    void rejectsWrongCategoriesMissingRecordsFrozenLotsAndFractionalPieces() throws Exception {
        raw("RULES-B", "10");
        var input = line("RULES-B", "1");
        error("/productions", production("P-RULES-X", 1, "RULES-X", "1", input), 400, "INVALID_ITEM");
        error("/productions", production("P-RULES-X", 3, "RULES-X", "1.5", input), 400, "INVALID_QUANTITY");
        error("/productions", production("P-RULES-X", 3, "RULES-X", "1", line("MISSING", "1")), 400, "LOT_NOT_FOUND");
        error("/shipments", shipment("S-RULES-X", 1, input), 400, "INVALID_LOT_CATEGORY");
        posting.produce(production("P-RULES-SETUP", 3, "RULES-C", "5", input));
        error("/productions", production("P-RULES-X", 3, "RULES-X", "1", line("RULES-C", "1")),
                400, "INVALID_LOT_CATEGORY");
        error("/shipments", shipment("S-RULES-X", 999, line("RULES-C", "1")), 400, "INVALID_STORE");
        error("/shipments", shipment("S-RULES-X", 1, line("RULES-C", "0.5"), line("RULES-C", "0.5")),
                400, "INVALID_QUANTITY");
        jdbc.update("UPDATE lot SET status = 'HELD' WHERE lot_no IN ('RULES-B','RULES-C')");
        error("/shipments", shipment("S-RULES-X", 1, line("RULES-C", "1")), 409, "LOT_FROZEN");
        error("/productions", production("P-RULES-X", 2, "RULES-X", "1", input), 409, "LOT_FROZEN");
        assertStock("RULES-B", "9");
        assertStock("RULES-C", "5");
    }

    @Test
    void finishedItemWithWrongBaseUnitCannotBeProducedOrShipped() throws Exception {
        jdbc.update("INSERT INTO item (id, name, category, unit) VALUES (50, '错配成品', 'FINISHED', 'g')");
        jdbc.update("INSERT INTO lot (lot_no, item_id, on_hand) VALUES ('WRONG-UNIT-C', 50, 10)");
        raw("WRONG-UNIT-B", "5");
        error("/productions", production("P-WRONG-UNIT", 50, "WRONG-UNIT-X", "2", line("WRONG-UNIT-B", "2")),
                400, "INVALID_UNIT");
        error("/shipments", shipment("S-WRONG-UNIT", 1, line("WRONG-UNIT-C", "2")), 400, "INVALID_UNIT");
        assertStock("WRONG-UNIT-C", "10");
        assertStock("WRONG-UNIT-B", "5");
    }

    @Test
    void finalProductionDetailFailureRollsBackInputOutputHeaderAndEarlierDetail() {
        raw("FAIL-B", "10");
        var request = production("P-FAIL", 3, "FAIL-X", "5", line("FAIL-B", "1"), line("FAIL-B", "2.111"));
        jdbc.execute("ALTER TABLE prod_input ADD CONSTRAINT fail_input_test CHECK (quantity <> 2.111)");
        try {
            int linesBefore = count("SELECT COUNT(*) FROM prod_input");
            assertThatThrownBy(() -> posting.produce(request)).isInstanceOf(DataIntegrityViolationException.class);
            assertStock("FAIL-B", "10");
            assertThat(count("SELECT COUNT(*) FROM lot WHERE lot_no = 'FAIL-X'")).isZero();
            assertThat(count("SELECT COUNT(*) FROM production WHERE request_id = 'P-FAIL'")).isZero();
            assertThat(count("SELECT COUNT(*) FROM prod_input")).isEqualTo(linesBefore);
        } finally {
            jdbc.execute("ALTER TABLE prod_input DROP CONSTRAINT fail_input_test");
        }
    }

    @Test
    void finalShippingDetailFailureRollsBackAllChanges() {
        raw("FAIL-S-B", "10");
        posting.produce(production("P-FAIL-S", 3, "FAIL-S-C", "100", line("FAIL-S-B", "1")));
        var request = shipment("S-FAIL", 1, line("FAIL-S-C", "2"), line("FAIL-S-C", "53"));
        jdbc.execute("ALTER TABLE ship_line ADD CONSTRAINT fail_shipment_test CHECK (quantity <> 53)");
        try {
            int linesBefore = count("SELECT COUNT(*) FROM ship_line");
            assertThatThrownBy(() -> posting.ship(request)).isInstanceOf(DataIntegrityViolationException.class);
            assertStock("FAIL-S-C", "100");
            assertThat(count("SELECT COUNT(*) FROM shipment WHERE request_id = 'S-FAIL'")).isZero();
            assertThat(count("SELECT COUNT(*) FROM ship_line")).isEqualTo(linesBefore);
        } finally {
            jdbc.execute("ALTER TABLE ship_line DROP CONSTRAINT fail_shipment_test");
        }
    }

    @Test
    void concurrentProductionReplaysPostOnceAndCompetingShipmentsCannotOversell() throws Exception {
        raw("RACE-B", "10");
        var make = production("P-RACE", 3, "RACE-C", "5", line("RACE-B", "4"));
        var outcomes = race(() -> posting.produce(make), () -> posting.produce(make));
        assertThat(outcomes).extracting(PostingService.Result::created).containsExactlyInAnyOrder(true, false);
        assertThat(outcomes.get(0).documentNo()).isEqualTo(outcomes.get(1).documentNo());
        assertStock("RACE-B", "6");

        var sale = line("RACE-C", "4");
        var attempts = race(() -> shipStatus(shipment("S-RACE-A", 1, sale)),
                () -> shipStatus(shipment("S-RACE-B", 2, sale)));
        assertThat(attempts).containsExactlyInAnyOrder("CREATED", "INSUFFICIENT_STOCK");
        assertStock("RACE-C", "1");
        assertThat(count("SELECT COUNT(*) FROM shipment WHERE request_id LIKE 'S-RACE-%'")).isEqualTo(1);
    }

    private static <T> List<T> race(Callable<T> a, Callable<T> b) throws Exception {
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> { start.await(); return a.call(); });
            var second = pool.submit(() -> { start.await(); return b.call(); });
            start.countDown();
            return List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }
    }

    private String shipStatus(PostingRequests.Shipment request) {
        try {
            posting.ship(request);
            return "CREATED";
        } catch (ApiProblem problem) {
            return problem.code;
        }
    }

    private void raw(String lotNo, String quantity) {
        receiving.receive(new ReceiptRequest(1L, lotNo, decimal(quantity), "进货凭证", "R-" + lotNo));
    }

    private void assertStock(String lotNo, String expected) {
        assertThat(jdbc.queryForObject("SELECT on_hand FROM lot WHERE lot_no = ?", BigDecimal.class, lotNo))
                .isEqualByComparingTo(expected);
    }

    private int count(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }

    private static BigDecimal decimal(String value) { return new BigDecimal(value); }

    private static PostingRequests.Line line(String lotNo, String quantity) {
        return new PostingRequests.Line(lotNo, decimal(quantity));
    }

    private static PostingRequests.Production production(String request, long item, String output, String quantity,
                                                          PostingRequests.Line... lines) {
        return new PostingRequests.Production(request, item, output, decimal(quantity), List.of(lines));
    }

    private static PostingRequests.Shipment shipment(String request, long store, PostingRequests.Line... lines) {
        return new PostingRequests.Shipment(request, store, List.of(lines));
    }

    private ResultActions submit(String endpoint, Object body) throws Exception {
        return http.perform(post("/api" + endpoint).contentType(APPLICATION_JSON).content(json.writeValueAsBytes(body)));
    }

    private String number(ResultActions response) throws Exception {
        return json.readTree(response.andReturn().getResponse().getContentAsString()).get("documentNo").textValue();
    }

    private void error(String endpoint, Object request, int status, String code) throws Exception {
        submit(endpoint, request).andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }
}
