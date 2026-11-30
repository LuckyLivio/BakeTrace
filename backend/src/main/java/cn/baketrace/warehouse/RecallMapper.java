package cn.baketrace.warehouse;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.apache.ibatis.annotations.*;

@Mapper
public interface RecallMapper {
    record Head(@JsonIgnore long id, String recallNo, long investigationId, String reason, String confirmedBy,
                LocalDateTime createdAt) {}
    record FrozenLot(long lotId, String lotNo, String itemName, String category, String unit,
                     @JsonIgnore BigDecimal snapshot) {
        @JsonProperty("frozenQuantity")
        public String frozenQuantity() { return snapshot.stripTrailingZeros().toPlainString(); }
    }
    record Task(long id, String recallNo, long storeId, String storeName, String status,
                String completedBy, LocalDateTime completedAt,
                @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal totalExpected) {}
    record TaskLine(long lotId, String lotNo, String itemName,
                    @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal expected,
                    @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal received,
                    @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal remaining,
                    @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal sold, String note) {}

    String HEAD = "SELECT id,document_no,investigation_id,reason,confirmed_by,created_at FROM recall ";
    String LOTS = """
            SELECT l.id,l.lot_no,i.name,i.category,i.unit,rl.frozen_quantity
            FROM recall_lot rl JOIN lot l ON l.id=rl.lot_id JOIN item i ON i.id=l.item_id
            """;
    String TASKS = """
            SELECT t.id,r.document_no,t.store_id,s.name,t.status,t.completed_by,t.completed_at,
                   (SELECT SUM(tl.expected_quantity) FROM task_line tl WHERE tl.task_id=t.id)
            FROM store_task t JOIN recall r ON r.id=t.recall_id JOIN store s ON s.id=t.store_id
            """;

    @Select(HEAD + "WHERE investigation_id=#{id}")
    Head forInvestigation(long id);

    @Select(HEAD + "WHERE document_no=#{number}")
    Head byNumber(String number);

    @Select(HEAD + "ORDER BY id DESC")
    List<Head> all();

    @Select("SELECT COALESCE(MAX(id),0)+1 FROM recall")
    long nextId();

    @Insert("""
            INSERT INTO recall (id,document_no,investigation_id,reason,confirmed_by)
            VALUES (#{id},#{number},#{investigation},#{reason},#{user})
            """)
    void insertHead(@Param("id") long id, @Param("number") String number, @Param("investigation") long investigation,
                    @Param("reason") String reason, @Param("user") String user);

    @Insert("""
            <script>
            INSERT INTO recall_root (recall_id,lot_id) VALUES
            <foreach collection="roots" item="root" separator=",">(#{id},#{root})</foreach>
            </script>
            """)
    void insertRoots(@Param("id") long id, @Param("roots") Collection<Long> roots);

    @Select("SELECT lot_id FROM recall_root WHERE recall_id=#{id}")
    List<Long> rootIds(long id);

    @Insert("""
            <script>
            INSERT INTO recall_lot (recall_id,lot_id,frozen_quantity)
            SELECT #{id},id,on_hand FROM lot WHERE id IN
            <foreach collection="lots" item="lot" open="(" separator="," close=")">#{lot}</foreach>
            </script>
            """)
    int snapshot(@Param("id") long id, @Param("lots") Collection<Long> lots);

    @Update("UPDATE lot SET status='HELD' WHERE id IN (SELECT lot_id FROM recall_lot WHERE recall_id=#{id})")
    void holdLots(long id);

    // 所有已提交出库都是实发，受影响批次以唯一范围表筛选，避免多条投料路径放大发货量。
    @Insert("""
            INSERT INTO store_task (recall_id,store_id)
            SELECT DISTINCT #{id},s.store_id
            FROM shipment s JOIN ship_line sl ON sl.shipment_id=s.id
            JOIN lot l ON l.id=sl.lot_id JOIN item i ON i.id=l.item_id
            WHERE i.category='FINISHED' AND EXISTS
              (SELECT 1 FROM recall_lot rl WHERE rl.recall_id=#{id} AND rl.lot_id=sl.lot_id)
            """)
    void createTasks(long id);

    @Insert("""
            INSERT INTO task_line (task_id,lot_id,expected_quantity)
            SELECT t.id,sl.lot_id,SUM(sl.quantity)
            FROM store_task t JOIN shipment s ON s.store_id=t.store_id JOIN ship_line sl ON sl.shipment_id=s.id
            JOIN lot l ON l.id=sl.lot_id JOIN item i ON i.id=l.item_id
            WHERE t.recall_id=#{id} AND i.category='FINISHED' AND EXISTS
              (SELECT 1 FROM recall_lot rl WHERE rl.recall_id=t.recall_id AND rl.lot_id=sl.lot_id)
            GROUP BY t.id,sl.lot_id
            """)
    void createTaskLines(long id);

    @Select(LOTS + "WHERE rl.recall_id=#{id} ORDER BY l.lot_no")
    List<FrozenLot> lots(long id);

    @Select(LOTS + """
            JOIN recall_root rr ON rr.recall_id=rl.recall_id AND rr.lot_id=rl.lot_id
            WHERE rl.recall_id=#{id} ORDER BY l.lot_no
            """)
    List<FrozenLot> roots(long id);

    @Select(TASKS + "WHERE t.recall_id=#{id} ORDER BY t.store_id")
    List<Task> recallTasks(long id);

    @Select(TASKS + "WHERE t.store_id=#{id} ORDER BY t.id DESC")
    List<Task> storeTasks(long id);

    @Select(TASKS + "WHERE t.id=#{id}")
    Task task(long id);

    @Select("SELECT store_id FROM store_task WHERE id=#{id} FOR UPDATE")
    Long lockTask(long id);

    @Select("""
            SELECT l.id,l.lot_no,i.name,tl.expected_quantity,tl.received_quantity,tl.remaining_quantity,
                   tl.sold_quantity,tl.difference_note
            FROM task_line tl JOIN lot l ON l.id=tl.lot_id JOIN item i ON i.id=l.item_id
            WHERE tl.task_id=#{id} ORDER BY l.lot_no
            """)
    List<TaskLine> taskLines(long id);

    @Update("""
            UPDATE task_line SET received_quantity=#{line.received},remaining_quantity=#{line.remaining},
                sold_quantity=#{line.sold},difference_note=#{line.note}
            WHERE task_id=#{id} AND lot_id=#{line.lotId}
            """)
    void saveLine(@Param("id") long taskId, @Param("line") RecallService.Feedback line);

    @Update("UPDATE store_task SET status='COMPLETED',completed_by=#{user},completed_at=CURRENT_TIMESTAMP WHERE id=#{id}")
    void finish(@Param("id") long taskId, @Param("user") String username);
}
