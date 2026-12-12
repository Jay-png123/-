-- =============================================================
-- V13：退回并指定节点（中国式审批语义）
-- 目标库：leave_approval_demo_v1
-- 背景：原实现中"退回补充"只有一种去向——学生重新提交后从第 1 级全链重审。
--       真实审批场景里，审批人往往只想让某一级（例如上一级）重新把关，
--       而不是让所有已通过的层级再走一遍；这正是中国式 OA 里的
--       「退回并指定节点」。没有它，末级审批人退回一条仅需补材料的小事假，
--       辅导员也要重新审一次，审批成本与内容风险不成比例。
-- 处理：leave_request 增加 return_target_level，作为 RETURN 与 resubmit 之间的
--       待消费指令：
--         NULL / 0  退回到发起人补充材料（默认，重提后从第 1 级全链重审）
--         N >= 1    退回到第 N 级，重提后从第 N 级重审，第 1..N-1 级沿用上一轮
--                   （重提轮次中记为 AUTO_PASS，保留完整审计链）
--       指令被 resubmit 消费后清空；沿用层级是否成立由审批链长度在重提时重新判定
--       （学生改时长导致链变短时降级为全链重审，并在审计中说明）。
-- 回滚：ALTER TABLE leave_request DROP COLUMN return_target_level;
-- =============================================================

ALTER TABLE leave_request
    ADD COLUMN return_target_level INT NULL
    COMMENT '退回目标层级：NULL/0=退回发起人（重提后从第1级重审），N=重提后从第N级重审、之前的层级沿用上一轮。RETURN 时写入，resubmit 消费后清空'
    AFTER current_step_no,
    ADD CONSTRAINT chk_leave_request_return_target CHECK (
        return_target_level IS NULL OR return_target_level >= 0
    );

-- 沿用上一轮结果的节点不是"跳过"（SKIPPED 是为规则变更预留的中性语义），
-- 必须以独立动作 AUTO_PASS 落库，时间线才能把"沿用"与"已审批/已跳过"区分开，
-- 也避免把沿用节点误读成本级审批人又一次批准。
ALTER TABLE approval_step
    DROP CONSTRAINT chk_approval_step_action;
ALTER TABLE approval_step
    ADD CONSTRAINT chk_approval_step_action CHECK (
        `action` IS NULL OR `action` IN
        ('APPROVE', 'REJECT', 'RETURN', 'CANCELLED', 'SKIPPED', 'AUTO_PASS')
    );
