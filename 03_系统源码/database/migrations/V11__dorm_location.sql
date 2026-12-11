-- =============================================================
-- V11：宿舍四级定位（区 / 栋 / 层 / 房号）
-- 目标库：leave_approval_demo_v1
-- 背景：查寝按 区→栋→层→房号 定位房间；现表只有 building + room_no。
-- 回填规则（演示数据）：统一 A 区；房号 001-004 为 1 层，005-008 为 2 层。
-- =============================================================

ALTER TABLE dorm_room ADD COLUMN area VARCHAR(50) NULL AFTER building;
ALTER TABLE dorm_room ADD COLUMN floor_no INT NULL AFTER area;

UPDATE dorm_room SET area = 'A区';
UPDATE dorm_room SET floor_no = FLOOR((CAST(room_no AS UNSIGNED) - 1) / 4) + 1;

ALTER TABLE dorm_room MODIFY COLUMN area VARCHAR(50) NOT NULL;
ALTER TABLE dorm_room MODIFY COLUMN floor_no INT NOT NULL;
ALTER TABLE dorm_room ADD KEY idx_dorm_location (area, building, floor_no, room_no);
