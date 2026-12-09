-- =============================================================================
-- AI-智多星 建表脚本
-- 版本：v0.3（D1–D11 已确认；按设计评审修订，见 docs/design/05.设计方案评审结果.md）    日期：2026-12-09
-- 数据库：PostgreSQL 17（目标版本，见架构 E2；使用 UNIQUE NULLS NOT DISTINCT，需 15 及以上）
-- 设计文档：docs/design/03.数据库设计.md
--
-- 约定（详见设计文档第 2 章）：
--   1. 表名、字段名 snake_case，表名用单数；后台治理类表加 sys_ 前缀。
--   2. 主键统一 id bigint GENERATED ALWAYS AS IDENTITY。
--   3. 禁止物理外键：关联字段只建索引，完整性由应用层（Service）维护。
--   4. 时间统一 timestamptz（UTC 存储）；按"北京时间自然日"统计的日期列用 date，
--      其值按 Asia/Shanghai 计算后写入。
--   5. 状态 / 类型用 varchar + CHECK 约束；难度为有序等级，用 smallint（1 初级、2 中级、3 高级）。
--   6. 可变表都有 created_at、updated_at；只追加的流水表只有 created_at（即事件发生时间）。
--      updated_at 由应用层（MyBatis-Plus 自动填充）维护。
--   7. 本脚本含表结构、系统参数初始值，以及权限点和预置角色的初始化数据（清单见 API 设计 2.4）；
--      初始超级管理员账号由首次部署的迁移按环境变量创建，不写入本脚本。
-- =============================================================================


-- =============================================================================
-- M1 学员账号
-- =============================================================================

CREATE TABLE student (
    id              bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    email           varchar(254) NOT NULL,
    password_hash   varchar(100) NOT NULL,
    nickname        varchar(20)  NOT NULL,
    status          varchar(16)  NOT NULL DEFAULT 'NORMAL',
    last_login_at   timestamptz  NULL,
    last_active_at  timestamptz  NULL,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    updated_at      timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uk_student_email UNIQUE (email),
    CONSTRAINT ck_student_email_lower CHECK (email = lower(email)),
    CONSTRAINT ck_student_nickname CHECK (char_length(btrim(nickname)) > 0),
    CONSTRAINT ck_student_status CHECK (status IN ('NORMAL', 'DISABLED'))
);
CREATE INDEX idx_student_created_at ON student (created_at);
COMMENT ON TABLE  student IS '学员账号；学员自行注册，后台不能新增或删除';
COMMENT ON COLUMN student.email IS '登录邮箱，统一转小写后存储，全平台唯一，本期不可修改';
COMMENT ON COLUMN student.password_hash IS 'BCrypt 密码摘要，不存明文';
COMMENT ON COLUMN student.nickname IS '昵称；注册时默认取邮箱 @ 前部分（超长截断），学员可修改';
COMMENT ON COLUMN student.status IS 'NORMAL 正常、DISABLED 已禁用（禁用后不能登录）';
COMMENT ON COLUMN student.last_active_at IS '最近活跃时间（后台学员列表"最近活跃"），应用层限频更新';
COMMENT ON COLUMN student.created_at IS '注册时间';

CREATE TABLE student_daily_activity (
    id              bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    student_id      bigint      NOT NULL,
    activity_date   date        NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uk_student_daily_activity UNIQUE (student_id, activity_date)
);
CREATE INDEX idx_student_daily_activity_date ON student_daily_activity (activity_date);
COMMENT ON TABLE  student_daily_activity IS '学员每日活跃记录，用于日活、周活统计；同一学员同一天只有一行';
COMMENT ON COLUMN student_daily_activity.activity_date IS '活跃日期（北京时间自然日）';
COMMENT ON COLUMN student_daily_activity.created_at IS '当日首次活跃时间';


-- =============================================================================
-- M2 后台账号与权限
-- =============================================================================

CREATE TABLE sys_user (
    id              bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    username        varchar(32)  NOT NULL,
    password_hash   varchar(100) NOT NULL,
    real_name       varchar(32)  NOT NULL,
    status          varchar(16)  NOT NULL,
    last_login_at   timestamptz  NULL,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    updated_at      timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uk_sys_user_username UNIQUE (username),
    CONSTRAINT ck_sys_user_status CHECK (status IN ('ENABLED', 'DISABLED'))
);
COMMENT ON TABLE  sys_user IS '系统用户（后台账号），与学员账号相互独立';
COMMENT ON COLUMN sys_user.username IS '登录账号，唯一，不绑定邮箱';
COMMENT ON COLUMN sys_user.real_name IS '姓名，用于后台展示和操作日志';
COMMENT ON COLUMN sys_user.status IS 'ENABLED 启用、DISABLED 停用（停用后立即不能登录）';

CREATE TABLE sys_role (
    id              bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code            varchar(32)  NULL,
    name            varchar(32)  NOT NULL,
    description     varchar(200) NULL,
    is_preset       boolean      NOT NULL,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    updated_at      timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uk_sys_role_code UNIQUE (code),
    CONSTRAINT uk_sys_role_name UNIQUE (name),
    CONSTRAINT ck_sys_role_preset_code CHECK (is_preset = (code IS NOT NULL))
);
COMMENT ON TABLE  sys_role IS '角色；预置角色不可删除，超级管理员拥有全部权限';
COMMENT ON COLUMN sys_role.code IS '预置角色编码（如 SUPER_ADMIN），自定义角色为空；程序按编码识别超级管理员';
COMMENT ON COLUMN sys_role.is_preset IS '是否预置角色';

CREATE TABLE sys_permission (
    id              bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code            varchar(64) NOT NULL,
    menu_code       varchar(32) NOT NULL,
    menu_name       varchar(32) NOT NULL,
    action          varchar(16) NOT NULL,
    sort_order      integer     NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uk_sys_permission_code UNIQUE (code),
    CONSTRAINT uk_sys_permission_menu_action UNIQUE (menu_code, action),
    CONSTRAINT ck_sys_permission_action
        CHECK (action IN ('VIEW', 'CREATE', 'UPDATE', 'DELETE', 'TOGGLE', 'IMPORT'))
);
COMMENT ON TABLE  sys_permission IS '权限点 = 菜单 × 操作；由数据迁移初始化，后台不可增删';
COMMENT ON COLUMN sys_permission.code IS '权限点编码，如 course:update，接口鉴权注解引用此值';
COMMENT ON COLUMN sys_permission.action IS 'VIEW 查看、CREATE 新增、UPDATE 编辑、DELETE 删除、TOGGLE 启用停用、IMPORT 导入';

