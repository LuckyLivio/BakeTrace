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
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:recall;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa", "spring.datasource.password="
})
@AutoConfigureMockMvc
class RecallApiTest {
    @Autowired RecallService recalls;
    @Autowired ReceiptService receipts;
    @Autowired PostingService postings;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactions;
    @Autowired MockMvc http;
    @Autowired ObjectMapper json;

    record Example(String prefix, long investigation, long root, long soldOut, long indirect) {
        RecallService.Confirmation request() {
            return new RecallService.Confirmation(investigation, List.of(root), "核实两张投料单");
        }
        PostingRequests.Shipment extra() {
            return new PostingRequests.Shipment(prefix + "-extra", 1L, List.of(line(prefix + "-C", 3)));
        }
    }

    @Test
    void freezeSnapshotsTasksIdempotencyAndLateSubmission() throws Exception {
        var e = example("SNAP");
        var quality = session("QUALITY", null);
        var warehouse = session("WAREHOUSE", null);
        byte[] request = json.writeValueAsBytes(e.request());
        http.perform(post("/api/recalls").session(warehouse).contentType(APPLICATION_JSON).content(request))
                .andExpect(status().isForbidden());
        String body = http.perform(post("/api/recalls").session(quality).contentType(APPLICATION_JSON).content(request))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String number = json.readTree(body).get("recallNo").textValue();
        http.perform(post("/api/recalls").session(quality).contentType(APPLICATION_JSON).content(request))
                .andExpect(status().isOk()).andExpect(jsonPath("$.recallNo").value(number));
        http.perform(get("/api/recalls/" + number).session(warehouse)).andExpect(status().isOk())
                .andExpect(jsonPath("$.recallNo").value(number)).andExpect(jsonPath("$.roots.length()").value(1))
                .andExpect(jsonPath("$.lots.length()").value(5)).andExpect(jsonPath("$.tasks.length()").value(2))
                .andExpect(jsonPath("$.tasks[0].totalExpected").value("8"));
        var detail = recalls.detail(number);
        assertThat(detail.lots()).filteredOn(v -> v.lotId() == e.soldOut()).singleElement()
                .satisfies(v -> assertThat(v.frozenQuantity()).isEqualTo("0"));
        assertThat(detail.lots()).filteredOn(v -> v.lotId() == e.indirect()).singleElement()
                .satisfies(v -> assertThat(v.frozenQuantity()).isEqualTo("6"));
        assertThat(detail.tasks().get(0).lines()).filteredOn(v -> v.lotId() == e.indirect()).singleElement()
                .satisfies(v -> assertThat(v.expected()).isEqualByComparingTo("2"));

        http.perform(post("/api/shipments").session(warehouse).contentType(APPLICATION_JSON)
                .content(json.writeValueAsBytes(e.extra()))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LOT_FROZEN")).andExpect(jsonPath("$.lotNo").value("SNAP-C"))
                .andExpect(jsonPath("$.recallNo").value(number));
        var replay = new PostingRequests.Shipment("SNAP-east", 1L, List.of(line("SNAP-A", 6), line("SNAP-C", 1), line("SNAP-C", 1)));
        http.perform(post("/api/shipments").session(warehouse).contentType(APPLICATION_JSON).content(json.writeValueAsBytes(replay)))
                .andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM shipment WHERE request_id='SNAP-extra'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM recall WHERE investigation_id=?", Integer.class, e.investigation())).isOne();
    }

    @Test
    void storeCanOnlySubmitOwnCompleteReceiptAndRetainsExpectedQuantity() throws Exception {
        var e = example("TASK");
        var number = recalls.confirm(e.request(), "quality").recallNo();
        var task = recalls.detail(number).tasks().get(0);
        var east = session("STORE", 1L);
        var west = session("STORE", 2L);
        String url = "/api/tasks/" + task.task().id();
        http.perform(get(url).session(west)).andExpect(status().isForbidden());
        http.perform(get(url).session(east)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));
        var rowA = feedback(e.soldOut(), 6, 5, 1, null);
        var noNote = new RecallService.TaskReceipt(List.of(rowA, feedback(e.indirect(), 1, 1, 0, null)));
        http.perform(post(url + "/receipt").session(east).contentType(APPLICATION_JSON).content(json.writeValueAsBytes(noNote)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("DIFFERENCE_NOTE_REQUIRED"));
        var report = new RecallService.TaskReceipt(List.of(rowA, feedback(e.indirect(), 1, 1, 0, "发货两件，实点一件")));
        byte[] data = json.writeValueAsBytes(report);
        http.perform(post(url + "/receipt").session(west).contentType(APPLICATION_JSON).content(data))
                .andExpect(status().isForbidden());
        for (int submit = 0; submit < 2; submit++) {
            http.perform(post(url + "/receipt").session(east).contentType(APPLICATION_JSON).content(data))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"))
                    .andExpect(jsonPath("$.lines[1].expected").value("2")).andExpect(jsonPath("$.lines[1].received").value("1"));
        }
        var changed = new RecallService.TaskReceipt(List.of(rowA, feedback(e.indirect(), 2, 2, 0, null)));
        http.perform(post(url + "/receipt").session(east).contentType(APPLICATION_JSON).content(json.writeValueAsBytes(changed)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TASK_ALREADY_COMPLETED"));
        assertThat(recalls.ownTasks(2)).noneMatch(t -> t.id() == task.task().id());
    }

    @Test
    void taskLineFailureRollsBackRecallRootsSnapshotsHoldsAndTasks() {
        var e = example("FAIL");
        jdbc.execute("ALTER TABLE task_line ADD CONSTRAINT test_recall_failure CHECK (lot_id <> " + e.indirect() + ")");
        try {
            int tasks = count("store_task");
            int roots = count("recall_root");
            int snapshots = count("recall_lot");
            assertThatThrownBy(() -> recalls.confirm(e.request(), "quality")).isInstanceOf(DataIntegrityViolationException.class);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM recall WHERE investigation_id=?", Integer.class, e.investigation())).isZero();
            assertThat(count("store_task")).isEqualTo(tasks);
            assertThat(count("recall_root")).isEqualTo(roots);
            assertThat(count("recall_lot")).isEqualTo(snapshots);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM lot WHERE lot_no LIKE 'FAIL-%' AND status='HELD'", Integer.class)).isZero();
        } finally {
            jdbc.execute("ALTER TABLE task_line DROP CONSTRAINT test_recall_failure");
        }
    }

    @Test
    void shipmentCommitsBeforeWaitingRecallSoThreeExtraPiecesAreCounted() throws Exception {
        var e = example("SHIPFIRST");
        var result = overlap(() -> postings.ship(e.extra()), () -> recalls.confirm(e.request(), "quality").recallNo());
        assertImpact(e, result, "3", "5");
    }

    @Test
    void recallCommitsBeforeWaitingShipmentSoOldSubmitGetsRecallNumber() throws Exception {
        var e = example("HOLDFIRST");
        var problem = overlap(() -> recalls.confirm(e.request(), "quality"), () -> {
            try {
                postings.ship(e.extra());
                throw new AssertionError("冻结后出库竟然成功");
            } catch (ApiProblem ex) {
                return ex;
            }
        });
        assertThat(problem.code).isEqualTo("LOT_FROZEN");
        assertThat(problem.lotNo).isEqualTo("HOLDFIRST-C");
        assertImpact(e, problem.recallNo, "6", "2");
    }

    private void assertImpact(Example e, String recallNo, String frozen, String expected) {
        var detail = recalls.detail(recallNo);
        assertThat(detail.lots()).filteredOn(v -> v.lotId() == e.indirect()).singleElement()
                .satisfies(v -> assertThat(v.frozenQuantity()).isEqualTo(frozen));
        assertThat(detail.tasks().get(0).lines()).filteredOn(v -> v.lotId() == e.indirect()).singleElement()
                .satisfies(v -> assertThat(v.expected()).isEqualByComparingTo(expected));
    }

    // 第一笔业务已执行且事务尚未提交时才启动第二个服务调用。
    private <T> T overlap(Runnable first, Callable<T> second) throws Exception {
        var ready = new CountDownLatch(1);
        var entered = new CountDownLatch(1);
        var commit = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var transaction = new TransactionTemplate(transactions);
            transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
            var a = pool.submit(() -> transaction.executeWithoutResult(s -> {
                first.run();
                ready.countDown();
                await(commit);
            }));
            await(ready);
            var b = pool.submit(() -> { entered.countDown(); return second.call(); });
            await(entered);
            // 第三个连接从 H2 会话表看到第二个事务确实已阻塞在守卫查询，再提交第一笔业务。
            org.awaitility.Awaitility.await().pollInterval(10, TimeUnit.MILLISECONDS).atMost(2, TimeUnit.SECONDS)
                    .until(() -> jdbc.queryForObject("""
                            SELECT COUNT(*) FROM information_schema.sessions
                            WHERE blocker_id IS NOT NULL AND LOWER(executing_statement) LIKE '%inventory_guard%for update%'
                            """, Integer.class) > 0);
            commit.countDown();
            a.get(10, TimeUnit.SECONDS);
            return b.get(10, TimeUnit.SECONDS);
        } finally {
            commit.countDown();
            pool.shutdownNow();
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        }
    }

    private Example example(String p) {
        String source = p + "-R";
        receipts.receive(new ReceiptRequest(1L, source, BigDecimal.valueOf(100), "PO", p + "-in"));
        make(p + "-F", 2, 30, line(source, 20));
        make(p + "-A", 3, 6, line(source, 5));
        make(p + "-B", 3, 8, line(source, 5));
        make(p + "-C", 3, 8, line(p + "-F", 4), line(source, 1));
        postings.ship(new PostingRequests.Shipment(p + "-east", 1L,
                List.of(line(p + "-A", 6), line(p + "-C", 1), line(p + "-C", 1))));
        postings.ship(new PostingRequests.Shipment(p + "-west", 2L, List.of(line(p + "-B", 2))));
        long a = complaint(1, p + "-A");
        long b = complaint(2, p + "-B");
        jdbc.update("INSERT INTO investigation (complaint_a_id,complaint_b_id,created_by) VALUES (?,?,'quality')", a, b);
        long id = jdbc.queryForObject("SELECT id FROM investigation WHERE complaint_a_id=?", Long.class, a);
        return new Example(p, id, lot(source), lot(p + "-A"), lot(p + "-C"));
    }

    private void make(String lot, long item, long qty, PostingRequests.Line... lines) {
        postings.produce(new PostingRequests.Production("make-" + lot, item, lot, BigDecimal.valueOf(qty), List.of(lines)));
    }

    private long complaint(int store, String number) {
        long id = lot(number);
        jdbc.update("""
                INSERT INTO complaint (store_id,lot_id,ship_line_id,description,created_by)
                SELECT ?,?,sl.id,'门店投诉','store' FROM ship_line sl JOIN shipment s ON s.id=sl.shipment_id
                WHERE s.store_id=? AND sl.lot_id=? ORDER BY sl.id LIMIT 1
                """, store, id, store, id);
        return jdbc.queryForObject("SELECT id FROM complaint WHERE lot_id=?", Long.class, id);
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

    private long lot(String number) {
        return jdbc.queryForObject("SELECT id FROM lot WHERE lot_no=?", Long.class, number);
    }

    private static PostingRequests.Line line(String lot, long n) {
        return new PostingRequests.Line(lot, BigDecimal.valueOf(n));
    }

    private static RecallService.Feedback feedback(long lot, long received, long remaining, long sold, String note) {
        return new RecallService.Feedback(lot, BigDecimal.valueOf(received), BigDecimal.valueOf(remaining),
                BigDecimal.valueOf(sold), note);
    }

    private MockHttpSession session(String role, Long storeId) {
        var session = new MockHttpSession();
        session.setAttribute(SessionUser.KEY, new SessionUser("test-" + role, role, storeId, role));
        return session;
    }
}
