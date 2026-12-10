package com.leave.approval.controller;

import com.leave.approval.common.Result;
import com.leave.approval.dto.LoginDto;
import com.leave.approval.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    public Result<Map<String, Object>> login(@Valid @RequestBody LoginDto dto, HttpServletRequest request) {
        return Result.ok(authService.login(dto, request.getRemoteAddr()));
    }
}
