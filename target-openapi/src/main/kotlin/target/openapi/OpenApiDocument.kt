package dev.akif.tapik.target.openapi

/**
 * The OpenAPI document subset emitted by tapik.
 *
 * @property specificationVersion OpenAPI specification version used by the document.
 * @property info identifying information about the API document.
 * @param paths operations grouped by URI path template in declaration order.
 * @property components reusable components referenced by operations.
 */
class OpenApiDocument(
    /** OpenAPI specification version used by the document. */
    val specificationVersion: String = "3.2.0",
    /** Identifying information about the API document. */
    val info: OpenApiInfo,
    paths: Map<String, OpenApiPathItem>,
    /** Reusable components referenced by operations. */
    val components: OpenApiComponents = OpenApiComponents()
) {
    /** Unmodifiable snapshot of operations grouped by URI path template in declaration order. */
    val paths: Map<String, OpenApiPathItem> = paths.snapshotMap()

    /** Returns [specificationVersion] for destructuring. */
    operator fun component1(): String = specificationVersion

    /** Returns [info] for destructuring. */
    operator fun component2(): OpenApiInfo = info

    /** Returns [paths] for destructuring. */
    operator fun component3(): Map<String, OpenApiPathItem> = paths

    /** Returns [components] for destructuring. */
    operator fun component4(): OpenApiComponents = components

    /** Returns a copy, snapshotting structural collection inputs. */
    fun copy(
        specificationVersion: String = this.specificationVersion,
        info: OpenApiInfo = this.info,
        paths: Map<String, OpenApiPathItem> = this.paths,
        components: OpenApiComponents = this.components
    ): OpenApiDocument = OpenApiDocument(specificationVersion, info, paths, components)

    /** Compares this value with [other]. */
    override fun equals(other: Any?): Boolean =
        this === other ||
            (
                other is OpenApiDocument &&
                    specificationVersion == other.specificationVersion &&
                    info == other.info &&
                    paths == other.paths &&
                    components == other.components
            )

    /** Returns a hash code consistent with [equals]. */
    override fun hashCode(): Int {
        var result = specificationVersion.hashCode()
        result = 31 * result + info.hashCode()
        result = 31 * result + paths.hashCode()
        result = 31 * result + components.hashCode()
        return result
    }

    /** Returns a string representation of this value. */
    override fun toString(): String =
        "OpenApiDocument(specificationVersion=$specificationVersion, info=$info, paths=$paths, components=$components)"
}
