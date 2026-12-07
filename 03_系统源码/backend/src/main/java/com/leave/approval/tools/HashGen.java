package com.leave.approval.tools;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/**
 * 一次性生成演示账号的 BCrypt 密码哈希。
 * 运行 main：输入明文密码，输出哈希，写入 database/seed.sql。
 */
public class HashGen {
    public static void main(String[] args) {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        String[] plain = {"student1", "teacher1", "admin1"};
        for (String p : plain) {
            System.out.println(p + " -> " + encoder.encode(p));
        }
    }
}
