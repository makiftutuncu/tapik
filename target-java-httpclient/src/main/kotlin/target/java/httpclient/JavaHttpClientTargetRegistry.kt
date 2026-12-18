package dev.akif.tapik.target.java.httpclient

import dev.akif.tapik.common.plugin.GenerationTarget
import dev.akif.tapik.common.plugin.GenerationTargetRegistry

/** Makes the Java HttpClient target discoverable by generation hosts. */
class JavaHttpClientTargetRegistry : GenerationTargetRegistry {
    override val targets: List<GenerationTarget> = listOf(JavaHttpClientTarget)
}
