package com.zhiduoxing.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/** 模块依赖方向检查（架构 4.3）。业务模块落地后再补充模块之间的规则。 */
@AnalyzeClasses(packages = "com.zhiduoxing", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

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
}
