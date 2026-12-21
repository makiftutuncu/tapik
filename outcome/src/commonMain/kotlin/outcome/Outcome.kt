package dev.akif.tapik.outcome

/**
 * A structured error from an unsuccessful operation.
 *
 * @property message human-readable explanation of the failure.
 * @property location optional logical location associated with the error.
 * @property cause optional exception that caused the failure.
 */
data class OutcomeError(
    /** Human-readable explanation of the failure. */
    val message: String,
    /** Optional logical location associated with the error. */
    val location: String? = null,
    /** Optional exception that caused the failure. */
    val cause: Throwable? = null
)

/** The outcome of an operation that produces a Kotlin value or one or more errors. */
sealed interface Outcome<out Value : Any> {
    /** A successful operation with its [value].
     *
     * @property value value produced by the operation.
     */
    data class Success<Value : Any>(
        /** Value produced by the operation. */
        val value: Value
    ) : Outcome<Value>

    /**
     * One or more errors reported by the operation.
     *
     * @param errors errors, copied in their original order.
     * @throws IllegalArgumentException when [errors] is empty.
     */
    class Failure(
        errors: List<OutcomeError>
    ) : Outcome<Nothing> {
        /** Unmodifiable snapshot of errors in the original order. */
        val errors: List<OutcomeError> = buildList { addAll(errors) }

        init {
            require(this.errors.isNotEmpty()) { "A failure must contain at least one error" }
        }

        /**
         * Creates a failure containing one [error].
         *
         * @param error error to include.
         */
        constructor(error: OutcomeError) : this(listOf(error))

        /** Returns [errors] for destructuring. */
        operator fun component1(): List<OutcomeError> = errors

        /** Returns a copy, snapshotting structural collection inputs. */
        fun copy(errors: List<OutcomeError> = this.errors): Failure = Failure(errors)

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
