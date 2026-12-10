package com.leave.approval.security;

import com.leave.approval.common.BusinessException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class VirusScanServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void disabledScannerIsNoop() throws Exception {
        Path file = Files.writeString(tempDir.resolve("a.txt"), "x");
        assertDoesNotThrow(() -> new VirusScanService("").scan(file));
    }

    @Test
    void exitZeroIsClean() throws Exception {
        Path file = Files.writeString(tempDir.resolve("b.txt"), "x");
        assertDoesNotThrow(() -> new VirusScanService("cmd /c exit 0").scan(file));
    }

    @Test
    void exitOneIsRejected() throws Exception {
        Path file = Files.writeString(tempDir.resolve("c.txt"), "x");
        BusinessException ex = assertThrows(BusinessException.class,
                () -> new VirusScanService("cmd /c exit 1").scan(file));
        assertEquals(400, ex.getCode());
    }
}
