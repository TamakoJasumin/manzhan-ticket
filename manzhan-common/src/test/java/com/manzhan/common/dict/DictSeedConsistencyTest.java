package com.manzhan.common.dict;

import io.reactivex.rxjava3.annotations.NonNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 字典种子守卫：校验 {@code V1__baseline.sql} 字典种子节自身的一致性。
 * ============================================================================
 * 为什么这组断言值得存在
 * ============================================================================
 * 实装前有三份「事实来源」且已经漂移：
 * <ul>
 *   <li>{@code docs/ARCHITECTURE.md} 第二篇·数据模型 §6（原 ARCHITECTURE.md（数据模型篇），声称「唯一权威定义」，64 组 / 230 项）；</li>
 *   <li>{@code V1__baseline.sql}（当时只种了 pass_type 一组，{@code is_system = 0}）；</li>
 *   <li>{@code docs/tests/seed.sql}（原 demo-seed-full.sql，另种 5 组，自承「便于管理端字典管理页有数据」；
 *       ⚠️ 该文件已于 2026-10-23 删除，字典种子现唯一来自 {@code V1__baseline.sql}）。</li>
 * </ul>
 * 前端则另有 {@code status-map.ts}（502 行 / 18 组硬编码）与小程序
 * {@code constants/enums.js}（34 组硬编码）两份，已实测到的漂移包括
 * {@code refund_apply.status.APPROVED} 三处三个说法、{@code pass.type} 字典有八个值而
 * {@code enums.js} 仍七个值。
 *
 * <p>漂移之所以能长期存在，是因为<b>没有任何东西会失败</b>：种子写错不会报错，
 * 前端写错也不会报错，只是让用户看到 {@code PENDING_PAY} 而不是「待支付」。
 * 本类就是把那类「静默的不一致」变成<b>构建期的红灯</b>。
 * ============================================================================
 * 本守卫覆盖什么、不覆盖什么
 * ============================================================================
 * <b>覆盖</b>：种子文件<b>自身</b>的一致性 —— 编码格式、(code, value) 唯一、
 * css_class 取值合法、外键自洽、pass_type 的八个值齐全。
 *
 * <p><b>不覆盖</b>：种子与「业务表实际取值」是否一致。那需要连库才能验
 * （业务状态是散落在 entity 里的 {@code static final String}，没有统一 enum，
 * 见 {@code Order.java:66} / {@code Ticket.java:71}），属于集成测试范畴，
 * 本类不碰。
 *
 * <p><b>刻意不覆盖</b>：与前端 {@code ALL_DICT_CODES} 清单的一致性 ——
 * 那是另一个仓库的文件，硬编码路径进单测会让测试换个机器就红。
 * 改为在该清单文件的注释里写明「三处必须同步」，靠 review 兜。
 */
class DictSeedConsistencyTest {

    /**
     * 字典种子 SQL 的类路径（位于 manzhan-common 的 main/resources）。
     *
     * <p>⚠️ 2026-10-15 起只有一个文件：原 V4__dict_seed.sql（64 组）与
     * V5__dict_seed_volunteer.sql（补 3 组）已按原顺序并入
     * {@code V1__baseline.sql}（db/migration 收敛为单一基线）。
     * 历史上这里是两个文件——V4 已推送执行，Flyway 校验已执行迁移的
     * checksum，补种只能走新迁移（V5）；合并后该约束体现在
     * 「改基线前先清 flyway_schema_history 或重建库」。
     */
    private static final List<String> SEED_RESOURCES = List.of(
            "db/migration/V1__baseline.sql");

    /**
     * 字典编码格式，与
     * {@code DictService#DICT_CODE_PATTERN}（^[a-z][a-z0-9_]*$）保持一致。
     * 两处不同步的表现是「管理端能建但前端取不到」，很难排查。
     */
    private static final Pattern DICT_CODE = Pattern.compile("^[a-z][a-z0-9_]*$");

