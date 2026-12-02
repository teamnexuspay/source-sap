package com.nexuspay.sourcesap;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
class SourceSapApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void contextLoadsWithInMemoryProfile() {
    }

    @Test
    void validInboundMessageIsAcceptedAndModeIsStored() throws Exception {
        byte[] sample = sample();

        mockMvc.perform(post("/iso20022/pacs008")
                        .contentType(MediaType.APPLICATION_XML)
                        .content(sample))
                .andExpect(status().isAccepted())
                .andExpect(header().string("X-Processing-Mode", "mock"))
                .andExpect(jsonPath("$.mode").value("mock"));

        Integer records = jdbcTemplate.queryForObject(
                "select count(*) from message_log where direction = 'RECEIVED' and mode = 'mock'",
                Integer.class);
        org.junit.jupiter.api.Assertions.assertEquals(1, records);
    }

    @Test
    void invalidInboundMessageIsRejectedWithBadRequest() throws Exception {
        String invalid = new String(sample(), StandardCharsets.UTF_8)
                .replace("<ChrgBr>DEBT</ChrgBr>", "<ChrgBr>XXXX</ChrgBr>");

        mockMvc.perform(post("/iso20022/pacs008")
                        .contentType(MediaType.APPLICATION_XML)
                        .content(invalid))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("X-Processing-Mode", "mock"))
                .andExpect(jsonPath("$.status").value("rejected"));
    }

    @Test
    void rootRedirectsToSwagger() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", "/swagger-ui/index.html"));
    }

    private static byte[] sample() throws IOException {
        return Files.readAllBytes(Path.of(
                System.getProperty("nexus.samples", "../contracts/samples"),
                "pacs.008.001.13_inbound.xml"));
    }
}