CREATE TABLE sys_role_permission (
    id              bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    role_id         bigint      NOT NULL,
    permission_id   bigint      NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uk_sys_role_permission UNIQUE (role_id, permission_id)
);
CREATE INDEX idx_sys_role_permission_permission ON sys_role_permission (permission_id);
COMMENT ON TABLE sys_role_permission IS '角色—权限点关联';

CREATE TABLE sys_user_role (
    id              bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id         bigint      NOT NULL,
    role_id         bigint      NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uk_sys_user_role UNIQUE (user_id, role_id)
);
CREATE INDEX idx_sys_user_role_role ON sys_user_role (role_id);
COMMENT ON TABLE sys_user_role IS '系统用户—角色关联；一个用户可有多个角色，权限取并集';


-- =============================================================================
-- M3 学科与课程
-- =============================================================================

CREATE TABLE subject (
    id              bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name            varchar(32) NOT NULL,
    sort_order      integer     NOT NULL,
    status          varchar(16) NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uk_subject_name UNIQUE (name),
    CONSTRAINT ck_subject_status CHECK (status IN ('ENABLED', 'DISABLED'))
);
COMMENT ON TABLE  subject IS '学科，如 Java、Python、前端、大模型';
COMMENT ON COLUMN subject.sort_order IS '展示顺序，升序';
COMMENT ON COLUMN subject.status IS 'ENABLED 启用、DISABLED 停用（停用后其下阶段、课程、题目在前台不可见）';

CREATE TABLE subject_stage (
    id              bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    subject_id      bigint      NOT NULL,
    name            varchar(64) NOT NULL,
    sort_order      integer     NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uk_subject_stage_name UNIQUE (subject_id, name)
);
CREATE INDEX idx_subject_stage_subject ON subject_stage (subject_id, sort_order);
COMMENT ON TABLE  subject_stage IS '学科阶段，全站内容分类锚点；不单独启停，随学科停用而下线';
COMMENT ON COLUMN subject_stage.sort_order IS '学科内顺序；"第 N 阶段"按此顺序展示';

CREATE TABLE course (
    id                  bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    subject_stage_id    bigint       NOT NULL,
    name                varchar(100) NOT NULL,
    description         varchar(500) NULL,
    sort_order          integer      NOT NULL,
    status              varchar(16)  NOT NULL,
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uk_course_name UNIQUE (name),
    CONSTRAINT ck_course_status CHECK (status IN ('ENABLED', 'DISABLED'))
);
CREATE INDEX idx_course_stage ON course (subject_stage_id, sort_order);
COMMENT ON TABLE  course IS '课程，归属一个学科阶段，可被多条路线引用';
COMMENT ON COLUMN course.description IS '课程简介';
COMMENT ON COLUMN course.sort_order IS '学科阶段内顺序';
COMMENT ON COLUMN course.status IS 'ENABLED 启用、DISABLED 停用（停用后前台不可见，其下课时随之下线）';

CREATE TABLE lesson (
    id              bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    course_id       bigint       NOT NULL,
    name            varchar(100) NOT NULL,
    bvid            varchar(12)  NOT NULL,
    page_no         integer      NULL,
    sort_order      integer      NOT NULL,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    updated_at      timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT ck_lesson_bvid CHECK (bvid ~ '^BV[0-9A-Za-z]{10}$'),
    CONSTRAINT ck_lesson_page_no CHECK (page_no IS NULL OR page_no >= 1)
);
CREATE INDEX idx_lesson_course ON lesson (course_id, sort_order);
COMMENT ON TABLE  lesson IS '课时，对应一个 B 站视频或其分 P；不单独启停，随课程停用而下线';
COMMENT ON COLUMN lesson.bvid IS 'B 站视频 BV 号；后台填视频地址时由应用层解析出 BV 号';
COMMENT ON COLUMN lesson.page_no IS '分 P 序号，从 1 开始；为空表示整个视频';
COMMENT ON COLUMN lesson.sort_order IS '课程内顺序';


-- =============================================================================
-- M4 题库
-- =============================================================================

CREATE TABLE practice_question (
    id                  bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    subject_stage_id    bigint      NOT NULL,
    question_type       varchar(16) NOT NULL,
    difficulty          smallint    NOT NULL,
    stem                text        NOT NULL,
    options             jsonb       NULL,
    correct_answer      jsonb       NULL,
    reference_answer    text        NULL,
    scoring_points      jsonb       NULL,
    analysis            text        NULL,
    sort_order          integer     NOT NULL,
    status              varchar(16) NOT NULL,
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_practice_question_type
        CHECK (question_type IN ('TRUE_FALSE', 'SINGLE_CHOICE', 'MULTIPLE_CHOICE', 'SHORT_ANSWER')),
    CONSTRAINT ck_practice_question_difficulty CHECK (difficulty IN (1, 2, 3)),
    CONSTRAINT ck_practice_question_status CHECK (status IN ('ENABLED', 'DISABLED')),
    CONSTRAINT ck_practice_question_answer_shape CHECK (
        CASE question_type
            WHEN 'TRUE_FALSE' THEN
                options IS NULL AND reference_answer IS NULL AND scoring_points IS NULL
                AND jsonb_typeof(correct_answer) = 'boolean'
            WHEN 'SINGLE_CHOICE' THEN
                reference_answer IS NULL AND scoring_points IS NULL
                AND jsonb_typeof(options) = 'array'
                AND jsonb_typeof(correct_answer) = 'array'
                AND jsonb_array_length(correct_answer) = 1
            WHEN 'MULTIPLE_CHOICE' THEN
                reference_answer IS NULL AND scoring_points IS NULL
                AND jsonb_typeof(options) = 'array'
                AND jsonb_typeof(correct_answer) = 'array'
                AND jsonb_array_length(correct_answer) >= 2
            WHEN 'SHORT_ANSWER' THEN
                options IS NULL AND correct_answer IS NULL
                AND reference_answer IS NOT NULL
                AND jsonb_typeof(scoring_points) = 'array'
        END
    )
);
CREATE INDEX idx_practice_question_stage ON practice_question (subject_stage_id, difficulty, sort_order);
COMMENT ON TABLE  practice_question IS '刷题题目；判断、单选、多选、简答四种题型，答案字段按题型取用（见 CHECK 约束）';
COMMENT ON COLUMN practice_question.question_type IS 'TRUE_FALSE 判断、SINGLE_CHOICE 单选、MULTIPLE_CHOICE 多选、SHORT_ANSWER 简答';
COMMENT ON COLUMN practice_question.difficulty IS '难度：1 初级、2 中级、3 高级；相邻难度即差值为 1';
COMMENT ON COLUMN practice_question.options IS '单选 / 多选的选项，[{"key":"A","content":"..."}]；其他题型为空';
COMMENT ON COLUMN practice_question.correct_answer IS '判断题为 true/false；单选 / 多选为正确选项 key 数组（单选 1 个、多选至少 2 个）；简答题为空';
COMMENT ON COLUMN practice_question.reference_answer IS '简答题参考答案';
COMMENT ON COLUMN practice_question.scoring_points IS '简答题评分要点，字符串数组';
COMMENT ON COLUMN practice_question.analysis IS '解析，作答后展示';
COMMENT ON COLUMN practice_question.sort_order IS '学科阶段内的固定出题顺序';

