package cn.baketrace.warehouse;

import java.math.BigDecimal;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface DocumentReadMapper {
    record OutputItem(long id, String name, String category, String unit) {}
    record Store(long id, String name) {}
    record Receipt(String documentNo, String sourceRef, String lotNo, String itemName, BigDecimal quantity,
                   String unit) {}
    record Production(long id, String documentNo, String lotNo, String itemName, BigDecimal quantity, String unit) {}
    record Shipment(long id, String documentNo, String storeName) {}
    record Line(int lineNo, String lotNo, String itemName, @JsonIgnore BigDecimal amount, String unit) {
        @JsonProperty("quantity")
        public String quantity() {
            return amount.stripTrailingZeros().toPlainString();
        }
    }

    @Select("SELECT id, name, category, unit FROM item WHERE category IN ('SEMI', 'FINISHED') ORDER BY id")
    List<OutputItem> outputItems();

    @Select("SELECT id, name FROM store ORDER BY id")
    List<Store> stores();

    @Select("""
            SELECT r.receipt_no, r.source_ref, l.lot_no, i.name, r.quantity, i.unit
            FROM receipt r JOIN lot l ON l.id = r.lot_id JOIN item i ON i.id = l.item_id
            WHERE r.receipt_no = #{no}
            """)
    Receipt receipt(String no);

    @Select("""
            SELECT p.id, p.document_no, l.lot_no, i.name, p.output_quantity, i.unit
            FROM production p JOIN lot l ON l.id = p.output_lot_id JOIN item i ON i.id = l.item_id
            WHERE p.document_no = #{no}
            """)
    Production production(String no);

    @Select("""
            SELECT pi.line_no, l.lot_no, i.name, pi.quantity, i.unit
            FROM prod_input pi JOIN lot l ON l.id = pi.input_lot_id JOIN item i ON i.id = l.item_id
            WHERE pi.production_id = #{id} ORDER BY pi.line_no
            """)
    List<Line> inputLines(long id);

    @Select("""
            SELECT s.id, s.document_no, st.name FROM shipment s JOIN store st ON st.id = s.store_id
            WHERE s.document_no = #{no}
            """)
    Shipment shipment(String no);

    @Select("""
            SELECT sl.line_no, l.lot_no, i.name, sl.quantity, i.unit
            FROM ship_line sl JOIN lot l ON l.id = sl.lot_id JOIN item i ON i.id = l.item_id
            WHERE sl.shipment_id = #{id} ORDER BY sl.line_no
            """)
    List<Line> shipmentLines(long id);
}
