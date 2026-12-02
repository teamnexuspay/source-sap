package com.nexuspay.sourcesap;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("mock")
class MockProfileTests {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void mockProfileStartsAndAcceptsValidMessagesWithoutExternalCalls() throws Exception {
        mockMvc.perform(post("/iso20022/pacs008")
                        .contentType(MediaType.APPLICATION_XML)
                        .content(sample()))
                .andExpect(status().isAccepted())
                .andExpect(header().string("X-Processing-Mode", "mock"))
                .andExpect(jsonPath("$.mode").value("mock"));
    }

    @Test
    void testModeOverridesProfileForOneRequest() throws Exception {
        mockMvc.perform(post("/iso20022/pacs008")
                        .header("X-Test-Mode", "true")
                        .contentType(MediaType.APPLICATION_XML)
                        .content(sample()))
                .andExpect(status().isAccepted())
                .andExpect(header().string("X-Test-Mode", "true"))
                .andExpect(header().string("X-Processing-Mode", "test"))
                .andExpect(jsonPath("$.mode").value("test"));
    }

    private static byte[] sample() throws IOException {
        return Files.readAllBytes(Path.of(
                System.getProperty("nexus.samples", "../contracts/samples"),
                "pacs.008.001.13_inbound.xml"));
    }
}
