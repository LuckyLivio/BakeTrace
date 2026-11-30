package cn.baketrace.warehouse;

import java.util.List;
import java.util.Set;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"spring.datasource.url=jdbc:h2:mem:case_trace;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa","spring.datasource.password="})
@AutoConfigureMockMvc
@Sql(scripts="/trace_cases_fixture.sql", executionPhase=Sql.ExecutionPhase.BEFORE_TEST_CLASS)
class TraceCasesTest {
    @Autowired TraceService trace;
    @Autowired TransactionTemplate transaction;
    @Autowired MockMvc http;
    @Autowired ObjectMapper json;

    @Test
    void actualLinesPreserveDistinctPathsAndAmountsAreCountedOncePerLotOrShipmentLine() {
        var comparison = trace.compare("CAKE-A","CAKE-B");
        assertThat(comparison.common()).extracting(c -> c.lot().lotNo())
                .containsExactlyInAnyOrder("RAW-B","RAW-M");
        var butter = comparison.common().stream().filter(c -> c.lot().id() == 101).findFirst().orElseThrow();
        assertThat(butter.pathsA()).hasSize(3);
        assertThat(butter.pathsB()).hasSize(1);
        assertThat(butter.pathsA()).anySatisfy(path -> {
            assertThat(path).extracting(TraceMapper.Edge::documentNo).containsExactly("P-F","P-A");
            assertThat(path.get(0).lineNo()).isEqualTo(1);
            assertThat(path.get(0).quantity()).isEqualTo("2.125");
        });
        var none = trace.compare("CAKE-A", "CAKE-X");
        assertThat(none.common()).isEmpty();
        assertThat(none.ancestorsA()).hasSize(2);
        assertThat(none.ancestorsB()).extracting(e -> e.lot().receiptNo()).containsExactly("R-X");
        var preview = trace.preview("CAKE-A","CAKE-B",List.of(101L,102L));
        assertThat(preview.affected()).extracting(e -> e.lot().id()).containsExactlyInAnyOrder(101L,102L,111L,121L,122L);
        var cake = preview.affected().stream().filter(e -> e.lot().id() == 121).findFirst().orElseThrow();
        assertThat(cake.paths()).hasSize(4);
        assertThat(cake.lot().onHand()).isEqualTo("2");
        var east = preview.stores().stream().filter(s -> s.storeId()==1 && s.lotId()==121).toList();
        assertThat(east).extracting(TraceMapper.StoreQuantity::quantity).containsExactly("6");
        assertThatThrownBy(() -> trace.preview("CAKE-A","CAKE-B",List.of(103L))).isInstanceOf(ApiProblem.class);
    }

    @Test
    void scopedComplaintsAreLinkedToOriginalShipmentRowsAndPairCanBeReopened() throws Exception {
        var east = login("east","STORE",1L);
        var west = login("west","STORE",2L);
        var qc = login("qc","QUALITY",null);
        http.perform(get("/api/complaints/matches").session(east).param("lotNo","CAKE-B"))
                .andExpect(status().isOk()).andExpect(content().json("[]"));
        http.perform(post("/api/complaints").session(east).contentType(APPLICATION_JSON)
                .content("{\"lotNo\":\"CAKE-A\",\"shipLineId\":403,\"description\":\"异店行\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_SHIP_LINE"));
        var a = http.perform(post("/api/complaints").session(east).contentType(APPLICATION_JSON)
                        .content("{\"lotNo\":\"CAKE-A\",\"description\":\"只知道批号\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.matches.length()").value(2))
                .andExpect(jsonPath("$.matches[0].documentNo").value("SH-E"))
                .andExpect(jsonPath("$.shipLineId").doesNotExist()).andReturn();
        long aId = json.readTree(a.getResponse().getContentAsByteArray()).get("id").asLong();
        var b = http.perform(post("/api/complaints").session(west).contentType(APPLICATION_JSON)
                        .content("{\"lotNo\":\"CAKE-B\",\"shipLineId\":404,\"description\":\"指定原始明细\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.shipLineId").value(404)).andReturn();
        long bId = json.readTree(b.getResponse().getContentAsByteArray()).get("id").asLong();
        http.perform(get("/api/complaints").session(east)).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].complaintNo").value("TS-"+aId));
        http.perform(post("/api/investigations").session(east).contentType(APPLICATION_JSON)
            .content("{\"complaintAId\":"+aId+",\"complaintBId\":"+bId+"}")).andExpect(status().isForbidden());
        var opened = http.perform(post("/api/investigations").session(qc).contentType(APPLICATION_JSON)
                        .content("{\"complaintAId\":"+aId+",\"complaintBId\":"+bId+"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.comparison.common.length()").value(2)).andReturn();
        long id = json.readTree(opened.getResponse().getContentAsByteArray()).get("id").asLong();
        http.perform(post("/api/investigations").session(qc).contentType(APPLICATION_JSON)
                .content("{\"complaintAId\":"+bId+",\"complaintBId\":"+aId+"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
        http.perform(get("/api/investigations/"+id).session(qc))
                .andExpect(jsonPath("$.complaintA.matches[1].lineNo").value(2));
        Set<Long> affected = transaction.execute(s -> trace.recheck(id,List.of(101L)));
        assertThat(affected).containsExactlyInAnyOrder(101L,111L,121L,122L);
    }

    private MockHttpSession login(String name, String role, Long storeId) {
        var session = new MockHttpSession();
        session.setAttribute(SessionUser.KEY, new SessionUser(name, role, storeId, name));
        return session;
    }
}
