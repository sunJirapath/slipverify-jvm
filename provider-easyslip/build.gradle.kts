dependencies {
    "api"(project(":core"))
    // Public constructors take ProviderHttp, so consumers need provider-common on their compile classpath.
    "api"(project(":provider-common"))
    "testImplementation"(libs.wiremock)
    "testImplementation"(libs.promptparse)
}
