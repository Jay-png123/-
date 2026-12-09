package com.leave.approval.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.leave.approval.common.BusinessException;
import com.leave.approval.entity.ApprovalStep;
import com.leave.approval.entity.Attachment;
import com.leave.approval.entity.AttachmentAccessLog;
import com.leave.approval.entity.AuditLog;
import com.leave.approval.entity.LeaveRequest;
import com.leave.approval.entity.LeaveRequestRevision;
import com.leave.approval.entity.LeaveType;
import com.leave.approval.entity.SysUser;
import com.leave.approval.mapper.ApprovalStepMapper;
import com.leave.approval.mapper.AttachmentAccessLogMapper;
import com.leave.approval.mapper.AttachmentMapper;
import com.leave.approval.mapper.AuditLogMapper;
import com.leave.approval.mapper.LeaveRequestMapper;
import com.leave.approval.mapper.LeaveRequestRevisionMapper;
import com.leave.approval.mapper.LeaveTypeMapper;
import com.leave.approval.mapper.SysUserMapper;
import com.leave.approval.security.LoginUser;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 附件服务：病假诊断证明等材料的受控上传与下载。
 *
 * <p>安全边界：
 * <ul>
 *   <li>文件本体存放在受保护目录，数据库只存元数据与存储键，不暴露可猜测的静态 URL；</li>
 *   <li>下载必须经后端对象级鉴权，允许与拒绝都写 attachment_access_log 与 audit_log；</li>
 *   <li>仅允许 pdf/jpg/jpeg/png，单文件上限 10MB，单申请最多 5 个附件；</li>
 *   <li>存储键由服务端生成（UUID + 扩展名），拒绝路径穿越。</li>
 * </ul>
 *
 * <p>可见范围：本人、该申请的班级辅导员、当前审批节点（且该节点允许看附件）、管理员。
 */
@Service
public class AttachmentService {

    private static final Set<String> ALLOWED_EXT = Set.of("pdf", "jpg", "jpeg", "png");
    private static final long MAX_SIZE = 10L * 1024 * 1024;
    private static final int MAX_PER_REQUEST = 5;
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("yyyyMM");

    private final AttachmentMapper attachmentMapper;
    private final AttachmentAccessLogMapper accessLogMapper;
    private final LeaveRequestMapper requestMapper;
    private final LeaveRequestRevisionMapper revisionMapper;
    private final ApprovalStepMapper stepMapper;
    private final LeaveTypeMapper typeMapper;
    private final SysUserMapper userMapper;
    private final AuditLogMapper auditLogMapper;
    private final DataScopeService scopeService;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final Path root;

