package dev.akif.tapik.target.spring.webclient

import dev.akif.tapik.common.plugin.GenerationTarget
import dev.akif.tapik.common.plugin.GenerationTargetRegistry

/** Contributes the Spring WebClient target to generation hosts. */
class WebClientTargetRegistry : GenerationTargetRegistry {
    override val targets: List<GenerationTarget> = listOf(WebClientTarget)
}
