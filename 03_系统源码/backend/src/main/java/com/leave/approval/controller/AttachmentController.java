package com.leave.approval.controller;

import com.leave.approval.common.Result;
import com.leave.approval.security.UserContext;
import com.leave.approval.service.AttachmentService;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/** 附件上传、列表与受控下载。所有操作都走对象级鉴权并留痕。 */
@RestController
public class AttachmentController {

    private final AttachmentService attachmentService;
    private final UserContext userContext;

    public AttachmentController(AttachmentService attachmentService, UserContext userContext) {
        this.attachmentService = attachmentService;
        this.userContext = userContext;
    }

    /** 学生为本人申请上传证明材料。 */
    @PostMapping("/api/requests/{id}/attachments")
    public Result<Map<String, Object>> upload(@PathVariable Long id,
                                              @RequestParam("file") MultipartFile file) {
        return Result.ok(attachmentService.upload(userContext.current(), id, file));
    }

    /** 查看某申请的附件清单（只有元数据）。 */
    @GetMapping("/api/requests/{id}/attachments")
    public Result<List<Map<String, Object>>> list(@PathVariable Long id) {
        return Result.ok(attachmentService.list(userContext.current(), id));
    }

    /** 受控下载：鉴权通过才返回文件流，并写入访问审计。 */
    @GetMapping("/api/attachments/{id}")
    public ResponseEntity<Resource> download(@PathVariable Long id) {
        AttachmentService.Download download = attachmentService.load(userContext.current(), id);
        return fileResponse(download, "attachment");
    }

    /** 受控预览：浏览器内直接查看 PDF/图片；鉴权、访问日志与下载一致。 */
    @GetMapping("/api/attachments/{id}/preview")
    public ResponseEntity<Resource> preview(@PathVariable Long id) {
        AttachmentService.Download preview = attachmentService.preview(userContext.current(), id);
        return fileResponse(preview, "inline");
    }

    private ResponseEntity<Resource> fileResponse(AttachmentService.Download download, String disposition) {
        Resource resource = new ByteArrayResource(download.content());
        String fileName = URLEncoder.encode(download.fileName(), StandardCharsets.UTF_8)
                .replace("+", "%20");
        String mime = download.mime() == null ? MediaType.APPLICATION_OCTET_STREAM_VALUE : download.mime();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        disposition + "; filename*=UTF-8''" + fileName)
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .contentLength(download.content().length)
                .contentType(MediaType.parseMediaType(mime))
                .body(resource);
    }
}
