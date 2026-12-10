-- =============================================================
-- 版本化迁移 V3：站内通知 + 返校销假提醒 outbox
-- 目标库：leave_approval_demo_v1（与当前 application.yml 一致）
-- 说明：本脚本只新增表，不修改既有业务表；可在已初始化的 23 表演示库上重复执行。
-- =============================================================

USE leave_approval_demo_v1;

CREATE TABLE IF NOT EXISTS notification (
    id            BIGINT NOT NULL AUTO_INCREMENT,
    recipient_id  BIGINT NOT NULL,
    notice_type   VARCHAR(40) NOT NULL,
    notice_title  VARCHAR(200) NOT NULL,
    notice_content VARCHAR(500) NULL,
    related_type  VARCHAR(40) NULL,
    related_id    BIGINT NULL,
    dedup_key     VARCHAR(160) NOT NULL,
    read_at       DATETIME(3) NULL,
    created_at    DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_notification_dedup (dedup_key),
    KEY idx_notification_recipient (recipient_id, read_at, created_at, id),
    CONSTRAINT fk_notification_recipient FOREIGN KEY (recipient_id)
        REFERENCES sys_user (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='站内通知';

CREATE TABLE IF NOT EXISTS return_reminder (
    id              BIGINT NOT NULL AUTO_INCREMENT,
    request_id      BIGINT NOT NULL,
    recipient_id    BIGINT NOT NULL,
    reminder_type   VARCHAR(40) NOT NULL,
    sequence_no     INT NOT NULL DEFAULT 1,
    due_at          DATETIME(3) NOT NULL,
    delivery_status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    attempt_count   INT NOT NULL DEFAULT 0,
    last_attempt_at DATETIME(3) NULL,
    sent_at         DATETIME(3) NULL,
    last_error      VARCHAR(500) NULL,
    created_at      DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at      DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                                 ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uq_return_reminder (request_id, recipient_id, reminder_type, sequence_no),
    KEY idx_return_reminder_scan (delivery_status, due_at),
    CONSTRAINT fk_return_reminder_request FOREIGN KEY (request_id)
        REFERENCES leave_request (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_return_reminder_recipient FOREIGN KEY (recipient_id)
        REFERENCES sys_user (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_return_reminder_delivery CHECK (
        delivery_status IN ('PENDING', 'SENT', 'FAILED')
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='返校销假提醒 outbox（站内）';