CREATE TABLE interview_question (
    id                  bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    subject_stage_id    bigint      NOT NULL,
    difficulty          smallint    NOT NULL,
    stem                text        NOT NULL,
    reference_answer    text        NOT NULL,
    key_points          jsonb       NOT NULL,
    status              varchar(16) NOT NULL,
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_interview_question_difficulty CHECK (difficulty IN (1, 2, 3)),
    CONSTRAINT ck_interview_question_status CHECK (status IN ('ENABLED', 'DISABLED')),
    CONSTRAINT ck_interview_question_key_points
        CHECK (jsonb_typeof(key_points) = 'array' AND jsonb_array_length(key_points) >= 1)
);
CREATE INDEX idx_interview_question_stage ON interview_question (subject_stage_id, difficulty);
COMMENT ON TABLE  interview_question IS '面试题（AI 面试的主问题），与刷题题目分库管理';
COMMENT ON COLUMN interview_question.difficulty IS '难度：1 初级、2 中级、3 高级';
COMMENT ON COLUMN interview_question.key_points IS '考察要点，字符串数组，供 AI 追问和评分';


-- =============================================================================
-- M5 学习路线
-- =============================================================================

CREATE TABLE learning_route (
    id              bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name            varchar(64)  NOT NULL,
    description     varchar(500) NULL,
    sort_order      integer      NOT NULL,
    status          varchar(16)  NOT NULL,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    updated_at      timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uk_learning_route_name UNIQUE (name),
    CONSTRAINT ck_learning_route_status CHECK (status IN ('ENABLED', 'DISABLED'))
);
COMMENT ON TABLE  learning_route IS '学习路线；面试范围由引用课程推导，不单独存储';
COMMENT ON COLUMN learning_route.description IS '路线简介';
COMMENT ON COLUMN learning_route.sort_order IS '学员端展示顺序';
COMMENT ON COLUMN learning_route.status IS 'ENABLED 启用（对学员开放）、DISABLED 停用';

