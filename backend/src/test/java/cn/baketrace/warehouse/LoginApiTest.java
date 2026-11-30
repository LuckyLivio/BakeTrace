package cn.baketrace.warehouse;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:login;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa", "spring.datasource.password=",
        "BT_EAST_PASSWORD=east-test-only", "BT_QC_PASSWORD=qc-test-only"})
@AutoConfigureMockMvc
class LoginApiTest {
    @Autowired MockMvc http;
    private MockHttpSession login(String name, String password) throws Exception {
        return (MockHttpSession) http.perform(post("/api/auth/login").contentType("application/json")
                .content("{\"username\":\"" + name + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk()).andReturn().getRequest().getSession(false);
    }

    @Test
    void loginIsRequiredAndWrongPasswordCannotStartSession() throws Exception {
        http.perform(get("/api/items")).andExpect(status().isUnauthorized());
        http.perform(post("/api/auth/login").contentType("application/json")
                .content("{\"username\":\"east\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized());
        var session = login("east", "east-test-only");
        http.perform(get("/api/auth/me").session(session)).andExpect(jsonPath("$.role").value("STORE"))
                .andExpect(jsonPath("$.storeId").value(1));
        http.perform(post("/api/auth/logout").session(session)).andExpect(status().isOk());
        org.assertj.core.api.Assertions.assertThat(session.isInvalid()).isTrue();
    }

    @Test
    void aClientCannotSelectPrivilegesInItsRequest() throws Exception {
        var east = login("east","east-test-only");
        http.perform(post("/api/recalls").session(east).header("X-Role","QUALITY")
                .contentType("application/json").content("{}")).andExpect(status().isForbidden());
        http.perform(get("/api/documents/shipment/CK-1").session(east)).andExpect(status().isForbidden());
        var quality = login("qc","qc-test-only");
        http.perform(post("/api/shipments").session(quality).contentType("application/json")
                .content("{}")).andExpect(status().isForbidden());
        http.perform(get("/api/complaints").session(quality)).andExpect(status().isOk());
    }
}
