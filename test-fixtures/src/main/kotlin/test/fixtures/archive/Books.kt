package dev.akif.tapik.test.fixtures.archive

import dev.akif.tapik.*

/**
 * Archived book operations whose type name matches the library `Books` API.
 *
 * Targets use it to verify that two APIs mapping to the same generated package are rejected.
 */
object Books : Api() {
    /** Checks whether the archive is available. */
    val ping by get(root / "archive").output(Status.Ok with noBody)
}
