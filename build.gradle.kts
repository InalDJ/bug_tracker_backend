plugins {
	java
	groovy
	jacoco
	id("org.springframework.boot") version "4.2.0"
	id("io.spring.dependency-management") version "1.1.7"
}

group = "com.helpdesk"
version = "0.0.1-SNAPSHOT"

java {
	toolchain {
		languageVersion = JavaLanguageVersion.of(21)
	}
}

configurations {
	compileOnly {
		extendsFrom(configurations.annotationProcessor.get())
	}
	all {
		exclude(group = "org.springframework.boot", module = "spring-boot-starter-tomcat")
	}
}

repositories {
	mavenCentral()
}

dependencyManagement {
	overriddenByDependencies(false)
}

val spockVersion = "2.4-groovy-5.0"
val jjwtVersion = "0.12.6"
val greenmailVersion = "2.1.16"
val archunitVersion = "1.5.1"

dependencies {
	implementation("org.springframework.boot:spring-boot-starter-webmvc")
	implementation("org.springframework.boot:spring-boot-starter-jetty")
	implementation("org.springframework.boot:spring-boot-starter-data-jpa")
	implementation("org.springframework.boot:spring-boot-starter-flyway")
	implementation("org.springframework.boot:spring-boot-starter-validation")
	implementation("org.springframework.boot:spring-boot-starter-actuator")
	implementation("org.springframework.boot:spring-boot-starter-security")
	implementation("org.springframework.boot:spring-boot-starter-mail")
	implementation("io.jsonwebtoken:jjwt-api:$jjwtVersion")
	runtimeOnly("io.jsonwebtoken:jjwt-impl:$jjwtVersion")
	runtimeOnly("io.jsonwebtoken:jjwt-jackson:$jjwtVersion")
	implementation("org.springdoc:springdoc-openapi-starter-webmvc-ui:3.2.1")
	implementation("org.apache.poi:poi-ooxml:5.5.1")
	implementation("com.github.ben-manes.caffeine:caffeine")
	runtimeOnly("org.flywaydb:flyway-database-postgresql")
	runtimeOnly("org.postgresql:postgresql")
	compileOnly("org.projectlombok:lombok")
	annotationProcessor("org.projectlombok:lombok")
	testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
	testImplementation("org.springframework.security:spring-security-test")
	testImplementation("org.spockframework:spock-core:$spockVersion")
	testImplementation("com.icegreen:greenmail-junit5:$greenmailVersion")
	testImplementation("com.tngtech.archunit:archunit:$archunitVersion")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

val testDbUrl = providers.environmentVariable("TEST_DB_URL")

testing {
	suites {
		named<JvmTestSuite>("test") {
			useJUnitJupiter()
		}
		register<JvmTestSuite>("integrationTest") {
			useJUnitJupiter()
			dependencies {
				implementation(project())
				implementation("org.springframework.boot:spring-boot-resttestclient")
			}
			targets.all {
				testTask.configure {
					shouldRunAfter(tasks.named("test"))
					outputs.upToDateWhen { false }
					doFirst {
						if (testDbUrl.orNull.isNullOrBlank()) {
							throw GradleException(
								"Интеграционные тесты требуют PostgreSQL: задайте TEST_DB_URL (см. docs/START.md)")
						}
					}
				}
			}
		}
	}
}

configurations.named("integrationTestImplementation") {
	extendsFrom(configurations.testImplementation.get())
}
configurations.named("integrationTestRuntimeOnly") {
	extendsFrom(configurations.testRuntimeOnly.get())
}

tasks.named("check") {
	dependsOn("integrationTestClasses")
}

jacoco {
	toolVersion = "0.8.16"
}

// Данные обеих задач: integrationTest.exec появляется только после прогона с БД
val jacocoExecData = fileTree(layout.buildDirectory.dir("jacoco")) {
	include("test.exec", "integrationTest.exec")
}

tasks.jacocoTestReport {
	dependsOn(tasks.test)
	mustRunAfter("integrationTest")
	executionData.setFrom(jacocoExecData)
	classDirectories.setFrom(sourceSets.main.get().output.classesDirs.asFileTree.matching {
		exclude("**/config/**", "**/dto/**", "**/entity/**")
	})
	reports {
		xml.required = true
		html.required = true
	}
}

// Порог 75% строк сервисного слоя [Док 293]; осмыслен только с интеграционными тестами (раздел 18.1)
tasks.jacocoTestCoverageVerification {
	dependsOn(tasks.test, "integrationTest")
	executionData.setFrom(jacocoExecData)
	classDirectories.setFrom(sourceSets.main.get().output.classesDirs.asFileTree.matching {
		include("com/helpdesk/**/service/**")
	})
	violationRules {
		rule {
			limit {
				counter = "LINE"
				value = "COVEREDRATIO"
				minimum = "0.75".toBigDecimal()
			}
		}
	}
}
