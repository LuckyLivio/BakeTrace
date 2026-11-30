package cn.baketrace.warehouse;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:documents;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa", "spring.datasource.password="
})
@AutoConfigureMockMvc
@org.springframework.context.annotation.Import(WarehouseTestSession.class)
class DocumentReadApiTest {
    @Autowired MockMvc http;

    @Test
    @Sql(statements = {
            "INSERT INTO lot (id,item_id,lot_no,on_hand,status) VALUES (11,1,'READ-B',0,'OPEN'), (12,3,'READ-C',3,'OPEN')",
            "INSERT INTO receipt (lot_id,receipt_no,quantity,source_ref,request_id) VALUES (11,'RK-R',12.345,'PO-R','R')",
            "INSERT INTO production (id,document_no,request_id,output_lot_id,output_quantity) VALUES (21,'SC-R','P',12,5)",
            "INSERT INTO prod_input (production_id,line_no,input_lot_id,quantity) VALUES (21,2,11,2.34), (21,1,11,10.005)",
            "INSERT INTO shipment (id,document_no,request_id,store_id) VALUES (31,'CK-R','S',2)",
            "INSERT INTO ship_line (shipment_id,line_no,lot_id,quantity) VALUES (31,1,12,2)"
    })
    void sourceNumbersLeadToPostedDocumentsIncludingSeparateLinesForTheSameLot() throws Exception {
        http.perform(get("/api/output-items")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].category").value("SEMI"))
                .andExpect(jsonPath("$[1].name").value("奶油蛋糕")).andExpect(jsonPath("$.length()").value(4));
        http.perform(get("/api/stores")).andExpect(status().isOk())
                .andExpect(jsonPath("$[1].id").value(2)).andExpect(jsonPath("$[1].name").value("西店"));
        http.perform(get("/api/lots").param("lotNo", "READ-B")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].category").value("RAW")).andExpect(jsonPath("$[0].sourceType").value("RECEIPT"))
                .andExpect(jsonPath("$[0].sourceNo").value("RK-R")).andExpect(jsonPath("$[0].receiptNo").value("RK-R"));
        http.perform(get("/api/lots").param("lotNo", "READ-C")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].category").value("FINISHED")).andExpect(jsonPath("$[0].status").value("OPEN"))
                .andExpect(jsonPath("$[0].onHand").value("3")).andExpect(jsonPath("$[0].sourceType").value("PRODUCTION"))
                .andExpect(jsonPath("$[0].sourceNo").value("SC-R"));
        http.perform(get("/api/documents/receipt/RK-R")).andExpect(status().isOk())
                .andExpect(jsonPath("$.sourceRef").value("PO-R")).andExpect(jsonPath("$.lines[0].quantity").value("12.345"));
        http.perform(get("/api/documents/production/SC-R")).andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("production")).andExpect(jsonPath("$.documentNo").value("SC-R"))
                .andExpect(jsonPath("$.outputQuantity").value("5")).andExpect(jsonPath("$.outputLotNo").value("READ-C"))
                .andExpect(jsonPath("$.lines.length()").value(2))
                .andExpect(jsonPath("$.lines[0].lineNo").value(1)).andExpect(jsonPath("$.lines[0].quantity").value("10.005"))
                .andExpect(jsonPath("$.lines[1].lotNo").value("READ-B")).andExpect(jsonPath("$.lines[1].quantity").value("2.34"));
        http.perform(get("/api/documents/shipment/CK-R")).andExpect(status().isOk())
                .andExpect(jsonPath("$.storeName").value("西店")).andExpect(jsonPath("$.lines[0].lotNo").value("READ-C"))
                .andExpect(jsonPath("$.lines[0].quantity").value("2")).andExpect(jsonPath("$.lines[0].unit").value("件"));
    }

    @Test
    void absentOrInvalidDocumentIsReportedExplicitly() throws Exception {
        http.perform(get("/api/documents/receipt/missing")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("DOCUMENT_NOT_FOUND"));
        http.perform(get("/api/documents/other/missing")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_DOCUMENT_TYPE"));
    }
}
