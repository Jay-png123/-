package com.leave.approval.security;

import com.leave.approval.common.BusinessException;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 附件病毒扫描扩展点。
 *
 * <p>默认未配置命令时只做扩展名/魔数校验；配置 `app.upload.scan-command` 后，
 * 用外部扫描器对落盘文件执行扫描（命令中用 `{file}` 表示文件路径）。
 * 约定退出码：0 表示安全，1 表示检出恶意文件，其他表示扫描器异常。
 * 本地演示未安装 ClamAV，因此默认关闭；生产必须配置真实扫描器。
 */
@Service
public class VirusScanService {

    private static final Logger log = LoggerFactory.getLogger(VirusScanService.class);
    private static final long TIMEOUT_SECONDS = 20;

    private final String command;

    public VirusScanService(@Value("${app.upload.scan-command:}") String command) {
        this.command = command == null ? "" : command.trim();
    }

    @PostConstruct
    public void warnIfDisabled() {
        if (command.isBlank()) {
            log.warn("附件病毒扫描未配置（app.upload.scan-command）；当前仅执行扩展名/魔数校验");
        }
    }

    public void scan(Path file) {
        if (command.isBlank()) {
            return;
        }
        List<String> tokens = Arrays.stream(command.split("\\s+"))
                .map(t -> t.replace("{file}", file.toString()))
                .toList();
        try {
            Process process = new ProcessBuilder(tokens).redirectErrorStream(true).start();
            boolean finished = process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                throw new BusinessException(500, "附件安全扫描超时，请稍后重试");
            }
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            int exit = process.exitValue();
            if (exit == 1) {
                log.warn("附件被扫描器判定为风险文件：{}", file.getFileName());
                throw new BusinessException(400, "附件未通过安全扫描");
            }
            if (exit != 0) {
                log.warn("附件扫描器异常：exit={}, output={}", exit, output);
                throw new BusinessException(500, "附件安全扫描失败，请稍后重试");
            }
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.warn("附件扫描执行失败：{}", e.getMessage());
            throw new BusinessException(500, "附件安全扫描失败，请稍后重试");
        }
    }
}
