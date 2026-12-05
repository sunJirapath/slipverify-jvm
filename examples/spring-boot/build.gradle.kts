plugins {
    java
    application
}

java {
    toolchain { languageVersion = JavaLanguageVersion.of(17) }
}

dependencies {
    implementation(platform(libs.spring.boot.bom))
    implementation(project(":spring-boot-starter"))
    implementation(project(":provider-easyslip"))
    implementation(libs.spring.boot.starter.web)
    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.spring.boot.starter.webmvc.test)
    testImplementation(libs.promptparse)
    testRuntimeOnly(libs.junit.platform.launcher)
}

application { mainClass = "io.github.sunjirapath.slipverify.examples.spring.DemoApplication" }

tasks.test {
    useJUnitPlatform()
    // The tests expect no provider. A developer's EASYSLIP_API_KEY (or SLIPVERIFY_* override) must not turn them into
    // paid calls: system properties outrank both the environment and application.yml.
    systemProperty("slipverify.easyslip.api-key", "")
    systemProperty("slipverify.slipok.api-key", "")
}
