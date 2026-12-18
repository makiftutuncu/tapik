package dev.akif.tapik.target.typescript.fetch

import dev.akif.tapik.common.plugin.GenerationTarget
import dev.akif.tapik.common.plugin.GenerationTargetRegistry

/** Makes the TypeScript fetch target discoverable by generation hosts. */
class TypeScriptFetchTargetRegistry : GenerationTargetRegistry {
    override val targets: List<GenerationTarget> = listOf(TypeScriptFetchTarget)
}
