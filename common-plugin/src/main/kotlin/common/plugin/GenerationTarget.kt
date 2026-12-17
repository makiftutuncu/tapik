package dev.akif.tapik.common.plugin

import dev.akif.tapik.Api

/**
 * Input supplied to one [GenerationTarget].
 *
 * @param apis APIs selected for this execution.
 * @property configuration target-owned, host-neutral configuration.
 * @param claimedPackages generated packages claimed by earlier executions writing to the same output, mapped to the
 * binary name of the API that owns each package.
 */
class GenerationRequest(
    apis: List<Api>,
    /** Target-owned, host-neutral configuration. */
    val configuration: TargetConfiguration = TargetConfiguration(),
    claimedPackages: Map<String, String> = emptyMap()
) {
    /** Unmodifiable snapshot of APIs selected for this execution. */
    val apis: List<Api> = apis.snapshotList()

    /**
     * Unmodifiable snapshot of generated packages claimed by earlier executions writing to the same output, mapped to
     * the binary name of the API that owns each package.
     */
    val claimedPackages: Map<String, String> = claimedPackages.snapshotMap()

    /** Returns [apis] for destructuring. */
    operator fun component1(): List<Api> = apis

    /** Returns [configuration] for destructuring. */
    operator fun component2(): TargetConfiguration = configuration

    /** Returns [claimedPackages] for destructuring. */
    operator fun component3(): Map<String, String> = claimedPackages

    /** Returns a copy, snapshotting structural collection inputs. */
    fun copy(
        apis: List<Api> = this.apis,
        configuration: TargetConfiguration = this.configuration,
        claimedPackages: Map<String, String> = this.claimedPackages
    ): GenerationRequest = GenerationRequest(apis, configuration, claimedPackages)

    /** Compares this value with [other]. */
    override fun equals(other: Any?): Boolean =
        this === other ||
            (
                other is GenerationRequest &&
                    apis == other.apis &&
                    configuration == other.configuration &&
                    claimedPackages == other.claimedPackages
            )

    /** Returns a hash code consistent with [equals]. */
    override fun hashCode(): Int {
        var result = apis.hashCode()
        result = 31 * result + configuration.hashCode()
        result = 31 * result + claimedPackages.hashCode()
        return result
    }

    /** Returns a string representation of this value. */
    override fun toString(): String =
        "GenerationRequest(apis=$apis, configuration=$configuration, claimedPackages=$claimedPackages)"
}

/** A host-neutral generation target. */
interface GenerationTarget {
    /** Stable, non-blank ID selected by host adapters; IDs must be unique across available targets. */
    val id: String

    /**
     * Generates artifacts for [request] without writing them.
     *
     * @param request selected APIs and target configuration.
     * @return generated artifacts.
     */
    fun generate(request: GenerationRequest): GenerationResult
}
