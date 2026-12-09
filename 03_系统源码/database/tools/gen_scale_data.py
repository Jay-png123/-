"""生成规模化测试数据（18000 账号 / 2 万申请），用于验证系统在真实体量下能否正常运行。

只写入 leave_approval_scale 库；不碰演示库。
"""
import io
import os
import random

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "scale_data.sql")
HASH = "$2a$10$V/4UZmPsuONun0XLDe0X8.9UHK1mjF7f0SHqY1HRdu4IfyRzvu6r2"  # 12345678

COLLEGES = 18
CLASSES = 430
STUDENTS = 17000
STAFF = 1400
COURSES = 2000
REQUESTS = 20000
AUDITS = 40000

random.seed(20261209)

COLLEGE_NAMES = [
    "信息工程学院", "外国语学院", "数学与统计学院", "物理与信息工程学院", "化学与材料学院",
    "海洋与食品学院", "资源与环境科学学院", "文学与传播学院", "政治与社会发展学院",
    "教育科学学院", "体育学院", "音乐与舞蹈学院", "美术与设计学院", "商学院",
    "应用科技学院", "马克思主义学院", "国际教育学院", "继续教育学院",
]
MAJORS = [
    "计算机科学与技术", "软件工程", "物联网工程", "数据科学与大数据技术", "网络工程",
    "英语", "商务英语", "数学与应用数学", "物理学", "化学", "生物科学", "食品科学与工程",
    "环境科学", "汉语言文学", "广播电视学", "小学教育", "学前教育", "体育教育",
    "音乐学", "舞蹈学", "视觉传达设计", "环境设计", "市场营销", "国际经济与贸易",
    "财务管理", "物流管理", "电子商务", "应用心理学",
]
SURNAMES = "陈林黄张李王吴刘蔡杨许郑谢郭洪邱曾廖赖徐周叶苏庄江吕何罗高萧潘朱简钟彭游詹胡施沈余卢梁赵方金戴"
GIVEN = ["伟", "芳", "娜", "敏", "静", "丽", "强", "磊", "洋", "艳", "勇", "军", "杰", "娟", "涛",
         "明", "超", "秀英", "霞", "平", "刚", "桂英", "文", "辉", "建国", "雪", "梅", "琳", "晨", "宇"]

out = io.open(OUT, "w", encoding="utf-8", newline="\n")
w = out.write


def batch(prefix, rows, size=2000):
    """把 rows 分批写成多条 INSERT，避免单条语句过长。"""
    for i in range(0, len(rows), size):
        chunk = rows[i:i + size]
        w(prefix)
        w(",\n".join(chunk))
        w(";\n")


w("SET NAMES utf8mb4;\nSET autocommit=0;\nSET unique_checks=0;\nSET foreign_key_checks=0;\n")
for t in ("student_course", "course", "user_building_scope", "user_college_scope", "user_class_scope",
          "sys_user_role", "approval_step", "leave_request_revision", "leave_request", "audit_log",
          "org_class", "org_college", "sys_user"):
    w(f"DELETE FROM {t};\n")

# ---------- 学院 ----------
batch("INSERT INTO org_college (id, name, enabled) VALUES\n",
      [f"({i+1},'{COLLEGE_NAMES[i]}',1)" for i in range(COLLEGES)])

# ---------- 班级 ----------
classes = []
for i in range(CLASSES):
    college = i % COLLEGES + 1
    major = MAJORS[i % len(MAJORS)]
    grade = 2022 + (i % 4)
    classes.append((i + 1, college, grade, f"{major}{str(grade)[2:]}{i % 4 + 1:02d}班"))
batch("INSERT INTO org_class (id, college_id, grade, name, enabled) VALUES\n",
      [f"({c[0]},{c[1]},'{c[2]}','{c[3]}',1)" for c in classes])

# ---------- 用户 ----------
user_rows = []
uid = 1
student_ids = []
for i in range(STUDENTS):
    sno = f"{231304000 + i}"
    name = random.choice(SURNAMES) + random.choice(GIVEN)
    student_ids.append(uid)
    user_rows.append(f"({uid},'{sno}','{HASH}','{name}','{sno}',1)")
    uid += 1
counselor_ids = []
for i in range(CLASSES):
    name = random.choice(SURNAMES) + random.choice(GIVEN)
    counselor_ids.append(uid)
    user_rows.append(f"({uid},'t{10000+i}','{HASH}','{name}',NULL,1)")
    uid += 1
leader_ids = []
for i in range(COLLEGES * 2):
    name = random.choice(SURNAMES) + random.choice(GIVEN)
    leader_ids.append(uid)
    user_rows.append(f"({uid},'t{11000+i}','{HASH}','{name}',NULL,1)")
    uid += 1
teacher_ids = []
for i in range(STAFF - CLASSES - COLLEGES * 2):
    name = random.choice(SURNAMES) + random.choice(GIVEN)
    teacher_ids.append(uid)
    user_rows.append(f"({uid},'t{12000+i}','{HASH}','{name}',NULL,1)")
    uid += 1
batch("INSERT INTO sys_user (id, username, password_hash, real_name, student_no, enabled) VALUES\n", user_rows)

# ---------- 角色（id 与 user_id 对齐，便于后续范围表引用）----------
role_rows = []
for i in student_ids:
    role_rows.append(f"({i},{i},9,'2020-01-01 00:00:00')")
for i in counselor_ids:
    role_rows.append(f"({i},{i},2,'2020-01-01 00:00:00')")
