package dev.akif.tapik.plugin.gradle

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.gradle.testkit.runner.TaskOutcome

class GradleCompatibilitySpec :
    FunSpec({
        test("generate with the latest supported Gradle, Java 25, and the supported Kotlin version") {
            val fixture = CacheableGenerationFixture.create()

            val first = fixture.run("9.8.0")
            first.task(":tapikGenerate")?.outcome shouldBe TaskOutcome.SUCCESS

            val second = fixture.run("9.8.0")
            second.task(":tapikGenerate")?.outcome shouldBe TaskOutcome.UP_TO_DATE
            second.output shouldContain "Reusing configuration cache."
        }

        test("reject the previous Kotlin version after successful generation") {
            val fixture = CacheableGenerationFixture.create()
            val first = fixture.run()
            first.task(":tapikGenerate")?.outcome shouldBe TaskOutcome.SUCCESS
            val generated = fixture.generatedFiles()

            val previousKotlinVersion = "2.4.10"
            fixture.configure { configuration ->
                configuration.copy(kotlinInputVersion = previousKotlinVersion)
            }
            val failure = fixture.runAndFail()

            failure.task(":tapikGenerate")?.outcome shouldBe TaskOutcome.FAILED
            failure.output shouldContain
                "tapik Gradle generation supports Kotlin $supportedKotlinVersion; detected Kotlin $previousKotlinVersion"
            fixture.generatedFiles() shouldBe generated
        }

        test("reject an unsupported project type after successful generation") {
            val fixture = CacheableGenerationFixture.create()
            val first = fixture.run()
            first.task(":tapikGenerate")?.outcome shouldBe TaskOutcome.SUCCESS
            val generated = fixture.generatedFiles()

            fixture.configure { configuration ->
                configuration.copy(projectTypeInput = "Kotlin Multiplatform")
            }
            val failure = fixture.runAndFail()

            failure.task(":tapikGenerate")?.outcome shouldBe TaskOutcome.FAILED
            failure.output shouldContain
                "tapik Gradle generation supports Kotlin/JVM projects only; detected Kotlin Multiplatform"
            fixture.generatedFiles() shouldBe generated
        }
    })
