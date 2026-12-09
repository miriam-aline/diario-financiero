package com.diariofinanciero;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

@AnalyzeClasses(packages = "com.diariofinanciero",
        importOptions = ImportOption.DoNotIncludeTests.class)
class ArquitecturaTest {

    // Capas: web -> service -> repository
    @ArchTest
    static final ArchRule capas = layeredArchitecture()
            .consideringOnlyDependenciesInLayers()
            .withOptionalLayers(true)
            .layer("Web").definedBy("..web..")
            .layer("Service").definedBy("..service..")
            .layer("Repository").definedBy("..repository..")
            .whereLayer("Web").mayNotBeAccessedByAnyLayer()
            .whereLayer("Service").mayOnlyBeAccessedByLayers("Web")
            .whereLayer("Repository").mayOnlyBeAccessedByLayers("Service");

    // Los controladores no usan repositorios directamente
    @ArchTest
    static final ArchRule controladoresSinRepositorios = noClasses()
            .that().resideInAPackage("..web..")
            .should().dependOnClassesThat().resideInAPackage("..repository..");

    // Sin dependencias circulares entre paquetes
    @ArchTest
    static final ArchRule sinCiclos = slices()
            .matching("com.diariofinanciero.(*)..")
            .should().beFreeOfCycles();

    // Nada de System.out / System.err / printStackTrace (usa slf4j)
    @ArchTest
    static final ArchRule sinSalidaEstandar = NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;

    // El dominio (entidades) no depende de ninguna otra capa
    @ArchTest
    static final ArchRule dominioIndependiente = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "..web..", "..service..", "..repository..", "..config..");

    // Los servicios no dependen de la capa web
    @ArchTest
    static final ArchRule serviciosSinWeb = noClasses()
            .that().resideInAPackage("..service..")
            .should().dependOnClassesThat().resideInAPackage("..web..");

    // Los repositorios solo los usan servicios (y config)
    @ArchTest
    static final ArchRule repositoriosSoloDesdeServicios = noClasses()
            .that().resideOutsideOfPackages("..service..", "..repository..", "..config..")
            .should().dependOnClassesThat().resideInAPackage("..repository..");
}