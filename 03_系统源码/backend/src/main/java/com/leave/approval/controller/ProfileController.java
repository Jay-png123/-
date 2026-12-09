package com.leave.approval.controller;

import com.leave.approval.common.Result;
import com.leave.approval.security.UserContext;
import com.leave.approval.service.ProfileService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 个人中心：本人信息与修改密码。 */
@RestController
@RequestMapping("/api/profile")
public class ProfileController {

    private final ProfileService profileService;
    private final UserContext userContext;

    public ProfileController(ProfileService profileService, UserContext userContext) {
        this.profileService = profileService;
        this.userContext = userContext;
    }

    @GetMapping
    public Result<Map<String, Object>> me() {
        return Result.ok(profileService.me(userContext.current()));
    }

    @PostMapping("/password")
    public Result<Map<String, Object>> changePassword(@RequestBody Map<String, String> body) {
        String token = profileService.changePassword(userContext.current(),
                body.get("oldPassword"), body.get("newPassword"));
        return Result.ok(Map.of("token", token));
    }
}
