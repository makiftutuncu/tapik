package dev.akif.tapik.target.ktor.client

import dev.akif.tapik.common.plugin.GenerationTarget
import dev.akif.tapik.common.plugin.GenerationTargetRegistry

/** Makes the Ktor client target discoverable by generation hosts. */
class KtorClientTargetRegistry : GenerationTargetRegistry {
    override val targets: List<GenerationTarget> = listOf(KtorClientTarget)
}
