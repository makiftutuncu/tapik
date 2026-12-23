package dev.akif.tapik.plugin.maven

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain

class TapikVersionCompatibilitySpec :
    FunSpec({
        val tapikVersion = System.getProperty("tapik.project.version") ?: "1.2.3"

        test("accept an empty or aligned project tapik version set") {
            TapikVersionCompatibility.requireCompatible(tapikVersion, emptySet())
            TapikVersionCompatibility.requireCompatible(tapikVersion, setOf(tapikVersion))
        }

        test("reject project tapik versions different from the Maven plugin") {
            val error =
                shouldThrow<IllegalArgumentException> {
                    TapikVersionCompatibility.requireCompatible("0.10.0", setOf("0.5.0", "0.10.0"))
                }

            error.message shouldContain "Maven plugin uses 0.10.0"
            error.message shouldContain "project dependencies use 0.10.0, 0.5.0"
            error.message shouldContain "Align all dev.akif:tapik-* dependencies"
        }
    })