    public AttachmentService(AttachmentMapper attachmentMapper,
                             AttachmentAccessLogMapper accessLogMapper,
                             LeaveRequestMapper requestMapper,
                             LeaveRequestRevisionMapper revisionMapper,
                             ApprovalStepMapper stepMapper,
                             LeaveTypeMapper typeMapper,
                             SysUserMapper userMapper,
                             AuditLogMapper auditLogMapper,
                             DataScopeService scopeService,
                             ObjectMapper objectMapper,
                             Clock clock,
                             @Value("${app.upload.dir:${user.dir}/uploads}") String uploadDir) {
        this.attachmentMapper = attachmentMapper;
        this.accessLogMapper = accessLogMapper;
        this.requestMapper = requestMapper;
        this.revisionMapper = revisionMapper;
        this.stepMapper = stepMapper;
        this.typeMapper = typeMapper;
        this.userMapper = userMapper;
        this.auditLogMapper = auditLogMapper;
        this.scopeService = scopeService;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.root = Paths.get(uploadDir).toAbsolutePath().normalize();
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    /** 学生为本人申请上传附件（病假诊断证明等）。 */
    @Transactional
    public Map<String, Object> upload(LoginUser login, Long requestId, MultipartFile file) {
        SysUser me = requireUser(login);
        LeaveRequest req = mustGet(requestId);
        if (!req.getStudentId().equals(me.getId())) {
            throw new BusinessException(403, "只能为本人申请上传附件");
        }
        if (!List.of("PENDING", "APPROVED", "ON_LEAVE", "RETURNED").contains(req.getStatus())) {
            throw new BusinessException(409, "当前状态不可上传附件");
        }
        LeaveRequestRevision rev = revisionOf(req);
        if (rev == null) {
            throw new BusinessException(409, "申请版本缺失，无法上传附件");
        }
        if (file == null || file.isEmpty()) {
            throw new BusinessException("上传文件为空");
        }
        if (file.getSize() > MAX_SIZE) {
            throw new BusinessException("附件不能超过 10MB");
        }
        String original = file.getOriginalFilename() == null ? "file" : file.getOriginalFilename();
        String ext = extensionOf(original);
        if (!ALLOWED_EXT.contains(ext)) {
            throw new BusinessException("仅支持 PDF、JPG、PNG 格式的证明材料");
        }
        // 文件头校验：防止只改扩展名绕过类型限制
        byte[] head = readHeader(file, 8);
        if (!magicMatches(ext, head)) {
            throw new BusinessException("文件内容与扩展名不符，请上传真实的 PDF / JPG / PNG 文件");
        }
        long existing = attachmentMapper.selectCount(
                new LambdaQueryWrapper<Attachment>().eq(Attachment::getRevisionId, rev.getId()));
        if (existing >= MAX_PER_REQUEST) {
            throw new BusinessException(409, "同一申请最多上传 " + MAX_PER_REQUEST + " 个附件");
        }

        LeaveType type = typeMapper.selectById(rev.getLeaveTypeId());
        boolean medical = type != null && "SICK".equals(type.getCode());

        String storageKey = now().format(MONTH) + "/" + UUID.randomUUID() + "." + ext;
        Path target = safeResolve(storageKey);
        try {
            Files.createDirectories(target.getParent());
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new BusinessException(500, "附件保存失败，请重试");
        }

        Attachment attachment = new Attachment();
        attachment.setRevisionId(rev.getId());
        attachment.setOriginalFileName(sanitizeName(original));
        attachment.setStorageKey(storageKey);
        attachment.setSizeBytes(file.getSize());
        attachment.setDetectedMime(file.getContentType());
        attachment.setSha256(sha256(target));
        attachment.setIsMedical(medical ? 1 : 0);
        attachment.setUploadStatus("READY");
        attachment.setUploaderId(me.getId());
        attachmentMapper.insert(attachment);

        writeAudit(me, "ATTACHMENT_UPLOAD", attachment.getId(), "SUCCESS",
                "申请 " + req.getRequestNo() + " 上传附件 " + attachment.getOriginalFileName());

        Map<String, Object> data = new HashMap<>();
        data.put("id", attachment.getId());
        data.put("fileName", attachment.getOriginalFileName());
        data.put("sizeBytes", attachment.getSizeBytes());
        data.put("isMedical", attachment.getIsMedical());
        return data;
    }

    /** 查看某申请的附件列表（仅元数据，不含文件内容）。 */
    public List<Map<String, Object>> list(LoginUser login, Long requestId) {
        SysUser me = requireUser(login);
        LeaveRequest req = mustGet(requestId);
        LeaveRequestRevision rev = revisionOf(req);
        if (rev == null) {
            return List.of();
        }
        if (!canView(me, req, rev)) {
            throw new BusinessException(403, "无权查看该申请的附件");
        }
        List<Attachment> list = attachmentMapper.selectList(
                new LambdaQueryWrapper<Attachment>()
                        .eq(Attachment::getRevisionId, rev.getId())
                        .eq(Attachment::getUploadStatus, "READY")
                        .orderByAsc(Attachment::getId));
        boolean medicalVisible = medicalVisible(me, req, rev);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Attachment a : list) {
            if (Integer.valueOf(1).equals(a.getIsMedical()) && !medicalVisible) {
                continue; // 医疗附件单独授权：无权限时连文件名都不返回
            }
            Map<String, Object> m = new HashMap<>();
            m.put("id", a.getId());
            m.put("fileName", a.getOriginalFileName());
            m.put("sizeBytes", a.getSizeBytes());
            m.put("isMedical", a.getIsMedical());
            m.put("createdAt", a.getCreatedAt());
            out.add(m);
        }
        return out;
    }

