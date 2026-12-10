package com.leave.approval.dto;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * LeaveRequestDto 校验规则纯单元测试，不连接数据库。
 *
 * <p>节数与课程已改为由服务端按课表自动计算，DTO 上的 periodCount 仅作兼容保留，
 * 因此这里验证的是「缺省、正数、负数都不再被约束拦住」，以及真正必填的字段仍然生效。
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
        dto.setStartTime(LocalDateTime.now().plusDays(1).withHour(8).withMinute(0));
        dto.setEndTime(LocalDateTime.now().plusDays(1).withHour(18).withMinute(0));
        dto.setOffCampus("NO");
        dto.setReason("虚构请假原因");
        return dto;
    }

    @Test
    void dtoWithoutPeriodCountPasses() {
        Set<ConstraintViolation<LeaveRequestDto>> violations = validator.validate(validDto());
        assertTrue(violations.isEmpty(), violations.toString());
    }

    @Test
    void periodCountIsNoLongerRequired() {
        LeaveRequestDto dto = validDto();
        dto.setPeriodCount(null);
        assertTrue(validator.validate(dto).isEmpty(), "节数改为服务端自动计算，不应再作为必填项");
    }

    @Test
    void periodCountValueIsIgnoredByValidation() {
        LeaveRequestDto dto = validDto();
        dto.setPeriodCount(-1);
        assertTrue(validator.validate(dto).isEmpty(), "传入的节数会被忽略，不应触发校验失败");
    }

    @Test
    void reasonIsRequired() {
        LeaveRequestDto dto = validDto();
        dto.setReason("  ");
        Set<ConstraintViolation<LeaveRequestDto>> violations = validator.validate(dto);
        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("reason")));
    }

    @Test
    void timeAndTypeAreRequired() {
        LeaveRequestDto dto = validDto();
        dto.setStartTime(null);
        dto.setEndTime(null);
        dto.setOffCampus(null);
        dto.setLeaveTypeId(null);
        Set<ConstraintViolation<LeaveRequestDto>> violations = validator.validate(dto);
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("startTime")));
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("endTime")));
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("offCampus")));
        assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("leaveTypeId")));
    }
}