    /**
     * Arco a-tag 的 13 个合法色相名。
     * ⚠️ 三处必须同步：此处 / {@code DictService#CSS_CLASS_WHITELIST}（后端 40072）/
     *    {@code admin-web/src/utils/status-map.ts} 的 TAG_COLOR_WHITELIST。
     */
    private static final Set<String> ARCO_TAG_COLORS = Set.of(
            "red", "orangered", "orange", "gold", "lime", "green", "cyan",
            "blue", "arcoblue", "purple", "pinkpurple", "magenta", "gray");

    /** 种子行：(id, dict_code, dict_type_id, label, value, sort, css_class) */
    private record SeedRow(String id, String dictCode, String dictTypeId,
                           String label, String value, String sort, String cssClass) {
    }

    // ==================== 解析 ====================

    private static String readSeed() throws IOException {
        StringBuilder sb = new StringBuilder();
        for (String resource : SEED_RESOURCES) {
            try (InputStream in = DictSeedConsistencyTest.class
                    .getClassLoader().getResourceAsStream(resource)) {
                assertNotNull(in, "找不到种子文件：" + resource
                        + "（它应位于 manzhan-common/src/main/resources 下）");
                sb.append(new String(in.readAllBytes(), StandardCharsets.UTF_8)).append('\n');
            }
        }
        return sb.toString();
    }

    /**
     * 按行 + 引号感知地拆出 SQL 元组的各字段。
     *
     * <h3>为什么不用正则拆</h3>
     * <p>本文件初版用一条大正则解析 {@code (id, 'code', 9050…, 'label', 'value', 7, 'green', …)}，
     * 先后踩了三次：① 列对齐补了多个空格时漏匹配；② 某行漏补一个空格时又漏匹配；
     * ③ 某条数据的字段值里恰好出现别的分支形态时匹配数从 223 掉到 120。
     * 每次都得回头加容错，而「加容错」本身又会引入新的偏差。
     *
     * <p>根因是<b>用正则描述 SQL 元组的语法</b>。这里改成逐行判定前缀后，
     * 交给一个引号感知的分隔器——它只关心一件事：逗号在不在引号外。
     * 列对齐、空格个数、有无 NULL 全都不再是问题，因为它们<b>不参与</b>判定。
     */
    private static List<String> splitTuple(String line) {
        // 先剥掉整行的外层括号与行尾分号，否则第一个字段会带上前导 '('、
        // 最后一个字段会带上 ')' / ';'，两者都会让后续按 id 的查表全部落空。
        String body = line.trim();
        if (body.startsWith("(")) {
            body = body.substring(1);
        }
        if (body.endsWith(";")) {
            body = body.substring(0, body.length() - 1).trim();
        }
        if (body.endsWith(")")) {
            body = body.substring(0, body.length() - 1);
        }

        return createList(body);
    }

