package com.company.gifthamper;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/** Employee-facing API. */
@RestController
@RequestMapping("/api")
public class HamperController {

    public record Hamper(int id, String name, String description) {}
    public record LoginRequest(String employeeId, String email) {}
    public record SelectionRequest(String employeeId, String email, Integer hamperId) {}
    public record EmployeeView(String name, Integer selectedHamperId) {}
    private record Employee(String employeeId, String fullName) {}

    private final JdbcClient jdbc;

    public HamperController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/hampers")
    public List<Hamper> hampers() {
        return jdbc.sql("SELECT id, name, description FROM hamper ORDER BY id")
                .query((rs, n) -> new Hamper(rs.getInt("id"), rs.getString("name"), rs.getString("description")))
                .list();
    }

    @PostMapping("/login")
    public EmployeeView login(@RequestBody LoginRequest request) {
        Employee employee = verify(request.employeeId(), request.email());
        return new EmployeeView(employee.fullName(), selectedHamper(employee.employeeId()));
    }

    @PostMapping("/selections")
    public EmployeeView select(@RequestBody SelectionRequest request) {
        Employee employee = verify(request.employeeId(), request.email());

        boolean validHamper = request.hamperId() != null
                && jdbc.sql("SELECT COUNT(*) FROM hamper WHERE id = ?")
                       .param(request.hamperId())
                       .query(Integer.class)
                       .single() == 1;
        if (!validHamper) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown hamper");
        }

        try {
            // employee_id is the primary key, so MySQL itself rejects a second choice,
            // even if two requests arrive at the same moment on two different containers.
            jdbc.sql("INSERT INTO gift_selection (employee_id, hamper_id) VALUES (?, ?)")
                    .param(employee.employeeId())
                    .param(request.hamperId())
                    .update();
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Gift already selected");
        }
        return new EmployeeView(employee.fullName(), request.hamperId());
    }

    private Employee verify(String employeeId, String email) {
        if (employeeId == null || email == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        return jdbc.sql("SELECT employee_id, full_name FROM employee WHERE employee_id = ? AND email = ?")
                .param(employeeId.trim())
                .param(email.trim())
                .query((rs, n) -> new Employee(rs.getString("employee_id"), rs.getString("full_name")))
                .optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    private Integer selectedHamper(String employeeId) {
        return jdbc.sql("SELECT hamper_id FROM gift_selection WHERE employee_id = ?")
                .param(employeeId)
                .query(Integer.class)
                .optional()
                .orElse(null);
    }
}
