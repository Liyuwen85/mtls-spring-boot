package com.example.demo.push;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.NoSuchElementException;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PushController.class)
class PushControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private PushService pushService;

    @Test
    void listClientsReturnsJson() throws Exception {
        when(pushService.listClients()).thenReturn(List.of(
                new PushClientView("channel-1", "127.0.0.1:8443", true, true, true, true)));

        mockMvc.perform(get("/api/push/clients"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].channelId").value("channel-1"))
                .andExpect(jsonPath("$[0].ackTrackingEnabled").value(true));
    }

    @Test
    void pushTextReturnsResponseBody() throws Exception {
        when(pushService.pushText(any(PushTextRequest.class))).thenReturn(new PushTextResponse(
                false,
                "channel-1",
                5,
                1,
                1,
                List.of(new PushDispatchResult("channel-1", "127.0.0.1:8443", true, true, 42L, true, true, true))));

        mockMvc.perform(post("/api/push/text")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"channelId":"channel-1","message":"hello"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.acceptedChannels").value(1))
                .andExpect(jsonPath("$.results[0].packetId").value(42));
    }

    @Test
    void pushTextMapsMissingChannelTo404() throws Exception {
        when(pushService.pushText(any(PushTextRequest.class)))
                .thenThrow(new NoSuchElementException("channel not found: missing"));

        mockMvc.perform(post("/api/push/text")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"channelId":"missing","message":"hello"}
                                """))
                .andExpect(status().isNotFound());
    }

    @Test
    void pushTextMapsValidationFailureTo400() throws Exception {
        when(pushService.pushText(any(PushTextRequest.class)))
                .thenThrow(new IllegalArgumentException("message must not be blank"));

        mockMvc.perform(post("/api/push/text")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"message":" "}
                                """))
                .andExpect(status().isBadRequest());
    }
}
