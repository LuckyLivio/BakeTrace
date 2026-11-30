package cn.baketrace.warehouse;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;

import org.apache.ibatis.annotations.*;

@Mapper
public interface PostingMapper {
    record Stock(long id, String lotNo, String category, String unit, String status, BigDecimal onHand) {}
    record OutputItem(long id, String category, String unit) {}
    record ProductionHead(long id, String documentNo, long itemId, String lotNo, BigDecimal quantity) {}
    record ShipmentHead(long id, String documentNo, long storeId) {}
    record Detail(int lineNo, long lotId, BigDecimal quantity) {}

    @Select("""
            <script>
            SELECT l.id, l.lot_no, i.category, i.unit, l.status, l.on_hand
            FROM lot l JOIN item i ON i.id = l.item_id
            WHERE l.lot_no IN
            <foreach item="number" collection="numbers" open="(" separator="," close=")">#{number}</foreach>
            </script>
            """)
    List<Stock> stock(@Param("numbers") Collection<String> numbers);

    @Select("SELECT id, category, unit FROM item WHERE id = #{id} AND category IN ('SEMI', 'FINISHED')")
    OutputItem outputItem(long id);

    @Select("""
            SELECT r.document_no FROM recall_lot rl JOIN recall r ON r.id = rl.recall_id
            WHERE rl.lot_id = #{id} ORDER BY r.id LIMIT 1
            """)
    String firstRecallForLot(long id);

    @Select("SELECT COUNT(*) FROM store WHERE id = #{id}")
    int countStore(long id);

    @Update("UPDATE lot SET on_hand = on_hand - #{amount} WHERE id = #{id} AND status = 'OPEN' AND on_hand >= #{amount}")
    int deduct(@Param("id") long id, @Param("amount") BigDecimal amount);

    @Insert("""
            INSERT INTO lot (item_id, lot_no, on_hand, status)
            VALUES (#{outputItemId}, #{outputLotNo}, #{outputQuantity}, 'OPEN')
            """)
    void insertOutput(PostingRequests.Production request);

    @Select("SELECT COALESCE(MAX(id), 0) + 1 FROM production")
    long nextProductionId();

    @Select("SELECT COALESCE(MAX(id), 0) + 1 FROM shipment")
    long nextShipmentId();

    @Insert("""
            INSERT INTO production (id, document_no, request_id, output_lot_id, output_quantity)
            SELECT #{id}, #{number}, #{request.requestId}, id, #{request.outputQuantity} FROM lot WHERE lot_no = #{request.outputLotNo}
            """)
    void insertProduction(@Param("id") long id, @Param("number") String number, @Param("request") PostingRequests.Production request);

    @Insert("INSERT INTO shipment (id, document_no, request_id, store_id) VALUES (#{id}, #{number}, #{request.requestId}, #{request.storeId})")
    void insertShipment(@Param("id") long id, @Param("number") String number, @Param("request") PostingRequests.Shipment request);

    @Select("""
            SELECT p.id, p.document_no, l.item_id, l.lot_no, p.output_quantity
            FROM production p JOIN lot l ON l.id = p.output_lot_id WHERE p.request_id = #{requestId}
            """)
    ProductionHead production(String requestId);

    @Select("SELECT id, document_no, store_id FROM shipment WHERE request_id = #{requestId}")
    ShipmentHead shipment(String requestId);

    @Select("""
            SELECT l.lot_no, pi.quantity FROM prod_input pi JOIN lot l ON l.id = pi.input_lot_id
            WHERE pi.production_id = #{id} ORDER BY pi.line_no
            """)
    List<PostingRequests.Line> productionLines(long id);

    @Select("""
            SELECT l.lot_no, sl.quantity FROM ship_line sl JOIN lot l ON l.id = sl.lot_id
            WHERE sl.shipment_id = #{id} ORDER BY sl.line_no
            """)
    List<PostingRequests.Line> shipmentLines(long id);

    @Insert("""
            INSERT INTO prod_input (production_id, line_no, input_lot_id, quantity)
            VALUES (#{id}, #{line.lineNo}, #{line.lotId}, #{line.quantity})
            """)
    void insertInput(@Param("id") long productionId, @Param("line") Detail line);

    @Insert("""
            INSERT INTO ship_line (shipment_id, line_no, lot_id, quantity)
            VALUES (#{id}, #{line.lineNo}, #{line.lotId}, #{line.quantity})
            """)
    void insertShipLine(@Param("id") long shipmentId, @Param("line") Detail line);
}
