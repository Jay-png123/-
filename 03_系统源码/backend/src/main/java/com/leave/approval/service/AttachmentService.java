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
import com.leave.approval.security.AttachmentCipherService;
import com.leave.approval.security.LoginUser;
import com.leave.approval.security.VirusScanService;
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
    private final VirusScanService virusScanService;
    private final AttachmentCipherService attachmentCipherService;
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
                             VirusScanService virusScanService,
                             AttachmentCipherService attachmentCipherService,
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
        this.virusScanService = virusScanService;
        this.attachmentCipherService = attachmentCipherService;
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
        byte[] plain;
        try {
            plain = file.getBytes();
        } catch (IOException e) {
            throw new BusinessException(500, "附件读取失败，请重试");
        }
        // 扫描必须在明文上进行：扫描器不认识本服务的密文格式。
        // 临时文件放在受保护目录下，扫描结束立即删除，不留在 uploads 里。
        Path temp = safeResolve(".scan/" + UUID.randomUUID() + "." + ext);
        try {
            Files.createDirectories(temp.getParent());
            Files.write(temp, plain);
            virusScanService.scan(temp);
        } catch (BusinessException e) {
            deleteQuietly(temp);
            throw e;
        } catch (IOException e) {
            deleteQuietly(temp);
            throw new BusinessException(500, "附件保存失败，请重试");
        }
        deleteQuietly(temp);

        byte[] hash = sha256(plain);
        try {
            Files.createDirectories(target.getParent());
            // 密文落盘：拿到 uploads 目录也无法直接查看材料
            Files.write(target, attachmentCipherService.encrypt(plain));
        } catch (IOException e) {
            deleteQuietly(target);
            throw new BusinessException(500, "附件保存失败，请重试");
        }

        Attachment attachment = new Attachment();
        attachment.setRevisionId(rev.getId());
        attachment.setOriginalFileName(sanitizeName(original));
        attachment.setStorageKey(storageKey);
        attachment.setSizeBytes(file.getSize());
        // 不信任客户端 Content-Type：按已校验的扩展名（magic 已通过）落库。
        attachment.setDetectedMime(mimeOf(ext));
        attachment.setSha256(hash);
        attachment.setIsMedical(medical ? 1 : 0);
        attachment.setUploadStatus("READY");
        attachment.setUploaderId(me.getId());
        attachmentMapper.insert(attachment);

        // 审计只记附件 ID 与类型，不记原始文件名，避免管理员通过审计反推医疗材料内容
        writeAudit(me, "ATTACHMENT_UPLOAD", attachment.getId(), "SUCCESS",
                "申请 " + req.getRequestNo() + " 上传附件 #" + attachment.getId()
                        + "（" + ext + "，" + attachment.getSizeBytes() + " 字节，已加密存储）");

        Map<String, Object> data = new HashMap<>();
        data.put("id", attachment.getId());
        data.put("fileName", attachment.getOriginalFileName());
        data.put("sizeBytes", attachment.getSizeBytes());
        data.put("isMedical", attachment.getIsMedical());
        return data;
    }

    public boolean hasAttachment(Long revisionId) {
        return attachmentMapper.selectCount(new LambdaQueryWrapper<Attachment>()
                .eq(Attachment::getRevisionId, revisionId)) > 0;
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
        return access(login, attachmentId, "DOWNLOAD");
    }

    /** 在线预览：与下载同一套对象级授权，访问日志动作记为 VIEW。 */
    public Download preview(LoginUser login, Long attachmentId) {
        return access(login, attachmentId, "VIEW");
    }

    private Download access(LoginUser login, Long attachmentId, String action) {
        SysUser me = requireUser(login);
        Attachment attachment = attachmentMapper.selectById(attachmentId);
        if (attachment == null || !"READY".equals(attachment.getUploadStatus())) {
            throw new BusinessException("附件不存在");
        }
        LeaveRequestRevision rev = revisionMapper.selectById(attachment.getRevisionId());
        LeaveRequest req = rev == null ? null : requestMapper.selectById(rev.getRequestId());

        boolean allowed = req != null && rev != null && canView(me, req, rev)
                && (!Integer.valueOf(1).equals(attachment.getIsMedical()) || medicalVisible(me, req, rev));
        writeAccessLog(me, attachment.getId(), action, allowed ? "ALLOW" : "DENY");
        if (!allowed) {
            writeAudit(me, "ATTACHMENT_" + action, attachment.getId(), "DENIED", "越权访问附件被拒绝");
            throw new BusinessException(403, "无权访问该附件");
        }
        Path path = safeResolve(attachment.getStorageKey());
        if (!Files.exists(path)) {
            writeAudit(me, "ATTACHMENT_" + action, attachment.getId(), "FAILED", "附件文件缺失");
            throw new BusinessException(404, "附件文件已不存在");
        }
        byte[] content;
        try {
            content = attachmentCipherService.decrypt(Files.readAllBytes(path));
        } catch (BusinessException e) {
            writeAudit(me, "ATTACHMENT_" + action, attachment.getId(), "FAILED", "附件解密失败");
            throw e;
        } catch (IOException e) {
            writeAudit(me, "ATTACHMENT_" + action, attachment.getId(), "FAILED", "附件读取失败");
            throw new BusinessException(500, "附件读取失败，请重试");
        }
        // 审计只记附件 ID 与动作，不记文件名
        writeAudit(me, "ATTACHMENT_" + action, attachment.getId(), "SUCCESS",
                ("VIEW".equals(action) ? "预览附件 #" : "下载附件 #") + attachment.getId());
        return new Download(content, attachment.getOriginalFileName(), mimeOfKey(attachment.getStorageKey()));
    }

    /**
     * 退回重提时把上一版本附件复制到新版本。
     *
     * <p>attachment.storage_key 有唯一约束，不能直接复用同一存储键；这里复制文件本体并生成新键，
     * 旧版本记录保留，满足“历史材料可追溯”。文件缺失时跳过，不阻断重提。
     */
    @Transactional
    public int copyToRevision(Long fromRevisionId, Long toRevisionId, Long uploaderId) {
        if (fromRevisionId == null || toRevisionId == null || fromRevisionId.equals(toRevisionId)) {
            return 0;
        }
        List<Attachment> source = attachmentMapper.selectList(
                new LambdaQueryWrapper<Attachment>()
                        .eq(Attachment::getRevisionId, fromRevisionId)
                        .eq(Attachment::getUploadStatus, "READY")
                        .orderByAsc(Attachment::getId));
        int copied = 0;
        for (Attachment old : source) {
            Path oldPath = safeResolve(old.getStorageKey());
            if (!Files.exists(oldPath)) {
                continue;
            }
            String ext = extensionOf(old.getStorageKey());
            String storageKey = now().format(MONTH) + "/" + UUID.randomUUID() + "." + ext;
            Path target = safeResolve(storageKey);
            try {
                Files.createDirectories(target.getParent());
                Files.copy(oldPath, target, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                throw new BusinessException(500, "退回材料复制失败，请重试");
            }
            Attachment copy = new Attachment();
            copy.setRevisionId(toRevisionId);
            copy.setOriginalFileName(old.getOriginalFileName());
            copy.setStorageKey(storageKey);
            copy.setSizeBytes(old.getSizeBytes());
            copy.setDetectedMime(mimeOf(ext));
            copy.setSha256(old.getSha256());
            copy.setIsMedical(old.getIsMedical());
            copy.setUploadStatus("READY");
            copy.setUploaderId(uploaderId == null ? old.getUploaderId() : uploaderId);
            attachmentMapper.insert(copy);
            copied++;
        }
        return copied;
    }


    // ---------------- 授权 ----------------

    private boolean canView(SysUser me, LeaveRequest req, LeaveRequestRevision rev) {
        if (req.getStudentId().equals(me.getId())) {
            return true;
        }
        // 只有“当前审批节点且确属本人处理”的审批人可看附件；班主任身份本身不构成附件授权。
        Long classId = rev.getClassIdSnapshot();
        Long collegeId = rev.getCollegeIdSnapshot();
        ApprovalStep current = currentStepOf(req);
        return current != null && scopeService.canHandleStep(me.getId(),
                current.getApproverRoleCodeSnapshot(), current.getAssignedUserId(), classId, collegeId);
    }

    /** 医疗附件单独授权：本人、当前节点且规则明确允许看附件的审批人；管理员默认不可见。 */
    private boolean medicalVisible(SysUser me, LeaveRequest req, LeaveRequestRevision rev) {
        if (req.getStudentId().equals(me.getId())) {
            return true;
        }
        ApprovalStep current = currentStepOf(req);
        return current != null && Integer.valueOf(1).equals(current.getVisibleAttachment())
                && scopeService.canHandleStep(me.getId(), current.getApproverRoleCodeSnapshot(),
                current.getAssignedUserId(), rev.getClassIdSnapshot(), rev.getCollegeIdSnapshot());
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

    /** 服务端根据已校验的扩展名给出受控 MIME，不回显客户端上报值。 */
    private String mimeOf(String ext) {
        return switch (ext == null ? "" : ext.toLowerCase(Locale.ROOT)) {
            case "pdf" -> "application/pdf";
            case "png" -> "image/png";
            case "jpg", "jpeg" -> "image/jpeg";
            default -> "application/octet-stream";
        };
    }

    private String mimeOfKey(String storageKey) {
        return mimeOf(extensionOf(storageKey == null ? "" : storageKey));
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

    private byte[] sha256(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return md.digest(data);
        } catch (Exception e) {
            return null;
        }
    }

    /** 临时文件/半成品清理：失败不覆盖原始异常。 */
    private void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // 清理失败不影响主流程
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

    /** 下载结果：文件内容（已解密）、原始文件名、MIME。 */
    public record Download(byte[] content, String fileName, String mime) {
    }
}