for i, u in enumerate(leader_ids):
    role_rows.append(f"({u},{u},{3 if i % 2 == 0 else 4},'2020-01-01 00:00:00')")
for u in teacher_ids:
    role_rows.append(f"({u},{u},7,'2020-01-01 00:00:00')")
batch("INSERT INTO sys_user_role (id, user_id, role_id, effective_from) VALUES\n", role_rows, 3000)

# ---------- 班级范围 ----------
scope_rows = [f"({u},{((k) % CLASSES) + 1},'2020-01-01 00:00:00')" for k, u in enumerate(student_ids)]
scope_rows += [f"({u},{k + 1},'2020-01-01 00:00:00')" for k, u in enumerate(counselor_ids)]
batch("INSERT INTO user_class_scope (user_role_id, class_id, effective_from) VALUES\n", scope_rows, 3000)

# ---------- 学院范围（院领导、院长）----------
college_rows = [f"({u},{(k // 2) + 1},'2020-01-01 00:00:00')" for k, u in enumerate(leader_ids)]
batch("INSERT INTO user_college_scope (user_role_id, college_id, effective_from) VALUES\n", college_rows)

# ---------- 课程 ----------
course_rows = []
for cid in range(1, COURSES + 1):
    teacher = teacher_ids[cid % len(teacher_ids)]
    cls = (cid % CLASSES) + 1
    weekday = cid % 5 + 1
    start_p = (cid % 4) * 2 + 1
    course_rows.append(
        f"({cid},'C{cid:04d}','课程{cid}',{cls},{teacher},{weekday},{start_p},{start_p+1},"
        f"'教学楼{100 + cid % 300}',1,18,'ALL')")
batch("INSERT INTO course (id, code, name, class_id, teacher_id, weekday, start_period, end_period, "
      "classroom, start_week, end_week, parity) VALUES\n", course_rows, 1000)

# ---------- 选课：每人 6 门，去重 ----------
enroll = []
for u in student_ids:
    picks = {(u * 7 + k * 131) % COURSES + 1 for k in range(6)}
    enroll += [f"({u},{c})" for c in picks]
batch("INSERT INTO student_course (student_id, course_id) VALUES\n", enroll, 5000)

# ---------- 申请 ----------
statuses = ["APPROVED"] * 6 + ["COMPLETED"] * 2 + ["PENDING"] + ["REJECTED"]
req_rows, rev_rows, step_rows = [], [], []
for rid in range(1, REQUESTS + 1):
    sid = student_ids[(rid * 37) % STUDENTS]
    st = statuses[rid % len(statuses)]
    class_id = (sid - 1) % CLASSES + 1
    college_id = (class_id - 1) % COLLEGES + 1
    req_rows.append(
        f"({rid},'LV2026{rid:06d}',{sid},1,'{st}',1,1,'2026-11-01 08:00:00','2026-11-02 08:00:00')")
    rev_rows.append(
        f"({rid},{rid},1,'学生{sid}','{231304000 + sid - 1}','{college_id}','学院{college_id}',"
        f"'{class_id}','班级{class_id}',1,'PERSONAL','事假','2026-11-10 08:00:00','2026-11-12 18:00:00',"
        f"3,'NATURAL_DAY_INCLUSIVE_V1',4,'课程1',UNHEX('00'),UNHEX('000000000000000000000000'),'v1',{sid},"
        f"'2026-11-01 08:00:00','2026-11-01 08:00:00')")
    if st in ("APPROVED", "COMPLETED", "REJECTED"):
        counselor = counselor_ids[class_id - 1]
        act = "REJECT" if st == "REJECTED" else "APPROVE"
        step_rows.append(
            f"({rid},{rid},1,1,1,2,'COUNSELOR',{counselor},'{act}','同意',1,0,"
            f"'2026-11-01 09:00:00','2026-11-02 09:00:00')")

batch("INSERT INTO leave_request (id, request_no, student_id, current_revision_no, status, current_round_no, "
      "current_step_no, created_at, updated_at) VALUES\n", req_rows, 2000)
batch("INSERT INTO leave_request_revision (id, request_id, revision_no, student_name_snapshot, student_no_snapshot, "
      "college_id_snapshot, college_name_snapshot, class_id_snapshot, class_name_snapshot, leave_type_id, "
      "leave_type_code_snapshot, leave_type_name_snapshot, start_time, end_time, duration_days, "
      "duration_policy_version, period_count, leave_courses, reason_ciphertext, reason_nonce, reason_key_version, "
      "submitted_by, submitted_at, created_at) VALUES\n", rev_rows, 1000)
batch("INSERT INTO approval_step (request_id, revision_id, round_no, step_no, rule_set_version, approver_role_id, "
      "approver_role_code_snapshot, assigned_user_id, action, comment, visible_reason, visible_attachment, "
      "assigned_at, acted_at) VALUES\n", step_rows, 2000)

# ---------- 审计日志 ----------
audit_rows = []
for i in range(AUDITS):
    rid = i % REQUESTS + 1
    sid = student_ids[(i * 13) % STUDENTS]
    audit_rows.append(
        f"({sid},'STUDENT','LEAVE_SUBMIT','LEAVE_REQUEST',{rid},'SUCCESS','{{\"note\":\"提交\"}}','2026-11-01 08:00:00')")
batch("INSERT INTO audit_log (operator_id, operator_role_code, action_code, target_type, target_id, result, "
      "detail_json, occurred_at) VALUES\n", audit_rows, 2000)

w("COMMIT;\n")
out.close()
print("generated")