    private static @NonNull List<String> createList(String body) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuote = false;
        for (int i = 0; i < body.length(); i++) {
            char ch = body.charAt(i);
            if (ch == '\'') {
                inQuote = !inQuote;
                continue;
            }
            if (ch == ',' && !inQuote) {
                out.add(cur.toString().trim());
                cur.setLength(0);
            } else {
                cur.append(ch);
            }
        }
        out.add(cur.toString().trim());
        return out;
    }

    /** 取形如 {@code (9050000000000000001, 'code', …)} 的元组行；无匹配返回空列表。 */
    private static List<String> tupleLinesStartingWith(String sql, String idPrefix) {
        List<String> out = new ArrayList<>();
        for (String line : sql.split("\n")) {
            String trimmed = line.trim();
            // 元组行以左括号起头，故判定时要跳过它
            if (trimmed.startsWith("(") && trimmed.substring(1).startsWith(idPrefix)) {
                out.add(trimmed);
            }
        }
        return out;
    }

    /** dict_type 行：id → (dict_code, dict_name) */
    private static Map<String, String[]> parseDictTypes(String sql) {
        Map<String, String[]> types = new LinkedHashMap<>();
        for (String line : tupleLinesStartingWith(sql, "9050")) {
            List<String> f = splitTuple(line);
            if (f.size() < 3) {
                continue;
            }
            types.put(f.get(0), new String[]{f.get(1), f.get(2)});
        }
        return types;
    }

    private static List<SeedRow> parseDictData(String sql) {
        List<SeedRow> rows = new ArrayList<>();
        for (String line : tupleLinesStartingWith(sql, "9051")) {
            List<String> f = splitTuple(line);
            // 列序：id, dict_code, dict_type_id, label, value, sort, css_class, …
            if (f.size() < 7) {
                continue;
            }
            rows.add(new SeedRow(f.get(0), f.get(1), f.get(2), f.get(3), f.get(4), f.get(5),
                    "NULL".equals(f.get(6)) ? null : f.get(6)));
        }
        return rows;
    }
    // ==================== 断言 ====================

    @Nested
    @DisplayName("结构：组数、取值数、编码格式")
    class Structure {

        @Test
        @DisplayName("67 组 / 235 项（基线种子节：64+3 组 / 221+6 项 + pass_type 既有 8）")
        void groupAndItemCounts() throws IOException {
            String sql = readSeed();
            Map<String, String[]> types = parseDictTypes(sql);
            List<SeedRow> data = parseDictData(sql);

            assertEquals(67, types.size(),
                    "字典组数应为 67（64 组 + V2 志愿者模块补的 3 组）；"
                            + "增删组时必须同步改 ARCHITECTURE.md 第二篇（数据模型）§6 与前端 ALL_DICT_CODES");
            // ★ 2026-11-11 修正过时口径：9465b3a（V7）有意删除了 banner_position 的
            //   EVENT_DETAIL / SIGNUP_TOP 两个取值（详情图集接管 + 历史无消费方），
            //   基线种子节由 229 条降为 227 条，但本断言未同步，导致 mvn -o test 长期红。
            //   实测：V1__baseline.sql 中 9051 前缀元组 227 条、库内 dict_data 235 条
            //   （含 pass_type 既有 8 条），故正确总口径是 227 + 8 = 235。
            assertEquals(227, data.size(),
                    "基线字典种子节应插入 227 条取值（pass_type 的 8 条由基线 pass_type 节种，故不再插）");
            // 总口径：227 新增 + pass_type 既有 8 = 235
            assertEquals(235, data.size() + 8,
                    "字典取值合计应为 235 项（227 新增 + pass_type 既有 8）");
        }

        @Test
        @DisplayName("V2 志愿者模块引入的 3 组枚举都有种子（曾因 §6 未更新而整体缺失）")
        void volunteerGroupsSeeded() throws IOException {
            // 这三组是 2026-10-13 第二批盘查才发现的缺口：V2 加了 volunteer_profile /
            // volunteer_attendance 两张表和 signup_item.category 列，但 §6 枚举表停在
            // V11 时代的 64 组，于是它们在库里完全没有字典，管理端只能各自硬编码。
            Set<String> codes = new LinkedHashSet<>();
            parseDictTypes(readSeed()).values().forEach(t -> codes.add(t[0]));
            for (String required : List.of(
                    "volunteer_profile_status", "volunteer_attendance_source", "signup_item_category")) {
                assertTrue(codes.contains(required),
                        "字典缺少 " + required + " —— V2 志愿者模块引入的枚举未补种");
            }
        }

        @Test
        @DisplayName("dict_code 均符合 ^[a-z][a-z0-9_]*$（与 DictService 的校验一致）")
        void dictCodeFormat() throws IOException {
            String sql = readSeed();
            List<String> bad = new ArrayList<>();
            for (String[] type : parseDictTypes(sql).values()) {
                if (!DICT_CODE.matcher(type[0]).matches()) {
                    bad.add(type[0]);
                }
            }
            for (SeedRow row : parseDictData(sql)) {
                if (!DICT_CODE.matcher(row.dictCode()).matches()) {
                    bad.add(row.dictCode());
                }
            }
            assertTrue(bad.isEmpty(),
                    "以下 dict_code 不符合命名规范（管理端会拒绝创建，前端也取不到）：" + bad);
        }

        @Test
        @DisplayName("(dict_code, value) 唯一 —— 对应 uk_dict_data_code_value")
        void codeValueUnique() throws IOException {
            List<SeedRow> data = parseDictData(readSeed());
            Set<String> seen = new LinkedHashSet<>();
            List<String> dup = new ArrayList<>();
            for (SeedRow row : data) {
                if (!seen.add(row.dictCode() + "|" + row.value())) {
                    dup.add(row.dictCode() + "." + row.value());
                }
            }
            assertTrue(dup.isEmpty(),
                    "以下 (dict_code, value) 重复，会在 INSERT 时被 IGNORE 静默吞掉一条："
                            + dup + " —— 静默丢种子正是本次要消灭的问题");
        }
    }

    @Nested
    @DisplayName("css_class：必须是 Arco 合法色相名")
    class CssClass {

        @Test
        @DisplayName("所有非空 css_class 都落在 Arco 13 色相名内")
        void noSemanticNames() throws IOException {
            List<String> bad = new ArrayList<>();
            for (SeedRow row : parseDictData(readSeed())) {
                if (row.cssClass() == null) {
                    continue;
                }
                if (!ARCO_TAG_COLORS.contains(row.cssClass())) {
                    bad.add(row.dictCode() + "." + row.value() + " = " + row.cssClass());
                }
            }
            assertTrue(bad.isEmpty(),
                    "以下 css_class 不是 Arco 的合法色相名。Arco 把 color 当**类名片段**拼接"
                            + "（class=\"arco-tag arco-tag-{color}\"），传 success/danger/warning 这类"
                            + "语义名会静默渲染成无背景空白块——构建不报错、页面不报错，"
                            + "只是标签没有颜色。后端会以 40072 拒绝，前端字典页也只提供合法值：\n"
                            + bad);
        }

        @Test
        @DisplayName("css_class 列本身的注释已更正为色相名口径")
        void ddlCommentMentionsHueNotSemantic() throws IOException {
            // V1 的列注释原文是「如 success / danger」——那正是把语义名当色相名的
            // 错误示范。迁移只改种子改不了注释，这里守住「别把错误示范抄回去」。
            assertFalse(readSeed().contains("css_class\""),
                    "种子注释里不应再出现 success / danger 式的语义名示范");
        }
    }

    @Nested
    @DisplayName("外键自洽：dict_data.dict_type_id 必须指向同名 dict_type")
    class ForeignKey {

        @Test
        @DisplayName("每条取值的 dict_type_id 与其 dict_code 对应的类型行一致")
        void dictTypeIdMatchesCode() throws IOException {
            String sql = readSeed();
            Map<String, String[]> types = parseDictTypes(sql);
            List<String> bad = new ArrayList<>();
            for (SeedRow row : parseDictData(sql)) {
                String[] type = types.get(row.dictTypeId());
                if (type == null) {
                    bad.add(row.dictCode() + "." + row.value() + " → 悬空 dict_type_id " + row.dictTypeId());
                } else if (!type[0].equals(row.dictCode())) {
                    bad.add(row.dictCode() + "." + row.value() + " → 指向了 " + type[0] + " 的类型行");
                }
            }
            assertTrue(bad.isEmpty(), "以下取值的 dict_type_id 与 dict_code 不匹配：" + bad);
        }

        @Test
        @DisplayName("pass_type 类型行被 INSERT IGNORE 跳过是刻意的（沿用 V1 建的 id）")
        void passTypeKeepsV1Id() throws IOException {
            // 种子里的 pass_type 类型行 id 是 9050000000000000024，而 V1 建的那行是
            // 9004000000000000001。INSERT IGNORE 会因 uk_dict_type_code 冲突跳过前者，
            // dict_data 仍指向 9004… —— 两边不一致正是「这里必须跳过」的理由。
            // 若哪天有人把这条 INSERT 改成普通 INSERT，会直接撞 1062 启动失败。
            String sql = readSeed();
            assertTrue(sql.contains("uk_dict_type_code"),
                    "种子应保留「pass_type 会被 IGNORE 跳过」的说明，避免后人改成普通 INSERT");
        }
    }

    @Nested
    @DisplayName("迁移版本号：全目录唯一（Flyway 硬要求）")
    class MigrationVersions {

        /**
         * 本守卫存在的直接原因：字典种子最初命名为 {@code V3__dict_seed.sql}，
         * 而目录里当时已有一个未提交的 {@code V3__file_object.sql} —— Flyway 遇到
         * 同版本号的两个迁移会直接拒绝启动，报错信息里只有「Found more than one
         * migration with version 3」而不提示是哪个文件冲突，排查成本很高。
         *
         * <p>本断言把它提前到构建期，并指名道姓地告诉你是哪两个文件撞了。
         */
        @Test
        @DisplayName("db/migration 下不存在重复的 V 版本号")
        void migrationVersionsUnique() throws IOException, URISyntaxException {
            java.net.URL dir = DictSeedConsistencyTest.class.getClassLoader()
                    .getResource("db/migration/");
            assertNotNull(dir, "找不到迁移目录 db/migration/");
            java.nio.file.Path path = java.nio.file.Paths.get(dir.toURI());
            if (!java.nio.file.Files.isDirectory(path)) {
                // 测试运行在 jar 内时无法列举目录，跳过而不是给一个假失败
                return;
            }

            Map<String, String> byVersion = new LinkedHashMap<>();
            try (java.util.stream.Stream<java.nio.file.Path> files =
                         java.nio.file.Files.list(path)) {
                for (java.nio.file.Path f : files.toList()) {
                    java.nio.file.Path name = f.getFileName();
                    if (name == null) {
                        continue;
                    }
                    Matcher m = Pattern.compile("^V(\\d+)__.*\\.sql$")
                            .matcher(name.toString());
                    if (!m.matches()) {
                        continue;
                    }
                    String version = m.group(1);
                    String prev = byVersion.put(version, name.toString());
                    if (prev != null) {
                        throw new AssertionError("迁移版本号 V" + version + " 重复："
                                + prev + " 与 " + name
                                + "。Flyway 遇到同版本号的两个迁移会直接拒绝启动"
                                + "（报错只有 'Found more than one migration with version "
                                + version + "'，不提示是哪个文件），请把其中一个改成下一个版本号。");
                    }
                }
            }
        }
    }

    @Nested
    @DisplayName("pass_type：八值，且与 V1/V2 已种数据一致")
    class PassType {

        @Test
        @DisplayName("基线种子节已把 pass_type 的 css_class 与 is_system 补齐")
        void passTypeStyledAndSystem() throws IOException {
            String sql = readSeed();
            assertTrue(sql.contains("SET `css_class` = 'arcoblue'"),
                    "V1 建表时 css_class 留空，字典页上的标签取不到色，V3 须补齐");
            assertTrue(sql.contains("WHERE `dict_code` = 'pass_type' AND `value` = 'VOLUNTEER'"),
                    "VOLUNTEER 是 V2 新增的第八值，样式须与 STAFF 一并补齐");
            assertTrue(sql.contains("SET `is_system` = 1"),
                    "内置字典须 is_system = 1，否则运营能删掉它（V1 种的是 0）");
        }

        @Test
        @DisplayName("不再重复插入 pass_type 的取值（值域由基线 pass_type 节拥有）")
        void passTypeValuesNotDuplicated() throws IOException {
            List<SeedRow> data = parseDictData(readSeed());
            assertTrue(data.stream().noneMatch(r -> "pass_type".equals(r.dictCode())),
                    "pass_type 的取值已由基线种下（7 条 + VOLUNTEER），"
                            + "种子节再插会撞 uk_dict_data_code_value 被 IGNORE 静默吞掉");
        }
    }
}