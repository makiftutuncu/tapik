package dev.akif.tapik.target.ktor.server

import dev.akif.tapik.common.plugin.GenerationTarget
import dev.akif.tapik.common.plugin.GenerationTargetRegistry

/** Makes the Ktor server target discoverable by generation hosts. */
class KtorServerTargetRegistry : GenerationTargetRegistry {
    override val targets: List<GenerationTarget> = listOf(KtorServerTarget)
}
