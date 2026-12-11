package com.company.gifthamper;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

/** HR-facing API: load the employee list and download the choices. */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final JdbcClient jdbc;
    private final String adminToken;

    public AdminController(JdbcClient jdbc, @Value("${app.admin-token}") String adminToken) {
        this.jdbc = jdbc;
        this.adminToken = adminToken;
    }

    /** Body is CSV text, one employee per line: employeeId,name,email */
    @PostMapping(value = "/employees", consumes = "text/plain")
    public String importEmployees(@RequestHeader("X-Admin-Token") String token,
                                  @RequestBody String csv) {
        check(token);
        int count = 0;
        for (String line : csv.replace("﻿", "").split("\\R")) {
            String[] f = line.split(",");
            if (f.length != 3 || f[0].trim().equalsIgnoreCase("employeeId")) {
                continue; // header, blank or malformed line
            }
            jdbc.sql("""
                    INSERT INTO employee (employee_id, full_name, email) VALUES (?, ?, ?)
                    ON DUPLICATE KEY UPDATE full_name = ?, email = ?
                    """)
                    .params(f[0].trim(), f[1].trim(), f[2].trim(), f[1].trim(), f[2].trim())
                    .update();
            count++;
        }
        return "Imported " + count + " employees\n";
    }

    @GetMapping(value = "/selections", produces = "text/csv")
    public String export(@RequestHeader("X-Admin-Token") String token) {
        check(token);
        List<String> rows = jdbc.sql("""
                        SELECT e.employee_id, e.full_name, e.email, h.name AS hamper, s.selected_at
                        FROM employee e
                        LEFT JOIN gift_selection s ON s.employee_id = e.employee_id
                        LEFT JOIN hamper h ON h.id = s.hamper_id
                        ORDER BY e.employee_id
                        """)
                .query((rs, n) -> String.join(",",
                        quote(rs.getString("employee_id")),
                        quote(rs.getString("full_name")),
                        quote(rs.getString("email")),
                        quote(rs.getString("hamper")),
                        quote(rs.getString("selected_at"))))
                .list();
        return "employee_id,name,email,hamper,selected_at_utc\n" + String.join("\n", rows) + "\n";
    }

    private static String quote(String value) {
        return value == null ? "" : "\"" + value.replace("\"", "\"\"") + "\"";
    }

    private void check(String token) {
        boolean ok = MessageDigest.isEqual(
                token.getBytes(StandardCharsets.UTF_8),
                adminToken.getBytes(StandardCharsets.UTF_8));
        if (!ok) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
    }
}
