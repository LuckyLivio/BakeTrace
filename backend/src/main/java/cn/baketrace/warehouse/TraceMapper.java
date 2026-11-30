package cn.baketrace.warehouse;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface TraceMapper {
    record Lot(long id, String lotNo, String itemName, String category, String unit,
               @JsonIgnore BigDecimal stock, String status, String receiptNo) {
        @JsonProperty("onHand")
        public String onHand() { return stock.stripTrailingZeros().toPlainString(); }
    }

    record Edge(long inputLotId, String inputLotNo, String inputItemName,
                long outputLotId, String outputLotNo, String outputItemName,
                String documentNo, int lineNo, @JsonIgnore BigDecimal used, String unit) {
        @JsonProperty("quantity")
        public String quantity() { return used.stripTrailingZeros().toPlainString(); }
    }

    record StoreQuantity(long storeId, String storeName, long lotId, String lotNo, String itemName,
                         @JsonIgnore BigDecimal shipped, String unit) {
        @JsonProperty("quantity")
        public String quantity() { return shipped.stripTrailingZeros().toPlainString(); }
    }

    String LOT_SELECT = """
            SELECT l.id, l.lot_no, i.name, i.category, i.unit, l.on_hand, l.status, r.receipt_no
            FROM lot l JOIN item i ON i.id=l.item_id LEFT JOIN receipt r ON r.lot_id=l.id
            """;
    String EDGE_SELECT = """
            SELECT inp.id AS input_id, inp.lot_no AS input_no, i.name AS input_item_name,
                   outp.id AS output_id, outp.lot_no AS output_no, oi.name AS output_item_name,
                   p.document_no, pi.line_no, pi.quantity, i.unit
            FROM prod_input pi JOIN production p ON p.id=pi.production_id
            JOIN lot inp ON inp.id=pi.input_lot_id JOIN item i ON i.id=inp.item_id
            JOIN lot outp ON outp.id=p.output_lot_id JOIN item oi ON oi.id=outp.item_id
            """;
    String IDS = "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>";

    @Select(LOT_SELECT + " WHERE l.lot_no=#{no}")
    Lot byNumber(String no);

    @Select("<script>" + LOT_SELECT + " WHERE l.id IN " + IDS + " ORDER BY l.lot_no</script>")
    List<Lot> lots(@Param("ids") Collection<Long> ids);

    @Select("<script>" + EDGE_SELECT + " WHERE p.output_lot_id IN " + IDS
            + " ORDER BY p.id, pi.line_no</script>")
    List<Edge> inputs(@Param("ids") Collection<Long> ids);

    @Select("<script>" + EDGE_SELECT + " WHERE pi.input_lot_id IN " + IDS
            + " ORDER BY p.id, pi.line_no</script>")
    List<Edge> outputs(@Param("ids") Collection<Long> ids);

    @Select("<script>" + """
            SELECT s.store_id, st.name AS store_name, l.id, l.lot_no, i.name AS item_name, SUM(sl.quantity) AS shipped, i.unit
            FROM ship_line sl JOIN shipment s ON s.id=sl.shipment_id JOIN store st ON st.id=s.store_id
            JOIN lot l ON l.id=sl.lot_id JOIN item i ON i.id=l.item_id
            WHERE i.category='FINISHED' AND sl.lot_id IN
            """ + IDS + """
            GROUP BY s.store_id, st.name, l.id, l.lot_no, i.name, i.unit
            ORDER BY s.store_id, l.lot_no
            </script>""")
    List<StoreQuantity> storeQuantities(@Param("ids") Collection<Long> ids);
}
