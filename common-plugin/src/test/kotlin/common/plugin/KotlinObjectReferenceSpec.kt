package dev.akif.tapik.common.plugin

import dev.akif.tapik.Api
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class KotlinObjectReferenceSpec :
    FunSpec({
        test("reference an API declared as a Kotlin object") {
            ObjectReferenceApis.Singleton.kotlinObjectReference() shouldBe
                "dev.akif.tapik.common.plugin.ObjectReferenceApis.Singleton"
        }

        test("leave an API created from a class without an object reference") {
            ObjectReferenceApis.Instances().kotlinObjectReference() shouldBe null
            ObjectReferenceApis.WithSingletonField.INSTANCE.kotlinObjectReference() shouldBe null
        }
    })

public object ObjectReferenceApis {
    public object Singleton : Api()

    public class Instances : Api()

    public class WithSingletonField private constructor() : Api() {
        public companion object {
            @JvmField
            public val INSTANCE: WithSingletonField = WithSingletonField()
        }
    }
}
