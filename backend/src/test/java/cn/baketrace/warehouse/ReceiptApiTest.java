package cn.baketrace.warehouse;

import java.math.BigDecimal;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:receipts;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa", "spring.datasource.password="
})
@AutoConfigureMockMvc
class ReceiptApiTest {
    @Autowired MockMvc http;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired ReceiptService service;

    @Test
    void createLookupAndReplayAfterStockHasChanged() throws Exception {
        http.perform(get("/api/items")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("黄油")).andExpect(jsonPath("$[0].unit").value("g"));

        String body = receive("BT-A", "REQ-A", "5000.000").andExpect(status().isCreated())
                .andExpect(jsonPath("$.lotNo").value("BT-A")).andExpect(jsonPath("$.unit").value("g")).andReturn().getResponse().getContentAsString();
        String receiptNo = json.readTree(body).get("receiptNo").textValue();
        http.perform(get("/api/lots").param("lotNo", "BT-A")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].itemName").value("黄油"))
                .andExpect(jsonPath("$[0].lotNo").value("BT-A")).andExpect(jsonPath("$[0].unit").value("g"))
                .andExpect(jsonPath("$[0].onHand").value("5000")).andExpect(jsonPath("$[0].receiptNo").value(receiptNo));

        jdbc.update("UPDATE lot SET on_hand = 12.625 WHERE lot_no = 'BT-A'");
        receive("BT-A", "REQ-A", "5000").andExpect(status().isOk())
                .andExpect(jsonPath("$.receiptNo").value(receiptNo));
        assertThat(jdbc.queryForObject("SELECT on_hand FROM lot WHERE lot_no = 'BT-A'", BigDecimal.class))
                .isEqualByComparingTo("12.625");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM receipt WHERE request_id = 'REQ-A'", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void conflictingLotAndReusedRequestAreRejected() throws Exception {
        receive("BT-B", "REQ-B", "2.345").andExpect(status().isCreated());
        receive("BT-B", "different-request", "2.345").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LOT_NO_EXISTS"));
        receive("BT-B", "REQ-B", "7").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REQUEST_ID_CONFLICT"));
        receive("changed-lot", "REQ-B", "2.345").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REQUEST_ID_CONFLICT"));
        http.perform(get("/api/lots").param("lotNo", "changed-lot")).andExpect(content().json("[]"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "1.0001", "1000000000000000", "不是数字"})
    void invalidQuantitiesCannotCreateStock(String quantity) throws Exception {
        receive("BT-INVALID", "REQ-INVALID", quantity).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_QUANTITY"));
        http.perform(get("/api/lots").param("lotNo", "BT-INVALID")).andExpect(content().json("[]"));
    }

    @Test
    void emptyBodyAndMissingRequiredFieldsReturnReadableErrors() throws Exception {
        http.perform(post("/api/receipts").contentType(APPLICATION_JSON).content("null"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        var missingQuantity = Map.of("itemId", 1, "lotNo", "BT-EMPTY", "sourceRef", "PO-1", "requestId", "REQ-EMPTY");
        http.perform(post("/api/receipts").contentType(APPLICATION_JSON).content(json.writeValueAsBytes(missingQuantity)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_QUANTITY"));
        receive("   ", "REQ-EMPTY", "1").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_FIELD"));
    }

    @Test
    void onlyRegisteredRawItemsCanBeReceived() throws Exception {
        jdbc.update("INSERT INTO item (id, name, category, unit) VALUES (2, '曲奇', 'FINISHED', '件')");
        for (long itemId : new long[] {2, 999}) {
            var request = new ReceiptRequest(itemId, "BT-CATEGORY", BigDecimal.TEN, "PO-1", "REQ-CATEGORY");
            http.perform(post("/api/receipts").contentType(APPLICATION_JSON).content(json.writeValueAsBytes(request)))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_ITEM"));
        }
        http.perform(get("/api/items")).andExpect(jsonPath("$.length()").value(1));
        http.perform(get("/api/lots").param("lotNo", "BT-CATEGORY")).andExpect(content().json("[]"));
    }

    @Test
    void receiptInsertFailureAlsoRollsBackTheLot() {
        jdbc.execute("ALTER TABLE receipt ADD CONSTRAINT test_source_failure CHECK (source_ref <> 'FAIL-POST')");
        try {
            var request = new ReceiptRequest(1L, "BT-ROLLBACK", BigDecimal.ONE, "FAIL-POST", "REQ-ROLLBACK");
            assertThatThrownBy(() -> service.receive(request)).isInstanceOf(DataIntegrityViolationException.class);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM lot WHERE lot_no = 'BT-ROLLBACK'", Integer.class))
                    .isZero();
        } finally {
            jdbc.execute("ALTER TABLE receipt DROP CONSTRAINT test_source_failure");
        }
    }

    @Test
    void concurrentReplaysCommitOnlyOneReceipt() throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        var request = new ReceiptRequest(1L, "BT-RACE", BigDecimal.TEN, "PO-RACE", "REQ-RACE");
        Callable<ReceiptService.Result> submit = () -> {
            start.await();
            return service.receive(request);
        };
        try {
            var first = pool.submit(submit);
            var second = pool.submit(submit);
            start.countDown();
            var a = first.get(10, TimeUnit.SECONDS);
            var b = second.get(10, TimeUnit.SECONDS);
            assertThat(a.receipt()).isEqualTo(b.receipt());
            assertThat(a.created()).isNotEqualTo(b.created());
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM receipt WHERE request_id = 'REQ-RACE'", Integer.class))
                    .isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    private ResultActions receive(String lotNo, String requestId, String quantity) throws Exception {
        var payload = Map.of("itemId", 1, "lotNo", lotNo, "quantity", quantity,
                "sourceRef", "PO-25", "requestId", requestId);
        return http.perform(post("/api/receipts").contentType(APPLICATION_JSON).content(json.writeValueAsBytes(payload)));
    }
}
