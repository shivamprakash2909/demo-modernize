-- Create isolated databases and roles for eflow and temporal.
-- Passwords come from Postgres env / psql variables or matching local training defaults;
-- in docker-compose, POSTGRES_USER=postgres runs this script on first init.

CREATE USER eflow_user WITH PASSWORD 'eflow_dev_pw';
CREATE DATABASE eflow OWNER eflow_user;
REVOKE ALL ON DATABASE eflow FROM PUBLIC;
GRANT ALL PRIVILEGES ON DATABASE eflow TO eflow_user;

CREATE USER temporal_user WITH PASSWORD 'temporal_dev_pw';
CREATE DATABASE temporal OWNER temporal_user;
REVOKE ALL ON DATABASE temporal FROM PUBLIC;
GRANT ALL PRIVILEGES ON DATABASE temporal TO temporal_user;
CREATE DATABASE temporal_visibility OWNER temporal_user;
REVOKE ALL ON DATABASE temporal_visibility FROM PUBLIC;
GRANT ALL PRIVILEGES ON DATABASE temporal_visibility TO temporal_user;

\connect eflow eflow_user

CREATE TABLE IF NOT EXISTS orders (
    order_number      VARCHAR(50) PRIMARY KEY,
    workflow_id       VARCHAR(100),
    customer_account  VARCHAR(50) NOT NULL,
    service_type      VARCHAR(50),
    status            VARCHAR(40) NOT NULL,
    credit_status     VARCHAR(40),
    inventory_status  VARCHAR(40),
    provisioning_status VARCHAR(40),
    approval_status   VARCHAR(40),
    amount            NUMERIC(14,2) NOT NULL,
    ship_street       VARCHAR(200),
    ship_city         VARCHAR(100),
    ship_postcode     VARCHAR(30),
    submitted_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    resolved_at       TIMESTAMPTZ
);

CREATE TABLE IF NOT EXISTS order_history (
    history_id        BIGSERIAL PRIMARY KEY,
    order_number      VARCHAR(50) NOT NULL REFERENCES orders(order_number) ON DELETE CASCADE,
    from_status       VARCHAR(40),
    to_status         VARCHAR(40) NOT NULL,
    changed_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    actor             VARCHAR(80) NOT NULL
);

CREATE TABLE IF NOT EXISTS order_line_items (
    order_number      VARCHAR(50) NOT NULL REFERENCES orders(order_number) ON DELETE CASCADE,
    sku               VARCHAR(60) NOT NULL,
    quantity          INT NOT NULL CHECK (quantity > 0),
    PRIMARY KEY (order_number, sku)
);

CREATE TABLE IF NOT EXISTS address_validation (
    order_number      VARCHAR(50) PRIMARY KEY,
    workflow_id       VARCHAR(100),
    outcome           VARCHAR(30) NOT NULL,
    normalized_address VARCHAR(500),
    checked_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS inventory (
    sku               VARCHAR(60) PRIMARY KEY,
    on_hand_qty       INT NOT NULL CHECK (on_hand_qty >= 0)
);

CREATE TABLE IF NOT EXISTS reservations (
    order_number      VARCHAR(50) NOT NULL,
    sku               VARCHAR(60) NOT NULL,
    quantity          INT NOT NULL CHECK (quantity > 0),
    status            VARCHAR(30) NOT NULL,
    PRIMARY KEY (order_number, sku)
);

CREATE TABLE IF NOT EXISTS approval_tasks (
    task_id           VARCHAR(80) PRIMARY KEY,
    order_number      VARCHAR(50) NOT NULL,
    assignee          VARCHAR(80) NOT NULL,
    status            VARCHAR(30) NOT NULL,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    reminded_at       TIMESTAMPTZ,
    escalated_at      TIMESTAMPTZ,
    resolved_at       TIMESTAMPTZ
);

CREATE TABLE IF NOT EXISTS provisioning_status (
    order_number      VARCHAR(50) NOT NULL,
    system_name       VARCHAR(40) NOT NULL,
    status            VARCHAR(30) NOT NULL,
    reference         VARCHAR(120),
    PRIMARY KEY (order_number, system_name)
);

CREATE TABLE IF NOT EXISTS alerts (
    alert_id          BIGSERIAL PRIMARY KEY,
    order_number      VARCHAR(50) NOT NULL,
    reason            VARCHAR(120) NOT NULL,
    action            VARCHAR(40),
    raised_at         TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS notification_log (
    notification_id   BIGSERIAL PRIMARY KEY,
    notification_type VARCHAR(40) NOT NULL,
    business_id       VARCHAR(80) NOT NULL,
    destination       VARCHAR(120) NOT NULL,
    status            VARCHAR(20) NOT NULL,
    payload           TEXT,
    error_message     TEXT,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS voip_process (
    process_seq_no    VARCHAR(60) PRIMARY KEY,
    workflow_id       VARCHAR(100) NOT NULL,
    run_id            VARCHAR(100),
    status            VARCHAR(30) NOT NULL,
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS voip_task (
    task_id           VARCHAR(80) PRIMARY KEY,
    process_seq_no    VARCHAR(60) NOT NULL REFERENCES voip_process(process_seq_no) ON DELETE CASCADE,
    task_name         VARCHAR(120) NOT NULL,
    status            VARCHAR(30) NOT NULL,
    default_flag      BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE TABLE IF NOT EXISTS voip_process_attribute (
    process_seq_no    VARCHAR(60) NOT NULL REFERENCES voip_process(process_seq_no) ON DELETE CASCADE,
    attr_name         VARCHAR(80) NOT NULL,
    attr_value        VARCHAR(500),
    PRIMARY KEY (process_seq_no, attr_name)
);

-- Seed inventory matching legacy OmsDatabase.resetAndSeed()
INSERT INTO inventory (sku, on_hand_qty) VALUES
    ('SKU-ROUTER-100', 50),
    ('SKU-FIBER-ONT', 50),
    ('SKU-SIM-5G', 100),
    ('SKU-SCARCE', 0)
ON CONFLICT (sku) DO NOTHING;
