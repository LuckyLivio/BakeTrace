package cn.baketrace.warehouse;

import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcBuilderCustomizer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

@TestConfiguration
class WarehouseTestSession {
    @Bean
    MockMvcBuilderCustomizer warehouseSession() {
        return builder -> builder.defaultRequest(MockMvcRequestBuilders.get("/")
                .sessionAttr(SessionUser.KEY, new SessionUser("warehouse", "WAREHOUSE", null, "仓库")));
    }
}
