plugins {
    id("java")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

group = "org.example"
version = "1.0-SNAPSHOT"

repositories {
    mavenCentral()
}

dependencies {
    testImplementation(platform("org.junit:junit-bom:5.10.0"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")

    runtimeOnly("com.mysql:mysql-connector-j:8.0.33")

    // Apache Commons DBCP2 의존성 추가
    implementation("org.apache.commons:commons-dbcp2:2.9.0")
    
    // YAML 파싱을 위한 SnakeYAML 추가
    implementation("org.yaml:snakeyaml:2.0")
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
}

tasks.withType<JavaExec> {
    systemProperty("file.encoding", "UTF-8")
    systemProperty("sun.stdout.encoding", "UTF-8")
    systemProperty("sun.stderr.encoding", "UTF-8")
    systemProperty("console.encoding", "UTF-8")
}

// Jar 태스크 설정 수정 (명시적으로 tasks.named 사용)
tasks.named<Jar>("jar") {
    // 파일명을 restAPP.jar로 고정
    archiveFileName.set("restAPP.jar")

    manifest {
        attributes["Main-Class"] = "org.example.ClientApp"
    }
    
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE

    from(sourceSets.main.get().output)

    dependsOn(configurations.runtimeClasspath)
    from({
        configurations.runtimeClasspath.get().filter { it.name.endsWith("jar") }.map { zipTree(it) }
    })
}

tasks.register<JavaExec>("runClient") {
    group = "application"
    description = "Run the client application"
    mainClass.set("org.example.ClientApp")
    classpath = sourceSets["main"].runtimeClasspath
    standardInput = System.`in`
    systemProperty("file.encoding", "UTF-8")
    systemProperty("sun.stdout.encoding", "UTF-8")
    systemProperty("sun.stderr.encoding", "UTF-8")
}

tasks.register<JavaExec>("runServer") {
    group = "application"
    description = "Run the middle server application"
    mainClass.set("org.example.server.MiddleServer")
    classpath = sourceSets["main"].runtimeClasspath
    systemProperty("file.encoding", "UTF-8")
    systemProperty("sun.stdout.encoding", "UTF-8")
    systemProperty("sun.stderr.encoding", "UTF-8")
}