    /** 下载附件：对象级鉴权 + 访问留痕；失败也记 DENY。 */
    public Download load(LoginUser login, Long attachmentId) {
        SysUser me = requireUser(login);
        Attachment attachment = attachmentMapper.selectById(attachmentId);
        if (attachment == null || !"READY".equals(attachment.getUploadStatus())) {
            throw new BusinessException("附件不存在");
        }
        LeaveRequestRevision rev = revisionMapper.selectById(attachment.getRevisionId());
        LeaveRequest req = rev == null ? null : requestMapper.selectById(rev.getRequestId());

        boolean allowed = req != null && rev != null && canView(me, req, rev)
                && (!Integer.valueOf(1).equals(attachment.getIsMedical()) || medicalVisible(me, req, rev));
        writeAccessLog(me, attachment.getId(), "DOWNLOAD", allowed ? "ALLOW" : "DENY");
        if (!allowed) {
            writeAudit(me, "ATTACHMENT_DOWNLOAD", attachment.getId(), "DENIED", "越权访问附件被拒绝");
            throw new BusinessException(403, "无权下载该附件");
        }
        Path path = safeResolve(attachment.getStorageKey());
        if (!Files.exists(path)) {
            writeAudit(me, "ATTACHMENT_DOWNLOAD", attachment.getId(), "FAILED", "附件文件缺失");
            throw new BusinessException(404, "附件文件已不存在");
        }
        writeAudit(me, "ATTACHMENT_DOWNLOAD", attachment.getId(), "SUCCESS",
                "下载附件 " + attachment.getOriginalFileName());
        return new Download(path, attachment.getOriginalFileName(), attachment.getDetectedMime());
    }

    // ---------------- 授权 ----------------

    private boolean canView(SysUser me, LeaveRequest req, LeaveRequestRevision rev) {
        if (req.getStudentId().equals(me.getId())) {
            return true;
        }
        Long classId = rev.getClassIdSnapshot();
        Long collegeId = rev.getCollegeIdSnapshot();
        if (scopeService.isCounselorOf(me.getId(), classId)) {
            return true;
        }
        ApprovalStep current = currentStepOf(req);
        if (current != null && scopeService.canHandleStep(me.getId(),
                current.getApproverRoleCodeSnapshot(), current.getAssignedUserId(), classId, collegeId)) {
            return true;
        }
        return scopeService.hasRole(me.getId(), "ADMIN");
    }

    /** 医疗附件单独授权：本人、本班辅导员、明确允许查看医疗附件的当前节点、管理员。 */
    private boolean medicalVisible(SysUser me, LeaveRequest req, LeaveRequestRevision rev) {
        if (req.getStudentId().equals(me.getId())) {
            return true;
        }
        if (scopeService.isCounselorOf(me.getId(), rev.getClassIdSnapshot())) {
            return true;
        }
        ApprovalStep current = currentStepOf(req);
        if (current != null && Integer.valueOf(1).equals(current.getVisibleAttachment())
                && scopeService.canHandleStep(me.getId(), current.getApproverRoleCodeSnapshot(),
                current.getAssignedUserId(), rev.getClassIdSnapshot(), rev.getCollegeIdSnapshot())) {
            return true;
        }
        return scopeService.hasRole(me.getId(), "ADMIN");
    }

    private ApprovalStep currentStepOf(LeaveRequest req) {
        if (req.getCurrentStepNo() == null || req.getCurrentRoundNo() == null) {
            return null;
        }
        return stepMapper.selectOne(new LambdaQueryWrapper<ApprovalStep>()
                .eq(ApprovalStep::getRequestId, req.getId())
                .eq(ApprovalStep::getRoundNo, req.getCurrentRoundNo())
                .eq(ApprovalStep::getStepNo, req.getCurrentStepNo())
                .isNull(ApprovalStep::getAction)
                .last("limit 1"));
    }

    // ---------------- 工具 ----------------

    private SysUser requireUser(LoginUser login) {
        SysUser me = userMapper.selectById(login.getUserId());
        if (me == null || (me.getEnabled() != null && me.getEnabled() == 0)) {
            throw new BusinessException(401, "账号不可用或登录已过期");
        }
        return scopeService.enrich(me);
    }

