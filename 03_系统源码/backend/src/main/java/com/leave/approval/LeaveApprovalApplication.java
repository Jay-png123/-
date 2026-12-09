package com.leave.approval;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@org.springframework.scheduling.annotation.EnableScheduling
@MapperScan("com.leave.approval.mapper")
public class LeaveApprovalApplication {
    public static void main(String[] args) {
        SpringApplication.run(LeaveApprovalApplication.class, args);
    }
}
