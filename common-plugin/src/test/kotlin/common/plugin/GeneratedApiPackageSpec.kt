package dev.akif.tapik.common.plugin

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class GeneratedApiPackageSpec :
    FunSpec({
        test("use the API package as the base when no package name is configured") {
            generatedApiPackage(null, "com.example.api.Books") shouldBe "com.example.api.books"
            generatedApiPackage(null, "com.example.api.BookCatalog") shouldBe "com.example.api.bookcatalog"
            generatedApiPackage(null, "Books") shouldBe "books"
        }

        test("use the configured package name as the complete base") {
            generatedApiPackage("com.anotherexample", "com.example.api.Books") shouldBe "com.anotherexample.books"
            generatedApiPackage("com.example.generated", "com.example.api.Books") shouldBe
                "com.example.generated.books"
            generatedApiPackage("com.example.api", "com.example.api.Books") shouldBe "com.example.api.books"
            generatedApiPackage("generated", "Books") shouldBe "generated.books"
        }

        test("map nesting segments to lowercased package segments") {
            generatedApiPackage(null, "com.example.Outer\$Books") shouldBe "com.example.outer.books"
            generatedApiPackage("com.example.generated", "com.example.Outer\$Books") shouldBe
                "com.example.generated.outer.books"
        }

        test("lowercase independently of the default locale and escape keywords") {
            generatedApiPackage(null, "com.example.Object") shouldBe "com.example._object"
            generatedApiPackage(null, "com.example.In\$When") shouldBe "com.example._in._when"
            generatedApiPackage(null, "com.example.IDs") shouldBe "com.example.ids"
        }

        test("reject invalid package names and API names") {
            shouldThrow<IllegalArgumentException> { generatedApiPackage("invalid-prefix", "books.Catalog") }
            shouldThrow<IllegalArgumentException> { generatedApiPackage("", "books.Catalog") }
            listOf("", ".Catalog", "books..Catalog", "books.", "books.Outer\$", "books.Book Catalog").forEach { name ->
                shouldThrow<IllegalArgumentException> { generatedApiPackage(null, name) }
            }
        }

        test("escape keywords in the API package and reject other invalid API package segments") {
            generatedApiPackage(null, "com.example.object.Books") shouldBe "com.example._object.books"
            generatedApiPackage(null, "com.in.fun.Books") shouldBe "com._in._fun.books"
            generatedApiPackage("com.example.generated", "com.in.Books") shouldBe "com.example.generated.books"
            shouldThrow<IllegalArgumentException> { generatedApiPackage(null, "com.my-api.Books") }.message shouldBe
                "API package 'com.my-api' of 'com.my-api.Books' is not a valid Kotlin package; configure packageName"
        }

        test("allocate packages for a request in API order") {
            generatedApiPackages(
                packageName = "com.example.generated",
                apiBinaryNames = listOf("com.example.api.Books", "com.other.Authors"),
                targetId = "ktor-client",
                targetName = "Test",
                typeSuffix = "Client"
            ) shouldBe
                GeneratedApiPackages(
                    listOf("com.example.generated.books", "com.example.generated.authors"),
                    emptyList()
                )
        }

        test("reject APIs whose declarations clash in one generated package") {
            shouldThrow<IllegalArgumentException> {
                generatedApiPackages(
                    "com.example.generated",
                    listOf("com.a.Books", "com.b.Books"),
                    "ktor-client",
                    "Test",
                    "Client"
                )
            }.message shouldBe
                "Test APIs 'com.a.Books' and 'com.b.Books' would both generate BooksEndpoints and BooksClient in " +
                "package 'com.example.generated.books'; configure a different packageName or rename one API"
            shouldThrow<IllegalArgumentException> {
                generatedApiPackages(null, listOf("com.a.Books", "com.a.Books"), "ktor-client", "Test", "Client")
            }.message shouldBe "Test request repeats API class 'com.a.Books'"
        }

        test("keep packages claimed by earlier executions for the same API") {
            generatedApiPackages(
                packageName = "com.example.generated",
                apiBinaryNames = listOf("com.a.Books"),
                targetId = "ktor-server",
                targetName = "Ktor server",
                typeSuffix = "Server",
                claimedPackages = mapOf("com.example.generated.books" to "com.a.Books")
            ) shouldBe GeneratedApiPackages(listOf("com.example.generated.books"), emptyList())
        }

        test("separate only APIs whose package an earlier execution claimed for a different API") {
            generatedApiPackages(
                packageName = "com.example.generated",
                apiBinaryNames = listOf("com.b.Books", "com.b.Authors"),
                targetId = "spring-webmvc",
                targetName = "Spring WebMVC",
                typeSuffix = "Server",
                claimedPackages = mapOf("com.example.generated.books" to "com.a.Books")
            ) shouldBe
                GeneratedApiPackages(
                    packages = listOf("com.example.generated.books.springwebmvc", "com.example.generated.authors"),
                    warnings =
                        listOf(
                            "tapik Spring WebMVC: generated package 'com.example.generated.books' is already used by " +
                                "API 'com.a.Books' in another execution, so API 'com.b.Books' is generated into " +
                                "'com.example.generated.books.springwebmvc' instead; configure a different " +
                                "packageName to choose its package explicitly"
                        )
                )
        }

        test("reject an API whose separated package is also claimed by a different API") {
            shouldThrow<IllegalArgumentException> {
                generatedApiPackages(
                    packageName = "com.example.generated",
                    apiBinaryNames = listOf("com.c.Books"),
                    targetId = "ktor-client",
                    targetName = "Ktor client",
                    typeSuffix = "Client",
                    claimedPackages =
                        mapOf(
                            "com.example.generated.books" to "com.a.Books",
                            "com.example.generated.books.ktorclient" to "com.b.Books"
                        )
                )
            }.message shouldBe
                "Ktor client cannot generate API 'com.c.Books': generated packages 'com.example.generated.books' and " +
                "'com.example.generated.books.ktorclient' are already used by APIs 'com.a.Books' and 'com.b.Books' " +
                "in other executions; configure a different packageName"
        }

        test("read claimed packages from endpoint-types sharing keys") {
            claimedApiPackages(
                listOf(
                    "endpoint-types:com.example.generated.books:com.a.Books",
                    "endpoint-types:com.example.generated.books.ktorserver:com.b.Books",
                    "openapi:Books",
                    null
                )
            ) shouldBe
                mapOf(
                    "com.example.generated.books" to "com.a.Books",
                    "com.example.generated.books.ktorserver" to "com.b.Books"
                )
        }
    })