    private LeaveRequest mustGet(Long requestId) {
        LeaveRequest req = requestMapper.selectById(requestId);
        if (req == null) {
            throw new BusinessException("申请不存在");
        }
        return req;
    }

    private LeaveRequestRevision revisionOf(LeaveRequest req) {
        if (req.getCurrentRevisionNo() == null) {
            return null;
        }
        return revisionMapper.selectOne(new LambdaQueryWrapper<LeaveRequestRevision>()
                .eq(LeaveRequestRevision::getRequestId, req.getId())
                .eq(LeaveRequestRevision::getRevisionNo, req.getCurrentRevisionNo())
                .last("limit 1"));
    }

    /** 存储键由服务端生成，这里再做一次越界校验，防止路径穿越。 */
    private Path safeResolve(String storageKey) {
        Path path = root.resolve(storageKey).normalize();
        if (!path.startsWith(root)) {
            throw new BusinessException(400, "非法的附件路径");
        }
        return path;
    }

    private String extensionOf(String name) {
        int i = name.lastIndexOf('.');
        if (i < 0 || i == name.length() - 1) {
            return "";
        }
        return name.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    /** 读取文件头若干字节，用于类型识别。 */
    private byte[] readHeader(MultipartFile file, int len) {
        byte[] buf = new byte[len];
        try (InputStream in = file.getInputStream()) {
            int read = in.readNBytes(buf, 0, len);
            if (read < len) {
                byte[] shorter = new byte[Math.max(read, 0)];
                System.arraycopy(buf, 0, shorter, 0, Math.max(read, 0));
                return shorter;
            }
            return buf;
        } catch (IOException e) {
            throw new BusinessException(500, "附件读取失败，请重试");
        }
    }

    /** PDF 以 %PDF 开头；PNG 有固定 8 字节签名；JPG 以 FF D8 FF 开头。 */
    private boolean magicMatches(String ext, byte[] head) {
        if (head == null || head.length < 3) {
            return false;
        }
        switch (ext) {
            case "pdf":
                return head.length >= 4 && head[0] == 0x25 && head[1] == 0x50
                        && head[2] == 0x44 && head[3] == 0x46;
            case "png":
                return head.length >= 8 && (head[0] & 0xFF) == 0x89 && head[1] == 0x50
                        && head[2] == 0x4E && head[3] == 0x47 && (head[4] & 0xFF) == 0x0D
                        && (head[5] & 0xFF) == 0x0A && (head[6] & 0xFF) == 0x1A && (head[7] & 0xFF) == 0x0A;
            case "jpg":
            case "jpeg":
                return (head[0] & 0xFF) == 0xFF && (head[1] & 0xFF) == 0xD8 && (head[2] & 0xFF) == 0xFF;
            default:
                return false;
        }
    }

    private String sanitizeName(String name) {
        String n = name.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        return n.length() > 200 ? n.substring(0, 200) : n;
    }

    private byte[] sha256(Path path) {
        try (InputStream in = Files.newInputStream(path)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                md.update(buf, 0, n);
            }
            return md.digest();
        } catch (Exception e) {
            return null;
        }
    }

    private void writeAccessLog(SysUser me, Long attachmentId, String action, String result) {
        AttachmentAccessLog log = new AttachmentAccessLog();
        log.setAttachmentId(attachmentId);
        log.setOperatorId(me.getId());
        log.setOperatorRoleCode(me.getRoleCode());
        log.setAccessAction(action);
        log.setResult(result);
        log.setAccessedAt(now());
        accessLogMapper.insert(log);
    }

    private void writeAudit(SysUser me, String actionCode, Long targetId, String result, String note) {
        AuditLog log = new AuditLog();
        log.setOperatorId(me.getId());
        log.setOperatorRoleCode(me.getRoleCode());
        log.setActionCode(actionCode);
        log.setTargetType("ATTACHMENT");
        log.setTargetId(targetId);
        log.setResult(result);
        try {
            log.setDetailJson(objectMapper.writeValueAsString(Map.of("note", note)));
        } catch (Exception ignored) {
            log.setDetailJson(null);
        }
        log.setOccurredAt(now());
        auditLogMapper.insert(log);
    }

    /** 下载结果：文件路径、原始文件名、MIME。 */
    public record Download(Path path, String fileName, String mime) {
    }
}
