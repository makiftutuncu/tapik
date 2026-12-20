package dev.akif.tapik.common.format

/**
 * A refined value type: a Kotlin type wrapping exactly one [Raw] value that satisfies the refinement's rules.
 *
 * Implement it on a value class or an ordinary class with only private constructors, and give that class a
 * [SmartConstructor] companion object. tapik's
 * format integrations then encode a refined value exactly as its [Raw] value, derive exactly the [Raw] type's schema,
 * and decode by passing the decoded [Raw] value to the smart constructor.
 *
 * @param Raw underlying value type, as it appears on the wire and in schemas.
 * @param Self the refined type implementing this interface.
 */
interface ValueType<out Raw : Any, out Self : ValueType<Raw, Self>> {
    /** The underlying raw value. */
    val get: Raw
}
