package dev.akif.tapik.target.spring.webflux

import dev.akif.tapik.common.plugin.GenerationTarget
import dev.akif.tapik.common.plugin.GenerationTargetRegistry

/** Makes the Spring WebFlux target discoverable by generation hosts. */
class WebFluxTargetRegistry : GenerationTargetRegistry {
    override val targets: List<GenerationTarget> = listOf(WebFluxTarget)
}
