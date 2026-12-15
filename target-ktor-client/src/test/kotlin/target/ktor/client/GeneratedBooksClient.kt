package dev.akif.tapik.target.ktor.client

import dev.akif.tapik.common.plugin.GeneratedArtifact
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import org.jetbrains.kotlin.cli.common.ExitCode
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.net.URLClassLoader
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn

/** Calls the suspending functions of the compiled [BOOKS_CLIENT_CALLS] fixture. */
internal class GeneratedBooksClient(
    artifacts: List<GeneratedArtifact>,
    vararg extraSources: String
) {
    private val fixture: Class<*>

    init {
        val sources = artifacts.distinctBy(GeneratedArtifact::relativePath).map(GeneratedArtifact::content)
        val compilation = compileKotlin(*(sources + BOOKS_CLIENT_CALLS + extraSources).toTypedArray())
        withClue(compilation.messages) { compilation.exitCode shouldBe ExitCode.OK }
        val loader =
            URLClassLoader(
                arrayOf(compilation.outputDirectory.toUri().toURL()),
                GeneratedBooksClient::class.java.classLoader
            )
        fixture = loader.loadClass("ktor.client.fixture.BooksClientCalls")
    }

    val classLoader: ClassLoader
        get() = fixture.classLoader

    suspend fun call(
        name: String,
        httpClient: HttpClient,
        vararg arguments: String
    ): Any? {
        val method =
            fixture.methods.single { method -> method.name == name && method.parameterCount == arguments.size + 2 }
        return method.invokeSuspend(httpClient, *arguments)
    }
}

private suspend fun Method.invokeSuspend(vararg arguments: Any?): Any? =
    try {
        suspendCoroutineUninterceptedOrReturn { continuation -> invoke(null, *arguments, continuation) }
    } catch (exception: InvocationTargetException) {
        throw exception.targetException
    }

internal const val REQUEST_ID: String = "5f0c8a3e-4d5b-4a8e-9a8c-2a4f9d6c1b7e"

private val BOOKS_CLIENT_CALLS: String =
    """
    @file:JvmName("BooksClientCalls")

    package ktor.client.fixture

    import dev.akif.tapik.generated.test.fixtures.library.Books.BooksClient
    import dev.akif.tapik.test.fixtures.library.AuthorId
    import dev.akif.tapik.test.fixtures.library.BookId
    import dev.akif.tapik.test.fixtures.library.Books
    import dev.akif.tapik.test.fixtures.library.CreateBook
    import io.ktor.client.HttpClient
    import java.util.UUID

    class Client(override val httpClient: HttpClient) : BooksClient {
        override val booksApi: Books = Books
    }

    private val requestId: UUID = UUID.fromString("$REQUEST_ID")

    suspend fun list(httpClient: HttpClient): Any = Client(httpClient).list(requestId)

    suspend fun listPage(httpClient: HttpClient, page: String, authorIds: String): Any =
        Client(httpClient).list(requestId, page.toInt(), authorIds.split('|').map(::AuthorId))

    suspend fun get(httpClient: HttpClient, id: String): Any = Client(httpClient).get(BookId(id), requestId)

    suspend fun create(httpClient: HttpClient, title: String): Any =
        Client(httpClient).create(requestId, CreateBook(title, emptyList()))
    """.trimIndent()
