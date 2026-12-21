package dev.akif.tapik.valuetypes

/**
 * A structured decoding error.
 *
 * @property message human-readable explanation of the failure.
 * @property location optional logical location of the invalid value.
 * @property cause optional exception that caused the failure.
 */
data class DecodeError(
    /** Human-readable explanation of the failure. */
    val message: String,
    /** Optional logical location of the invalid value. */
    val location: String? = null,
    /** Optional exception that caused the failure. */
    val cause: Throwable? = null
)

/** The result of decoding a representation into a Kotlin value. */
sealed interface DecodeResult<out Value : Any> {
    /** A successfully decoded [value].
     *
     * @property value decoded Kotlin value.
     */
    data class Success<Value : Any>(
        /** Decoded Kotlin value. */
        val value: Value
    ) : DecodeResult<Value>

    /**
     * One or more errors encountered while decoding.
     *
     * @param errors decoding errors, copied in their original order.
     * @throws IllegalArgumentException when [errors] is empty.
     */
    class Failure(
        errors: List<DecodeError>
    ) : DecodeResult<Nothing> {
        /** Unmodifiable snapshot of errors in decoding order. */
        val errors: List<DecodeError> = buildList { addAll(errors) }

        init {
            require(this.errors.isNotEmpty()) { "A decode failure must contain at least one error" }
        }

        /**
         * Creates a failure containing one [error].
         *
         * @param error decoding error to include.
         */
        constructor(error: DecodeError) : this(listOf(error))

        /** Returns [errors] for destructuring. */
        operator fun component1(): List<DecodeError> = errors

        /** Returns a copy, snapshotting structural collection inputs. */
        fun copy(errors: List<DecodeError> = this.errors): Failure = Failure(errors)

        /** Compares this value with [other]. */
        override fun equals(other: Any?): Boolean =
            this === other ||
                (
                    other is Failure &&
                        errors == other.errors
                )

        /** Returns a hash code consistent with [equals]. */
        override fun hashCode(): Int = errors.hashCode()

        /** Returns a string representation of this value. */
        override fun toString(): String = "Failure(errors=$errors)"
    }
}
