package com.leave.approval.dto;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * LeaveRequestDto 校验规则纯单元测试，不连接数据库。
 * 重点覆盖 period_count 非负边界：缺失、负数拒绝；0 与正整数通过。
 */
class LeaveRequestDtoValidationTest {

    private static Validator validator;

    @BeforeAll
    static void setUpValidator() {
        validator = Validation.buildDefaultValidatorFactory().getValidator();
    }

    private LeaveRequestDto validDto() {
        LeaveRequestDto dto = new LeaveRequestDto();
        dto.setLeaveTypeId(1L);
        dto.setStartTime(LocalDateTime.now().plusDays(1));
        dto.setEndTime(LocalDateTime.now().plusDays(2));
        dto.setReason("虚构请假原因");
        dto.setPeriodCount(0);
        return dto;
    }

    @Test
    void validDtoWithZeroPeriodCountPasses() {
        Set<ConstraintViolation<LeaveRequestDto>> violations = validator.validate(validDto());
        assertTrue(violations.isEmpty(), violations.toString());
    }

    @Test
    void positivePeriodCountPasses() {
        LeaveRequestDto dto = validDto();
        dto.setPeriodCount(3);
        assertTrue(validator.validate(dto).isEmpty());
    }

    @Test
    void nullPeriodCountRejected() {
        LeaveRequestDto dto = validDto();
        dto.setPeriodCount(null);
        Set<ConstraintViolation<LeaveRequestDto>> violations = validator.validate(dto);
        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("periodCount")));
    }

    @Test
    void negativePeriodCountRejected() {
        LeaveRequestDto dto = validDto();
        dto.setPeriodCount(-1);
        Set<ConstraintViolation<LeaveRequestDto>> violations = validator.validate(dto);
        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("periodCount")));
    }

    @Test
    void periodCountViolationMessageIsNonNegative() {
        LeaveRequestDto dto = validDto();
        dto.setPeriodCount(-2);
        long count = validator.validate(dto).stream()
                .filter(v -> v.getPropertyPath().toString().equals("periodCount"))
                .count();
        assertEquals(1, count);
    }
}
