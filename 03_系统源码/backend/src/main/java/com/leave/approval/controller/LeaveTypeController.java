package com.leave.approval.controller;

import com.leave.approval.common.Result;
import com.leave.approval.entity.LeaveType;
import com.leave.approval.mapper.LeaveTypeMapper;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/types")
public class LeaveTypeController {

    private final LeaveTypeMapper typeMapper;

    public LeaveTypeController(LeaveTypeMapper typeMapper) {
        this.typeMapper = typeMapper;
    }

    @GetMapping
    public Result<List<LeaveType>> list() {
        return Result.ok(typeMapper.selectList(null));
    }
}
