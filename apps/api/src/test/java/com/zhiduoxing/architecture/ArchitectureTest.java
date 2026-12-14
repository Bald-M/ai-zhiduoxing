package com.zhiduoxing.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import com.zhiduoxing.modules.auditlog.aop.AuditLog;
import com.zhiduoxing.security.RequirePermission;
import java.util.Arrays;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 模块依赖方向（架构 4.3）与后台接口的权限点、操作日志声明（API 设计 2.4、2.10）。 */
@AnalyzeClasses(packages = "com.zhiduoxing", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    private static final String ADMIN_PATH = "/api/admin";

    /** 只需登录、不校验权限点的后台接口：登录、退出、当前用户（ADM-01–03）和下拉选项（API 设计 2.4 第 4 条）。 */
    private static final List<String> ADMIN_PATHS_WITHOUT_PERMISSION =
            List.of("/api/admin/auth", "/api/admin/options");

    /** 横切层、基础设施和支撑层不感知具体业务，不得反向依赖业务模块（架构 3.3）。 */
    @ArchTest
    static final ArchRule foundationLayersDoNotDependOnModules =
            noClasses()
                    .that()
                    .resideInAnyPackage(
                            "com.zhiduoxing.common..",
                            "com.zhiduoxing.security..",
                            "com.zhiduoxing.infra..",
                            "com.zhiduoxing.support..")
                    .should()
                    .dependOnClassesThat()
                    .resideInAPackage("com.zhiduoxing.modules..");

    /** 每个后台接口都声明所需的权限点，避免新接口漏标后只要登录就能访问。 */
    @ArchTest
    static final ArchRule adminEndpointsDeclarePermission =
            methods()
                    .that(adminEndpoints())
                    .and(notUnder(ADMIN_PATHS_WITHOUT_PERMISSION))
                    .should()
                    .beAnnotatedWith(RequirePermission.class)
                    .allowEmptyShould(true);

    /** 后台写接口都记录操作日志；登录由登录服务直接写日志，退出登录不记（API 设计 3.2 ADM-01、ADM-02）。 */
    @ArchTest
    static final ArchRule adminWriteEndpointsDeclareAuditLog =
            methods()
                    .that(adminEndpoints())
                    .and(writeEndpoints())
                    .and(notUnder(List.of("/api/admin/auth")))
                    .should()
                    .beAnnotatedWith(AuditLog.class)
                    .allowEmptyShould(true);

    private static DescribedPredicate<JavaMethod> adminEndpoints() {
        return DescribedPredicate.describe(
                "are endpoints under " + ADMIN_PATH,
                method ->
                        isEndpoint(method)
                                && method.getOwner().isAnnotatedWith(RestController.class)
                                && basePath(method.getOwner()).startsWith(ADMIN_PATH));
    }

    private static DescribedPredicate<JavaMethod> writeEndpoints() {
        return DescribedPredicate.describe(
                "are write endpoints",
                method ->
                        method.isAnnotatedWith(PostMapping.class)
                                || method.isAnnotatedWith(PutMapping.class)
                                || method.isAnnotatedWith(PatchMapping.class)
                                || method.isAnnotatedWith(DeleteMapping.class));
    }

    private static DescribedPredicate<JavaMethod> notUnder(List<String> prefixes) {
        return DescribedPredicate.describe(
                "are not under " + prefixes,
                method -> prefixes.stream().noneMatch(basePath(method.getOwner())::startsWith));
    }

    private static boolean isEndpoint(JavaMethod method) {
        return method.isAnnotatedWith(GetMapping.class)
                || method.isAnnotatedWith(PostMapping.class)
                || method.isAnnotatedWith(PutMapping.class)
                || method.isAnnotatedWith(PatchMapping.class)
                || method.isAnnotatedWith(DeleteMapping.class)
                || method.isAnnotatedWith(RequestMapping.class);
    }

    /** 后台 Controller 统一在类上用 @RequestMapping 声明基础路径。 */
    private static String basePath(JavaClass controller) {
        return controller
                .tryGetAnnotationOfType(RequestMapping.class)
                .map(mapping -> Arrays.stream(mapping.value()).findFirst().orElse(""))
                .orElse("");
    }
}
