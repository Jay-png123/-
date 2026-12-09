package com.leave.approval.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * 学期日历：把具体日期换算成教学周。
 *
 * <p>学期第一周周一由配置项 {@code app.term.start} 给出（默认 2026-09-07），
 * 所有按周次排课的判断都以它为准；日期早于学期开始返回 -1，表示不在本学期。
 */
@Component
public class TermCalendar {

    private final LocalDate termStart;

    public TermCalendar(@Value("${app.term.start:2026-09-07}") String termStart) {
        this.termStart = LocalDate.parse(termStart.trim());
    }

    public LocalDate getTermStart() {
        return termStart;
    }

    /** 该日期属于第几教学周；早于开学返回 -1。 */
    public int weekOf(LocalDate date) {
        if (date.isBefore(termStart)) {
            return -1;
        }
        return (int) (ChronoUnit.DAYS.between(termStart, date) / 7) + 1;
    }
}
