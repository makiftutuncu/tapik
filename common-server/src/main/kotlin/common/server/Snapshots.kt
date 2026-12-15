package dev.akif.tapik.common.server

import java.util.Collections

internal fun <Value> Iterable<Value>.snapshotList(): List<Value> = Collections.unmodifiableList(toList())

internal fun <Value> Iterable<Value>.snapshotSet(): Set<Value> =
    Collections.unmodifiableSet(toCollection(LinkedHashSet()))
