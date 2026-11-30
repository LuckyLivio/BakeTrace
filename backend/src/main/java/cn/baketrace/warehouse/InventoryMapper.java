package cn.baketrace.warehouse;

import java.math.BigDecimal;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface InventoryMapper {
    record Item(long id, String name, String unit) {}

    record Lot(String itemName, String lotNo, @JsonIgnore BigDecimal stockQuantity, String unit,
               String receiptNo, String category, String sourceNo, String sourceType, String status) {
        @JsonProperty("onHand")
        public String onHand() {
            return stockQuantity.stripTrailingZeros().toPlainString();
        }
    }

    record PostedReceipt(String receiptNo, String lotNo, long itemId, BigDecimal quantity, String sourceRef, String unit) {
        boolean matches(ReceiptRequest request) {
            return itemId == request.itemId() && lotNo.equals(request.lotNo())
                    && quantity.compareTo(request.quantity()) == 0 && sourceRef.equals(request.sourceRef());
        }
    }

    @Select("SELECT id FROM inventory_guard WHERE id = 1 FOR UPDATE")
    Integer lockInventory();

    @Select("SELECT id, name, unit FROM item WHERE category = 'RAW' ORDER BY id")
    List<Item> listItems();

    @Select("SELECT id, name, unit FROM item WHERE id = #{itemId} AND category = 'RAW'")
    Item findRawItem(long itemId);

    @Select("SELECT COUNT(*) FROM lot WHERE lot_no = #{lotNo}")
    int countLot(String lotNo);

    @Select("""
            SELECT i.name, l.lot_no, l.on_hand, i.unit, r.receipt_no, i.category,
                   COALESCE(r.receipt_no, p.document_no) AS source_no,
                   CASE WHEN r.id IS NOT NULL THEN 'RECEIPT'
                        WHEN p.id IS NOT NULL THEN 'PRODUCTION' END AS source_type,
                   l.status
            FROM lot l
            JOIN item i ON i.id = l.item_id
            LEFT JOIN receipt r ON r.lot_id = l.id
            LEFT JOIN production p ON p.output_lot_id = l.id
            WHERE l.lot_no = #{lotNo}
            """)
    List<Lot> findLot(String lotNo);

    @Select("""
            SELECT r.receipt_no, l.lot_no, l.item_id, r.quantity, r.source_ref, i.unit
            FROM receipt r JOIN lot l ON l.id = r.lot_id JOIN item i ON i.id = l.item_id
            WHERE r.request_id = #{requestId}
            """)
    PostedReceipt receiptForRequest(String requestId);

    @Insert("""
            INSERT INTO lot (item_id, lot_no, on_hand, status)
            VALUES (#{itemId}, #{lotNo}, #{quantity}, 'OPEN')
            """)
    void insertLot(ReceiptRequest request);

    @Insert("""
            INSERT INTO receipt (lot_id, receipt_no, quantity, source_ref, request_id)
            SELECT id, CONCAT('RK-', id), #{quantity}, #{sourceRef}, #{requestId}
            FROM lot WHERE lot_no = #{lotNo}
            """)
    int insertReceipt(ReceiptRequest request);
}
