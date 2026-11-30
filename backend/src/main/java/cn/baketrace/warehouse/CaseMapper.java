package cn.baketrace.warehouse;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.apache.ibatis.annotations.*;

@Mapper
public interface CaseMapper {
    record Match(long shipLineId, long storeId, String storeName, String documentNo, int lineNo,
                 String lotNo, String itemName, @JsonIgnore BigDecimal amount, String unit) {
        @JsonProperty("quantity")
        public String quantity() { return amount.stripTrailingZeros().toPlainString(); }
    }
    record Complaint(long id, long storeId, String storeName, long lotId, String lotNo, String itemName,
                     Long shipLineId, String description, String createdBy, LocalDateTime createdAt) {}
    record Investigation(long id, long complaintAId, long complaintBId, String createdBy, LocalDateTime createdAt) {}
    class GeneratedId {
        public Long id;
    }

    String MATCH = """
            SELECT sl.id, s.store_id, st.name AS store_name, s.document_no, sl.line_no, l.lot_no,
                   i.name AS item_name, sl.quantity, i.unit
            FROM ship_line sl JOIN shipment s ON s.id=sl.shipment_id JOIN store st ON st.id=s.store_id
            JOIN lot l ON l.id=sl.lot_id JOIN item i ON i.id=l.item_id
            """;

    @Select(MATCH + " WHERE s.store_id=#{storeId} AND l.lot_no=#{lotNo} AND i.category='FINISHED' ORDER BY s.id,sl.line_no")
    List<Match> matches(@Param("storeId") long storeId, @Param("lotNo") String lotNo);

    @Select(MATCH + " JOIN complaint_match m ON m.ship_line_id=sl.id WHERE m.complaint_id=#{id} ORDER BY s.id,sl.line_no")
    List<Match> complaintMatches(long id);

    @Insert("INSERT INTO complaint_match(complaint_id,ship_line_id) VALUES(#{id},#{line})")
    void addMatch(@Param("id") long id, @Param("line") long line);

    @Insert("""
            INSERT INTO complaint(store_id,lot_id,ship_line_id,description,created_by)
            VALUES (#{storeId},#{lotId},#{shipLineId},#{description},#{username})
            """)
    @Options(useGeneratedKeys=true, keyProperty="key.id")
    void insertComplaint(@Param("key") GeneratedId key, @Param("storeId") long storeId, @Param("lotId") long lotId,
                         @Param("shipLineId") Long shipLineId, @Param("description") String description,
                         @Param("username") String username);

    String COMPLAINT = """
            SELECT c.id, st.id AS store_id, st.name AS store_name, l.id AS lot_id, l.lot_no, i.name AS item_name,
                   c.ship_line_id, c.description, c.created_by, c.created_at
            FROM complaint c JOIN store st ON st.id=c.store_id JOIN lot l ON l.id=c.lot_id JOIN item i ON i.id=l.item_id
            """;

    @Select(COMPLAINT + " WHERE c.id=#{id}")
    Complaint complaint(long id);

    @Select("<script>" + COMPLAINT + "<if test='storeId != null'> WHERE c.store_id=#{storeId}</if> ORDER BY c.id DESC</script>")
    List<Complaint> complaints(@Param("storeId") Long storeId);

    @Insert("""
            INSERT INTO investigation(complaint_a_id,complaint_b_id,created_by) VALUES(#{a},#{b},#{username})
            """)
    @Options(useGeneratedKeys=true, keyProperty="key.id")
    void insertInvestigation(@Param("key") GeneratedId key, @Param("a") long a, @Param("b") long b,
                             @Param("username") String username);

    String INVESTIGATION = "SELECT id,complaint_a_id,complaint_b_id,created_by,created_at FROM investigation";

    @Select(INVESTIGATION + " WHERE id=#{id}")
    Investigation investigation(long id);

    @Select("SELECT id FROM complaint WHERE id=#{id} FOR UPDATE")
    Long lockComplaint(long id);

    @Select(INVESTIGATION + " WHERE complaint_a_id=#{a} AND complaint_b_id=#{b}")
    Investigation pair(@Param("a") long a, @Param("b") long b);

    @Select(INVESTIGATION + " ORDER BY id DESC")
    List<Investigation> investigations();
}
