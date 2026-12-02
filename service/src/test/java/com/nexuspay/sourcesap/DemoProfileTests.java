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
@ActiveProfiles("demo")
class DemoProfileTests {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void demoProfileStartsAndEchoesPerRequestMode() throws Exception {
        mockMvc.perform(post("/iso20022/pacs008")
                        .header("X-Demo-Mode", "true")
                        .contentType(MediaType.APPLICATION_XML)
                        .content(sample()))
                .andExpect(status().isAccepted())
                .andExpect(header().string("X-Demo-Mode", "true"))
                .andExpect(header().string("X-Processing-Mode", "demo"))
                .andExpect(jsonPath("$.mode").value("demo"));
    }

    @Test
    void liveProfileDefaultUsesLiveMode() throws Exception {
        mockMvc.perform(post("/iso20022/pacs008")
                        .contentType(MediaType.APPLICATION_XML)
                        .content(sample()))
                .andExpect(status().isAccepted())
                .andExpect(header().string("X-Processing-Mode", "live"))
                .andExpect(jsonPath("$.mode").value("live"));
    }

    private static byte[] sample() throws IOException {
        return Files.readAllBytes(Path.of(
                System.getProperty("nexus.samples", "../contracts/samples"),
                "pacs.008.001.13_inbound.xml"));
    }
}