CREATE TABLE route_stage (
    id              bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    route_id        bigint      NOT NULL,
    name            varchar(64) NOT NULL,
    sort_order      integer     NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_route_stage_route ON route_stage (route_id, sort_order);
COMMENT ON TABLE route_stage IS '路线阶段';

CREATE TABLE route_stage_course (
    id              bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    route_id        bigint      NOT NULL,
    route_stage_id  bigint      NOT NULL,
    course_id       bigint      NOT NULL,
    sort_order      integer     NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uk_route_stage_course_route_course UNIQUE (route_id, course_id)
);
CREATE INDEX idx_route_stage_course_stage ON route_stage_course (route_stage_id, sort_order);
CREATE INDEX idx_route_stage_course_course ON route_stage_course (course_id);
COMMENT ON TABLE  route_stage_course IS '路线阶段有序引用课程；同一路线内同一课程只能引用一次';
COMMENT ON COLUMN route_stage_course.route_id IS '冗余所属路线，用于唯一约束"同一路线内课程不重复"；须与路线阶段所属路线一致';
COMMENT ON COLUMN route_stage_course.sort_order IS '路线阶段内课程顺序';


-- =============================================================================
-- M6 学习进度
-- =============================================================================

CREATE TABLE lesson_footprint (
    id              bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    student_id      bigint      NOT NULL,
    lesson_id       bigint      NOT NULL,
    click_count     integer     NOT NULL,
    last_clicked_at timestamptz NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uk_lesson_footprint UNIQUE (student_id, lesson_id),
    CONSTRAINT ck_lesson_footprint_click_count CHECK (click_count >= 1)
);
CREATE INDEX idx_lesson_footprint_student_time ON lesson_footprint (student_id, last_clicked_at DESC);
CREATE INDEX idx_lesson_footprint_lesson ON lesson_footprint (lesson_id);
COMMENT ON TABLE  lesson_footprint IS '学习足迹；同一学员同一课时一行，保留最近一次点击时间和累计点击次数';
COMMENT ON COLUMN lesson_footprint.created_at IS '首次点击时间';

CREATE TABLE lesson_click_log (
    id              bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    student_id      bigint      NOT NULL,
    lesson_id       bigint      NOT NULL,
    route_id        bigint      NULL,
    created_at      timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_lesson_click_log_time ON lesson_click_log (created_at);
CREATE INDEX idx_lesson_click_log_lesson ON lesson_click_log (lesson_id);
COMMENT ON TABLE  lesson_click_log IS '课时点击流水，只追加；用于看板按时间范围统计热门路线、热门课程';
COMMENT ON COLUMN lesson_click_log.route_id IS '点击发生时所在的路线；不在路线上下文中点击时为空';
COMMENT ON COLUMN lesson_click_log.created_at IS '点击时间';

CREATE TABLE lesson_completion (
    id              bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    student_id      bigint      NOT NULL,
    lesson_id       bigint      NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uk_lesson_completion UNIQUE (student_id, lesson_id)
);
CREATE INDEX idx_lesson_completion_lesson ON lesson_completion (lesson_id);
CREATE INDEX idx_lesson_completion_time ON lesson_completion (created_at);
COMMENT ON TABLE  lesson_completion IS '课时"已学完"标记；属于学员本身，跨路线共享；取消标记即删除该行';
COMMENT ON COLUMN lesson_completion.created_at IS '标记已学完的时间';

CREATE TABLE student_route_visit (
    id              bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    student_id      bigint      NOT NULL,
    route_id        bigint      NOT NULL,
    last_visited_at timestamptz NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uk_student_route_visit UNIQUE (student_id, route_id)
);
CREATE INDEX idx_student_route_visit_route ON student_route_visit (route_id);
COMMENT ON TABLE  student_route_visit IS '学员最近访问路线详情的时间；用于"继续学习"在课时被多条路线引用时选路线';


-- =============================================================================
-- M7 刷题练习
-- =============================================================================

CREATE TABLE practice_progress (
    id                  bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    student_id          bigint      NOT NULL,
    subject_stage_id    bigint      NOT NULL,
    difficulty          smallint    NULL,
    round_no            integer     NOT NULL,
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uk_practice_progress UNIQUE NULLS NOT DISTINCT (student_id, subject_stage_id, difficulty),
    CONSTRAINT ck_practice_progress_difficulty CHECK (difficulty IS NULL OR difficulty IN (1, 2, 3)),
    CONSTRAINT ck_practice_progress_round CHECK (round_no >= 1)
);
COMMENT ON TABLE  practice_progress IS '练习范围（学科阶段 + 难度筛选）及当前轮次；"重新开始"即轮次 +1，历史作答保留';
COMMENT ON COLUMN practice_progress.difficulty IS '难度筛选：1/2/3；为空表示"全部难度"';
COMMENT ON COLUMN practice_progress.round_no IS '当前轮次，从 1 开始；进度 = 本轮中第一道未作答的题';

CREATE TABLE practice_attempt (
    id              bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    student_id      bigint      NOT NULL,
    question_id     bigint      NOT NULL,
    source          varchar(16) NOT NULL,
    progress_id     bigint      NULL,
    round_no        integer     NULL,
    answer          jsonb       NOT NULL,
    is_correct      boolean     NOT NULL,
    score           smallint    NULL,
    ai_comment      text        NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_practice_attempt_source CHECK (source IN ('PRACTICE', 'MISTAKE_REDO')),
    CONSTRAINT ck_practice_attempt_progress
        CHECK ((source = 'PRACTICE') = (progress_id IS NOT NULL AND round_no IS NOT NULL)),
    CONSTRAINT ck_practice_attempt_score CHECK (score IS NULL OR score BETWEEN 0 AND 100),
    CONSTRAINT ck_practice_attempt_ai CHECK ((score IS NULL) = (ai_comment IS NULL)),
    -- 简答题作答（字符串）去空格后非空且不超过 1000 字
    CONSTRAINT ck_practice_attempt_answer_length CHECK (
        jsonb_typeof(answer) <> 'string'
        OR (char_length(btrim(answer #>> '{}')) > 0 AND char_length(answer #>> '{}') <= 1000)
    )
);
CREATE INDEX idx_practice_attempt_student_question ON practice_attempt (student_id, question_id, created_at DESC);
CREATE INDEX idx_practice_attempt_progress ON practice_attempt (progress_id, round_no);
CREATE INDEX idx_practice_attempt_question ON practice_attempt (question_id);
CREATE INDEX idx_practice_attempt_time ON practice_attempt (created_at);
COMMENT ON TABLE  practice_attempt IS '刷题作答记录，只追加，每次作答一行；简答题 AI 评分失败时不写入';
COMMENT ON COLUMN practice_attempt.source IS 'PRACTICE 刷题练习、MISTAKE_REDO 错题本重做';
COMMENT ON COLUMN practice_attempt.progress_id IS '所属练习范围；错题本重做时为空';
COMMENT ON COLUMN practice_attempt.round_no IS '作答时练习范围的轮次；错题本重做时为空';
COMMENT ON COLUMN practice_attempt.answer IS '学员作答：判断题 true/false；单选 / 多选为选项 key 数组；简答题为字符串';
COMMENT ON COLUMN practice_attempt.is_correct IS '判定结果；简答题为"得分 >= 100 × 当时的简答题错题比例"';
COMMENT ON COLUMN practice_attempt.score IS '简答题 AI 得分（满分 100）；客观题为空';
COMMENT ON COLUMN practice_attempt.ai_comment IS '简答题 AI 点评；客观题为空';
COMMENT ON COLUMN practice_attempt.created_at IS '作答时间';


-- =============================================================================
-- M8 错题本
-- =============================================================================

CREATE TABLE mistake_record (
    id                      bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    student_id              bigint      NOT NULL,
    question_id             bigint      NOT NULL,
    status                  varchar(16) NOT NULL,
    wrong_count             integer     NOT NULL,
    last_wrong_attempt_id   bigint      NOT NULL,
    last_wrong_at           timestamptz NOT NULL,
    removed_at              timestamptz NULL,
    remove_reason           varchar(16) NULL,
    created_at              timestamptz NOT NULL DEFAULT now(),
    updated_at              timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uk_mistake_record UNIQUE (student_id, question_id),
    CONSTRAINT ck_mistake_record_status CHECK (status IN ('ACTIVE', 'REMOVED')),
    CONSTRAINT ck_mistake_record_wrong_count CHECK (wrong_count >= 1),
    CONSTRAINT ck_mistake_record_reason CHECK (remove_reason IS NULL OR remove_reason IN ('MASTERED', 'REDO_CORRECT')),
    CONSTRAINT ck_mistake_record_removed
        CHECK ((status = 'REMOVED') = (removed_at IS NOT NULL AND remove_reason IS NOT NULL))
);
CREATE INDEX idx_mistake_record_student ON mistake_record (student_id, status, last_wrong_at DESC);
CREATE INDEX idx_mistake_record_question ON mistake_record (question_id);
COMMENT ON TABLE  mistake_record IS '错题本；同一学员同一题一行，移出后保留（用于统计曾经错过的题），再次答错重新入本';
COMMENT ON COLUMN mistake_record.status IS 'ACTIVE 在错题本中、REMOVED 已移出';
COMMENT ON COLUMN mistake_record.wrong_count IS '累计答错次数';
COMMENT ON COLUMN mistake_record.last_wrong_attempt_id IS '最近一次答错的作答记录，用于展示"原作答"';
COMMENT ON COLUMN mistake_record.remove_reason IS 'MASTERED 手动点"已掌握"、REDO_CORRECT 错题本内重做答对';
COMMENT ON COLUMN mistake_record.created_at IS '首次答错（首次入本）时间';


-- =============================================================================
-- M9 AI 面试
-- =============================================================================

CREATE TABLE interview_session (
    id                      bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    student_id              bigint      NOT NULL,
    route_id                bigint      NOT NULL,
    difficulty              smallint    NOT NULL,
    status                  varchar(16) NOT NULL,
    question_count          smallint    NOT NULL,
    planned_question_count  smallint    NOT NULL,
    max_follow_up_rounds    smallint    NOT NULL,
    started_at              timestamptz NOT NULL,
    resume_deadline_at      timestamptz NOT NULL,
    ended_at                timestamptz NULL,
    created_at              timestamptz NOT NULL DEFAULT now(),
    updated_at              timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_interview_session_difficulty CHECK (difficulty IN (1, 2, 3)),
    CONSTRAINT ck_interview_session_status CHECK (status IN ('IN_PROGRESS', 'COMPLETED', 'TIMED_OUT')),
    CONSTRAINT ck_interview_session_count
        CHECK (question_count >= 1 AND question_count <= planned_question_count),
    CONSTRAINT ck_interview_session_follow_up CHECK (max_follow_up_rounds >= 0),
    CONSTRAINT ck_interview_session_ended CHECK ((status = 'IN_PROGRESS') = (ended_at IS NULL)),
    CONSTRAINT ck_interview_session_deadline CHECK (resume_deadline_at > started_at)
);
-- 同一学员同一时间最多一场进行中的面试（并发发起的数据库兜底）
CREATE UNIQUE INDEX uk_interview_session_in_progress
    ON interview_session (student_id) WHERE status = 'IN_PROGRESS';
CREATE INDEX idx_interview_session_student ON interview_session (student_id, started_at DESC);
CREATE INDEX idx_interview_session_deadline
    ON interview_session (resume_deadline_at) WHERE status = 'IN_PROGRESS';
CREATE INDEX idx_interview_session_route ON interview_session (route_id);
CREATE INDEX idx_interview_session_started ON interview_session (started_at);
COMMENT ON TABLE  interview_session IS '面试会话（一场面试）；每日次数以当日（北京时间）发起的会话数为准';
COMMENT ON COLUMN interview_session.status IS 'IN_PROGRESS 进行中、COMPLETED 已完成（答完或主动结束）、TIMED_OUT 已超时结束';
COMMENT ON COLUMN interview_session.question_count IS '实际抽到的主问题数，进度和报告按此显示';
COMMENT ON COLUMN interview_session.planned_question_count IS '发起时的"面试主问题数"参数值';
COMMENT ON COLUMN interview_session.max_follow_up_rounds IS '发起时的"AI 追问轮数上限"参数值，本场按此执行';
COMMENT ON COLUMN interview_session.started_at IS '发起时间（即计次时间）';
COMMENT ON COLUMN interview_session.resume_deadline_at IS '续答截止时间 = 发起时间 + 发起时的续答时限；定时扫描据此超时结束';
COMMENT ON COLUMN interview_session.ended_at IS '结束时间（答完、主动结束或超时结束）';

CREATE TABLE interview_session_question (
    id                  bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    session_id          bigint      NOT NULL,
    seq_no              smallint    NOT NULL,
    question_id         bigint      NOT NULL,
    subject_stage_id    bigint      NOT NULL,
    question_difficulty smallint    NOT NULL,
    stem                text        NOT NULL,
    reference_answer    text        NOT NULL,
    status              varchar(16) NOT NULL,
    follow_up_count     smallint    NOT NULL,
    score               smallint    NULL,
    ai_comment          text        NULL,
    scored_at           timestamptz NULL,
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uk_interview_session_question_seq UNIQUE (session_id, seq_no),
    CONSTRAINT uk_interview_session_question_q UNIQUE (session_id, question_id),
    CONSTRAINT ck_interview_session_question_seq CHECK (seq_no >= 1),
    CONSTRAINT ck_interview_session_question_difficulty CHECK (question_difficulty IN (1, 2, 3)),
    CONSTRAINT ck_interview_session_question_status
        CHECK (status IN ('PENDING', 'ASKING', 'ANSWERED', 'SCORED', 'UNANSWERED')),
    CONSTRAINT ck_interview_session_question_follow_up CHECK (follow_up_count >= 0),
    CONSTRAINT ck_interview_session_question_score CHECK (score IS NULL OR score BETWEEN 0 AND 100),
    CONSTRAINT ck_interview_session_question_scored
        CHECK ((status IN ('SCORED', 'UNANSWERED')) = (score IS NOT NULL AND scored_at IS NOT NULL)),
    CONSTRAINT ck_interview_session_question_unanswered CHECK (status <> 'UNANSWERED' OR score = 0)
);
CREATE INDEX idx_interview_session_question_question ON interview_session_question (question_id);
CREATE INDEX idx_interview_session_question_stage ON interview_session_question (subject_stage_id);
-- 定时扫描"问答结束待评分"的主问题并补评（数据库 D10）
CREATE INDEX idx_interview_session_question_answered
    ON interview_session_question (updated_at) WHERE status = 'ANSWERED';
COMMENT ON TABLE  interview_session_question IS '一场面试抽中的主问题及其得分；场内不重复';
COMMENT ON COLUMN interview_session_question.seq_no IS '主问题序号，从 1 开始';
COMMENT ON COLUMN interview_session_question.subject_stage_id IS '抽题时题目所属学科阶段（快照），用于逐题展示和推荐课程';
COMMENT ON COLUMN interview_session_question.question_difficulty IS '抽题时题目难度（快照）；与会话难度不同即为相邻难度补题';
COMMENT ON COLUMN interview_session_question.stem IS '抽题时的题干（快照）；报告逐题结果按此展示，运营事后改题不影响';
COMMENT ON COLUMN interview_session_question.reference_answer IS '抽题时的参考答案（快照）；与当时 AI 评分依据一致';
COMMENT ON COLUMN interview_session_question.status IS 'PENDING 待作答、ASKING 问答中、ANSWERED 问答结束待评分、SCORED 已评分、UNANSWERED 面试结束时未作答（记 0 分）';
COMMENT ON COLUMN interview_session_question.follow_up_count IS '实际追问轮数';
COMMENT ON COLUMN interview_session_question.score IS 'AI 评分 0–100，含追问表现';

CREATE TABLE interview_message (
    id                      bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    session_id              bigint      NOT NULL,
    session_question_id     bigint      NOT NULL,
    seq_no                  integer     NOT NULL,
    round_no                smallint    NOT NULL,
    role                    varchar(16) NOT NULL,
    message_type            varchar(16) NOT NULL,
    modality                varchar(16) NOT NULL DEFAULT 'TEXT',
    content                 text        NOT NULL,
    created_at              timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uk_interview_message_seq UNIQUE (session_id, seq_no),
    CONSTRAINT ck_interview_message_round CHECK (round_no >= 0),
    CONSTRAINT ck_interview_message_role CHECK (role IN ('AI', 'STUDENT')),
    CONSTRAINT ck_interview_message_type CHECK (message_type IN ('MAIN_QUESTION', 'FOLLOW_UP', 'ANSWER')),
    CONSTRAINT ck_interview_message_role_type
        CHECK ((role = 'AI') = (message_type IN ('MAIN_QUESTION', 'FOLLOW_UP'))),
    CONSTRAINT ck_interview_message_modality CHECK (modality IN ('TEXT')),
    CONSTRAINT ck_interview_message_answer_length
        CHECK (role <> 'STUDENT' OR (char_length(btrim(content)) > 0 AND char_length(content) <= 1000))
);
CREATE INDEX idx_interview_message_question ON interview_message (session_question_id, seq_no);
COMMENT ON TABLE  interview_message IS '面试问答消息，只追加；会话与消息分离，为语音面试预留（新增模态时补充音频字段）';
COMMENT ON COLUMN interview_message.seq_no IS '会话内消息顺序，从 1 开始';
COMMENT ON COLUMN interview_message.round_no IS '0 为主问题轮，1..n 为第 n 轮追问';
COMMENT ON COLUMN interview_message.role IS 'AI 面试官、STUDENT 学员';
COMMENT ON COLUMN interview_message.message_type IS 'MAIN_QUESTION 主问题、FOLLOW_UP 追问、ANSWER 学员回答';
COMMENT ON COLUMN interview_message.modality IS '消息模态；本期只有 TEXT';
COMMENT ON COLUMN interview_message.content IS '文本内容；学员回答 1–1000 字且不能为空';

CREATE TABLE interview_report (
    id                  bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    session_id          bigint       NOT NULL,
    status              varchar(16)  NOT NULL,
    total_score         smallint     NULL,
    grade               varchar(16)  NULL,
    weak_points         jsonb        NULL,
    learning_suggestion text         NULL,
    low_score_threshold smallint     NULL,
    attempt_count       integer      NOT NULL,
    last_error          varchar(500) NULL,
    generated_at        timestamptz  NULL,
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uk_interview_report_session UNIQUE (session_id),
    CONSTRAINT ck_interview_report_status CHECK (status IN ('GENERATING', 'GENERATED', 'FAILED')),
    CONSTRAINT ck_interview_report_score CHECK (total_score IS NULL OR total_score BETWEEN 0 AND 100),
    CONSTRAINT ck_interview_report_grade
        CHECK (grade IS NULL OR grade IN ('EXCELLENT', 'GOOD', 'PASS', 'NEEDS_IMPROVEMENT')),
    CONSTRAINT ck_interview_report_weak_points CHECK (weak_points IS NULL OR jsonb_typeof(weak_points) = 'array'),
    CONSTRAINT ck_interview_report_threshold
        CHECK (low_score_threshold IS NULL OR low_score_threshold BETWEEN 0 AND 100),
    CONSTRAINT ck_interview_report_attempt CHECK (attempt_count >= 0),
    CONSTRAINT ck_interview_report_generated CHECK (
        status <> 'GENERATED'
        OR (total_score IS NOT NULL AND grade IS NOT NULL AND weak_points IS NOT NULL
            AND learning_suggestion IS NOT NULL AND low_score_threshold IS NOT NULL
            AND generated_at IS NOT NULL)
    )
);
CREATE INDEX idx_interview_report_generating
    ON interview_report (updated_at) WHERE status = 'GENERATING';
COMMENT ON TABLE  interview_report IS '面试报告；面试结束时创建（生成中），由异步任务生成；以本表状态为准保证消费幂等';
COMMENT ON COLUMN interview_report.status IS 'GENERATING 生成中、GENERATED 已生成、FAILED 生成失败（可重新生成）';
COMMENT ON COLUMN interview_report.total_score IS '总分 = 各主问题得分平均值四舍五入，未作答记 0 分';
COMMENT ON COLUMN interview_report.grade IS 'EXCELLENT 优秀 >=85、GOOD 良好 70–84、PASS 合格 60–69、NEEDS_IMPROVEMENT 待提升 <60';
COMMENT ON COLUMN interview_report.weak_points IS '薄弱点，字符串数组';
COMMENT ON COLUMN interview_report.low_score_threshold IS '生成报告时的"得分较低"阈值快照 = 100 × 简答题错题比例；题目得分低于此值即为低分题，推荐课程据此生成';
COMMENT ON COLUMN interview_report.attempt_count IS '已尝试生成的次数（含自动重试和手动重新生成）';
COMMENT ON COLUMN interview_report.last_error IS '最近一次生成失败的原因（内部排查用，不展示给学员）';

CREATE TABLE interview_report_course (
    id                  bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    report_id           bigint      NOT NULL,
    course_id           bigint      NOT NULL,
    subject_stage_id    bigint      NOT NULL,
    sort_order          integer     NOT NULL,
    created_at          timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uk_interview_report_course UNIQUE (report_id, course_id)
);
CREATE INDEX idx_interview_report_course_course ON interview_report_course (course_id);
COMMENT ON TABLE  interview_report_course IS '报告推荐课程（生成时快照）：低分题所属学科阶段在本路线中对应的课程';
COMMENT ON COLUMN interview_report_course.subject_stage_id IS '推荐依据的学科阶段';


-- =============================================================================
-- S1 AI 能力：调用记录
-- =============================================================================

CREATE TABLE ai_call_log (
    id                      bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    purpose                 varchar(32) NOT NULL,
    scene                   varchar(32) NOT NULL,
    student_id              bigint      NOT NULL,
    interview_session_id    bigint      NULL,
    practice_question_id    bigint      NULL,
    model                   varchar(64) NOT NULL,
    success                 boolean     NOT NULL,
    error_type              varchar(32) NULL,
    prompt_tokens           integer     NOT NULL,
    completion_tokens       integer     NOT NULL,
    total_tokens            integer     NOT NULL,
    latency_ms              integer     NOT NULL,
    created_at              timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_ai_call_log_purpose CHECK (purpose IN ('SHORT_ANSWER_SCORING', 'INTERVIEW')),
    CONSTRAINT ck_ai_call_log_scene CHECK (
        (purpose = 'SHORT_ANSWER_SCORING' AND scene = 'SHORT_ANSWER_SCORE' AND practice_question_id IS NOT NULL)
        OR (purpose = 'INTERVIEW'
            AND scene IN ('INTERVIEW_ASK', 'INTERVIEW_FOLLOW_UP', 'INTERVIEW_SCORE', 'INTERVIEW_REPORT')
            AND interview_session_id IS NOT NULL)
    ),
    CONSTRAINT ck_ai_call_log_error CHECK (success OR error_type IS NOT NULL),
    CONSTRAINT ck_ai_call_log_tokens
        CHECK (prompt_tokens >= 0 AND completion_tokens >= 0 AND total_tokens >= 0 AND latency_ms >= 0)
);
CREATE INDEX idx_ai_call_log_time ON ai_call_log (created_at);
CREATE INDEX idx_ai_call_log_session ON ai_call_log (interview_session_id);
COMMENT ON TABLE  ai_call_log IS 'AI 调用记录，只追加；每次调用一行，失败也记录（次数照算，消耗按实际产生计）';
COMMENT ON COLUMN ai_call_log.purpose IS '看板统计用途：SHORT_ANSWER_SCORING 简答题评分、INTERVIEW 面试';
COMMENT ON COLUMN ai_call_log.scene IS '细分场景：SHORT_ANSWER_SCORE、INTERVIEW_ASK 提问、INTERVIEW_FOLLOW_UP 追问、INTERVIEW_SCORE 逐题评分、INTERVIEW_REPORT 报告';
COMMENT ON COLUMN ai_call_log.error_type IS '失败类型，如 TIMEOUT、HTTP_ERROR、INVALID_OUTPUT；成功时为空';
COMMENT ON COLUMN ai_call_log.prompt_tokens IS '输入 tokens；服务商未返回用量时记 0';
COMMENT ON COLUMN ai_call_log.total_tokens IS '总消耗 tokens，看板"消耗"按此统计';


-- =============================================================================
-- M11 操作日志
-- =============================================================================

CREATE TABLE sys_operation_log (
    id              bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    operator_id     bigint       NULL,
    operator_name   varchar(64)  NOT NULL,
    module          varchar(32)  NOT NULL,
    operation_type  varchar(32)  NOT NULL,
    target_type     varchar(32)  NULL,
    target_id       bigint       NULL,
    target_desc     varchar(500) NULL,
    result          varchar(16)  NOT NULL,
    result_message  varchar(500) NULL,
    detail          jsonb        NULL,
    client_ip       inet         NULL,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT ck_sys_operation_log_type CHECK (operation_type IN
        ('LOGIN', 'CREATE', 'UPDATE', 'DELETE', 'ENABLE', 'DISABLE', 'IMPORT', 'RESET_PASSWORD')),
    CONSTRAINT ck_sys_operation_log_result CHECK (result IN ('SUCCESS', 'FAILURE'))
);
CREATE INDEX idx_sys_operation_log_time ON sys_operation_log (created_at DESC);
CREATE INDEX idx_sys_operation_log_operator ON sys_operation_log (operator_id, created_at DESC);
CREATE INDEX idx_sys_operation_log_module ON sys_operation_log (module, created_at DESC);
-- 按操作对象查最近修改人（如题目详情"最近修改：王敏 2026-12-03 14:20"）
CREATE INDEX idx_sys_operation_log_target ON sys_operation_log (target_type, target_id, created_at DESC);
COMMENT ON TABLE  sys_operation_log IS '后台操作日志，只追加；触发器禁止修改和删除';
COMMENT ON COLUMN sys_operation_log.operator_id IS '操作人（系统用户）；登录失败且账号不存在时为空';
COMMENT ON COLUMN sys_operation_log.operator_name IS '操作人姓名快照；登录失败时为尝试登录的账号';
COMMENT ON COLUMN sys_operation_log.module IS '操作模块，取值与权限点的 menu_code 一致';
COMMENT ON COLUMN sys_operation_log.operation_type IS 'LOGIN 登录、CREATE 新增、UPDATE 编辑（含排序、权限变更、参数修改）、DELETE 删除、ENABLE 启用、DISABLE 停用 / 禁用、IMPORT 导入、RESET_PASSWORD 重置密码';
COMMENT ON COLUMN sys_operation_log.target_desc IS '操作对象的可读描述，如"刘洋（角色改为：内容运营、题库编辑）"';
COMMENT ON COLUMN sys_operation_log.result_message IS '结果说明：失败原因或附加说明，如"被 3 条学习路线引用"';
COMMENT ON COLUMN sys_operation_log.detail IS '结构化明细，如导入的失败行及原因、参数修改前后值';

CREATE FUNCTION fn_sys_operation_log_readonly() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'sys_operation_log is append-only: % is not allowed', TG_OP;
END;
$$;

CREATE TRIGGER trg_sys_operation_log_readonly
    BEFORE UPDATE OR DELETE ON sys_operation_log
    FOR EACH ROW EXECUTE FUNCTION fn_sys_operation_log_readonly();

CREATE TRIGGER trg_sys_operation_log_no_truncate
    BEFORE TRUNCATE ON sys_operation_log
    FOR EACH STATEMENT EXECUTE FUNCTION fn_sys_operation_log_readonly();


-- =============================================================================
-- M12 系统参数
-- =============================================================================

CREATE TABLE sys_param (
    id              bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    param_key       varchar(64)  NOT NULL,
    param_name      varchar(32)  NOT NULL,
    param_value     integer      NOT NULL,
    unit            varchar(16)  NOT NULL,
    min_value       integer      NOT NULL,
    max_value       integer      NOT NULL,
    description     varchar(200) NOT NULL,
    sort_order      integer      NOT NULL,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    updated_at      timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uk_sys_param_key UNIQUE (param_key),
    CONSTRAINT ck_sys_param_range CHECK (min_value <= param_value AND param_value <= max_value)
);
COMMENT ON TABLE  sys_param IS '系统参数（需求第 6 章）；后台只能修改取值，不能增删；修改记入操作日志';
COMMENT ON COLUMN sys_param.param_value IS '参数值（当前参数均为整数）';
COMMENT ON COLUMN sys_param.min_value IS '允许的最小值，后台修改时校验';
COMMENT ON COLUMN sys_param.max_value IS '允许的最大值，后台修改时校验';

INSERT INTO sys_param (param_key, param_name, param_value, unit, min_value, max_value, description, sort_order) VALUES
    ('interview.main_question_count',   '面试主问题数',     5,  '道',     1, 10,  '每场模拟面试从抽题范围里抽取的主问题数量', 1),
    ('interview.max_follow_up_rounds',  'AI 追问轮数上限',  2,  '轮',     1, 2,   '每道主问题最多追问几轮，AI 可以少问但不会超过', 2),
    ('interview.daily_limit',           '每日面试次数上限', 3,  '次/天',  1, 20,  '每名学员每天最多开始几场，点"开始"即扣除 1 次', 3),
    ('interview.resume_timeout_hours',  '面试续答时限',     24, '小时',   1, 72,  '中途离开后可回来续答的时间，超时按已答题目生成报告', 4),
    ('practice.short_answer_wrong_ratio', '简答题错题比例', 60, '%',      1, 100, '简答题 AI 评分低于满分的这个比例时记为答错并进入错题本；也是面试报告"得分较低"的阈值', 5);


-- =============================================================================
-- 初始化数据：权限点与预置角色（API 设计 2.4）
-- 超级管理员拥有全部权限，由程序按 code = SUPER_ADMIN 识别，不关联权限点。
-- =============================================================================

INSERT INTO sys_permission (code, menu_code, menu_name, action, sort_order)
SELECT m.menu_code || ':' || lower(a.action), m.menu_code, m.menu_name, a.action, m.menu_sort * 10 + a.action_sort
FROM (VALUES
        ('dashboard',          '数据看板', 1,  ARRAY['VIEW']),
        ('subject',            '学科管理', 2,  ARRAY['VIEW', 'CREATE', 'UPDATE', 'DELETE', 'TOGGLE']),
        ('course',             '课程库',   3,  ARRAY['VIEW', 'CREATE', 'UPDATE', 'DELETE', 'TOGGLE']),
        ('practice_question',  '刷题题库', 4,  ARRAY['VIEW', 'CREATE', 'UPDATE', 'DELETE', 'TOGGLE', 'IMPORT']),
        ('interview_question', '面试题库', 5,  ARRAY['VIEW', 'CREATE', 'UPDATE', 'DELETE', 'TOGGLE', 'IMPORT']),
        ('route',              '学习路线', 6,  ARRAY['VIEW', 'CREATE', 'UPDATE', 'DELETE', 'TOGGLE']),
        ('student',            '学员管理', 7,  ARRAY['VIEW', 'TOGGLE']),
        ('sys_user',           '系统用户', 8,  ARRAY['VIEW', 'CREATE', 'UPDATE', 'DELETE', 'TOGGLE']),
        ('role',               '角色管理', 9,  ARRAY['VIEW', 'CREATE', 'UPDATE', 'DELETE']),
        ('operation_log',      '操作日志', 10, ARRAY['VIEW']),
        ('sys_param',          '参数配置', 11, ARRAY['VIEW', 'UPDATE'])
     ) AS m(menu_code, menu_name, menu_sort, actions)
CROSS JOIN LATERAL unnest(m.actions) AS u(action)
JOIN (VALUES ('VIEW', 1), ('CREATE', 2), ('UPDATE', 3), ('DELETE', 4), ('TOGGLE', 5), ('IMPORT', 6))
     AS a(action, action_sort) ON a.action = u.action
ORDER BY m.menu_sort, a.action_sort;

INSERT INTO sys_role (code, name, description, is_preset) VALUES
    ('SUPER_ADMIN',      '超级管理员', '全部权限，不可删除',                 true),
    ('CONTENT_OPERATOR', '内容运营',   '学科、课程库、学习路线',             true),
    ('QUESTION_EDITOR',  '题库编辑',   '刷题题库、面试题库',                 true),
    ('STUDENT_OPERATOR', '学员运营',   '学员管理、数据看板',                 true);

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM sys_role r
JOIN sys_permission p ON
       (r.code = 'CONTENT_OPERATOR' AND p.menu_code IN ('subject', 'course', 'route'))
    OR (r.code = 'QUESTION_EDITOR'  AND p.menu_code IN ('practice_question', 'interview_question'))
    OR (r.code = 'STUDENT_OPERATOR' AND (p.menu_code = 'student' OR p.code = 'dashboard:view'));
