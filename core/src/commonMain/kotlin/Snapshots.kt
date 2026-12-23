package dev.akif.tapik

internal fun <Value> Iterable<Value>.snapshotList(): List<Value> = buildList { addAll(this@snapshotList) }

internal fun <Key, Value> Map<Key, Value>.snapshotMap(): Map<Key, Value> = buildMap { putAll(this@snapshotMap) }

internal fun <Value> Iterable<Value>.snapshotSet(): Set<Value> = buildSet { addAll(this@snapshotSet) }
