package com.openclaw.integration;

import com.openclaw.bot.openclaw.OpenClawReplyClient;
import com.openclaw.model.Order;
import com.openclaw.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;

import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "bot.mode=openclaw",
        "openclaw.webhook.token=test-webhook-token"
})
@AutoConfigureMockMvc
class ControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OrderRepository orderRepository;

    @MockBean
    private OpenClawReplyClient openClawReplyClient;

    @BeforeEach
    void setUp() {
        orderRepository.deleteAll();
    }

    @Test
    void webhookReturnsUnauthorizedWhenAuthorizationHeaderIsMissing() throws Exception {
        mockMvc.perform(post("/webhook/openclaw/message")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void webhookReturnsUnauthorizedWhenTokenIsInvalid() throws Exception {
        mockMvc.perform(post("/webhook/openclaw/message")
                        .header("Authorization", "Bearer wrong-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void reminderEndpointDeliversMessagesForPendingOrdersOlderThan24Hours() throws Exception {
        Order order = new Order();
        order.setSource("TELEGRAM");
        order.setCustomerId("123456");
        order.setCustomerName("Reminder Test");
        order.setStatus(Order.OrderStatus.PENDING);
        order.setCreatedAt(Instant.now().minusSeconds(25 * 60 * 60));
        order.setTotalUah(BigDecimal.valueOf(14990));
        orderRepository.save(order);

        mockMvc.perform(post("/webhook/openclaw/reminder")
                        .header("Authorization", "Bearer test-webhook-token"))
                .andExpect(status().isOk());

        verify(openClawReplyClient).deliver(contains("pending"), eq("telegram"), eq("123456"));
    }

    @Test
    void dashboardRendersWhenDatabaseIsEmpty() throws Exception {
        mockMvc.perform(get("/dashboard"))
                .andExpect(status().isOk());
    }
}

