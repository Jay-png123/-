package com.leave.approval.job;

import com.leave.approval.service.LeaveService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 终态单据自动归卷。
 *
 * <p>归档是"到点收卷"的机械动作，不是管理员的判断工作：一条条点 500 多张已办完的单子
 * 既没有信息价值，还容易漏。这里由系统按保留期自动归档，管理员只在需要时用"立即归档"兜底。
 *
 * <p>保留期取配置 {@code leave.archive.auto-days}（默认 30 天）：终态后先留一个月，
 * 供学生/辅导员回看与申诉，再移出流转视图（归档后仍可只读查询）。
 */
@Component
public class ArchiveJob {

    private static final Logger log = LoggerFactory.getLogger(ArchiveJob.class);

    private final LeaveService leaveService;

    /** 终态到自动归档之间的保留天数；0 表示不等待（不建议，回看窗口会消失）。 */
    @Value("${leave.archive.auto-days:30}")
    private int autoDays;

    /** 单次最多处理条数，避免一次长事务锁住申请表。 */
    @Value("${leave.archive.batch-size:200}")
    private int batchSize;

    public ArchiveJob(LeaveService leaveService) {
        this.leaveService = leaveService;
    }

    @Scheduled(initialDelay = 90_000, fixedDelay = 1_800_000)
    public void archive() {
        try {
            int done = leaveService.autoArchiveTerminal(autoDays, batchSize);
            if (done > 0) {
                log.info("终态申请自动归档：{} 条（保留 {} 天）", done, autoDays);
            }
        } catch (Exception e) {
            log.warn("自动归档失败：{}", e.getMessage());
        }
    }
}