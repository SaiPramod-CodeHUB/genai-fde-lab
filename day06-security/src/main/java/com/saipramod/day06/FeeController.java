package com.saipramod.day06;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** The protected payment endpoints. */
@RestController
public class FeeController {

    /** Any authenticated user: GET /fees/card → {"type":"CARD","international":false,"fee":1.5} */
    @GetMapping("/fees/{type}")
    public Map<String, Object> fee(@PathVariable String type,
                                   @RequestParam(defaultValue = "false") boolean international) {
        return Map.of(
                "type", type.toUpperCase(),
                "international", international,
                "fee", FeeService.fee(type, international));
    }

    /** ADMIN only: GET /admin/fees → the whole table.
     *  A USER token here gets 403 — authenticated, but forbidden. */
    @GetMapping("/admin/fees")
    public Map<String, Object> allFees() {
        return Map.of(
                "CARD_DOMESTIC", 1.50,
                "CARD_INTERNATIONAL", 2.90,
                "UPI", 0.0,
                "CASH", 0.50);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> badType(IllegalArgumentException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Map.of("error", e.getMessage()));
    }
}
