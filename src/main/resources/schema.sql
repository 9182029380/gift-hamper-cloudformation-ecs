CREATE TABLE IF NOT EXISTS employee (
    employee_id VARCHAR(20)  PRIMARY KEY,
    full_name   VARCHAR(100) NOT NULL,
    email       VARCHAR(150) NOT NULL
);

CREATE TABLE IF NOT EXISTS hamper (
    id          INT          PRIMARY KEY,
    name        VARCHAR(100) NOT NULL,
    description VARCHAR(255) NOT NULL
);

-- One row per employee: the primary key is what makes the choice final
CREATE TABLE IF NOT EXISTS gift_selection (
    employee_id VARCHAR(20) PRIMARY KEY,
    hamper_id   INT         NOT NULL,
    selected_at TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (employee_id) REFERENCES employee (employee_id),
    FOREIGN KEY (hamper_id)   REFERENCES hamper (id)
);
