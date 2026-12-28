package edu.campus.repair;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * 包依赖方向约束：controller → service → mapper → entity，禁止反向依赖。
 *
 * <p>规则直接校验，不使用冻结基线；任何新增违规都会使测试失败。</p>
 */
@AnalyzeClasses(packages = "edu.campus.repair", importOptions = ImportOption.DoNotIncludeTests.class)
@org.junit.jupiter.api.Tag("architecture")
class ArchitectureTest {

    /**
     * controller 只能依赖 service、common、util，不得直接依赖 mapper、entity、filter、config。
     */
    @ArchTest
    static final ArchRule controllerLayer = noClasses()
            .that().resideInAPackage("..controller..")
            .should().dependOnClassesThat()
            .resideInAnyPackage("..mapper..", "..entity..", "..filter..", "..config..");

    /**
     * service 只能依赖 mapper、entity、common、util，不得反向依赖 controller、filter、config。
     */
    @ArchTest
    static final ArchRule serviceLayer = noClasses()
            .that().resideInAPackage("..service..")
            .should().dependOnClassesThat()
            .resideInAnyPackage("..controller..", "..filter..", "..config..");

    /**
     * mapper 只能依赖 entity，不得依赖 controller、service、filter、config。
     */
    @ArchTest
    static final ArchRule mapperLayer = noClasses()
            .that().resideInAPackage("..mapper..")
            .should().dependOnClassesThat()
            .resideInAnyPackage("..controller..", "..service..", "..filter..", "..config..");

    /**
     * entity 不得依赖 controller、service、mapper、filter、config。
     */
    @ArchTest
    static final ArchRule entityLayer = noClasses()
            .that().resideInAPackage("..entity..")
            .should().dependOnClassesThat()
            .resideInAnyPackage("..controller..", "..service..", "..mapper..", "..filter..", "..config..");

    /**
     * filter 不得依赖 controller。
     */
    @ArchTest
    static final ArchRule filterLayer = noClasses()
            .that().resideInAPackage("..filter..")
            .should().dependOnClassesThat()
            .resideInAnyPackage("..controller..");

    /**
     * config 不得依赖 controller。
     */
    @ArchTest
    static final ArchRule configLayer = noClasses()
            .that().resideInAPackage("..config..")
            .should().dependOnClassesThat()
            .resideInAnyPackage("..controller..");

    /**
     * util 不得依赖 controller、service、mapper、filter、config。
     */
    @ArchTest
    static final ArchRule utilLayer = noClasses()
            .that().resideInAPackage("..util..")
            .should().dependOnClassesThat()
            .resideInAnyPackage("..controller..", "..service..", "..mapper..", "..filter..", "..config..");

    /**
     * common 不得依赖 controller、service、mapper、filter、config。
     */
    @ArchTest
    static final ArchRule commonLayer = noClasses()
            .that().resideInAPackage("..common..")
            .should().dependOnClassesThat()
            .resideInAnyPackage("..controller..", "..service..", "..mapper..", "..filter..", "..config..");
}