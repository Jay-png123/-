package com.leave.approval.job;

import com.leave.approval.service.LeaveService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 请假状态推进：把「已批准」且已到开始时间的申请置为「休假中」；不离校申请结束后自动办结。
 *
 * <p>没有这个任务，状态会永远停在 APPROVED，销假入口与查寝/考勤口径都会偏。
 * 每 5 分钟跑一次，单次最多处理 500 条，避免长事务。
 */
@Component
public class LeaveStateJob {

    private static final Logger log = LoggerFactory.getLogger(LeaveStateJob.class);

    private final LeaveService leaveService;

    public LeaveStateJob(LeaveService leaveService) {
        this.leaveService = leaveService;
    }

    @Scheduled(initialDelay = 30_000, fixedDelay = 300_000)
    public void promote() {
        try {
            // 先办结不离校单，避免它们被推进到 ON_LEAVE 后再多写一次状态
            int finished = leaveService.autoFinishNoOffCampus(500);
            if (finished > 0) {
                log.info("不离校申请自动办结：{} 条", finished);
            }
            int changed = leaveService.promoteApprovedToOnLeave(500);
            if (changed > 0) {
                log.info("状态推进：{} 条申请由「已批准」转为「休假中」", changed);
            }
        } catch (Exception e) {
            log.warn("状态推进失败：{}", e.getMessage());
        }
    }
}
