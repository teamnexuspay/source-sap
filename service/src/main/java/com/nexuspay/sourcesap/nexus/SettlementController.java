package com.nexuspay.sourcesap.nexus;

import com.nexuspay.sourcesap.iso20022.Direction;
import com.nexuspay.sourcesap.iso20022.ValidationResult;
import com.nexuspay.sourcesap.iso20022.XsdValidator;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SettlementController {

    public record SettlementResponse(String status, String mode, List<String> errors) { }

    private final XsdValidator xsdValidator;
    private final ProcessingModeResolver modeResolver;
    private final JdbcTemplate jdbcTemplate;

    public SettlementController(
            XsdValidator xsdValidator,
            ProcessingModeResolver modeResolver,
            JdbcTemplate jdbcTemplate) {
        this.xsdValidator = xsdValidator;
        this.modeResolver = modeResolver;
        this.jdbcTemplate = jdbcTemplate;
    }

    @PostMapping(path = "/iso20022/pacs008", consumes = {MediaType.APPLICATION_XML_VALUE, MediaType.TEXT_XML_VALUE})
    public ResponseEntity<SettlementResponse> submit(
            @RequestBody byte[] message,
            @RequestHeader(name = "X-Test-Mode", required = false) String testMode,
            @RequestHeader(name = "X-Demo-Mode", required = false) String demoMode) {
        ProcessingMode mode = modeResolver.resolve(testMode, demoMode);
        ValidationResult validation = xsdValidator.validate(message, Direction.INBOUND);
        if (!validation.valid()) {
            List<String> errors = validation.errors().stream()
                    .map(error -> "line " + error.line() + ": " + error.text())
                    .toList();
            return response(HttpStatus.BAD_REQUEST.value(), mode,
                    new SettlementResponse("rejected", mode.wireValue(), errors), testMode, demoMode);
        }

        String messageName = validation.message().orElseThrow().messageName();
        jdbcTemplate.update(
                "insert into message_log (direction, message_name, msg_id, uetr, xml, mode) values (?, ?, ?, ?, ?, ?)",
                "RECEIVED",
                messageName,
                UUID.randomUUID().toString().replace("-", ""),
                null,
                new String(message, StandardCharsets.UTF_8),
                mode.wireValue());

        SettlementResponse body = new SettlementResponse("accepted", mode.wireValue(), List.of());
        return response(HttpStatus.ACCEPTED.value(), mode, body, testMode, demoMode);
    }

    private static ResponseEntity<SettlementResponse> response(
            int status, ProcessingMode mode, SettlementResponse body, String testMode, String demoMode) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Processing-Mode", mode.wireValue());
        if (isTrue(testMode)) {
            headers.set("X-Test-Mode", "true");
        }
        if (isTrue(demoMode)) {
            headers.set("X-Demo-Mode", "true");
        }
        return ResponseEntity.status(status).headers(headers).body(body);
    }

    private static boolean isTrue(String value) {
        return "true".equalsIgnoreCase(value);
    }
}
