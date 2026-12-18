package com.example.library.webflux

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

/** Spring Boot WebFlux application whose generated controllers tapik registers automatically. */
@SpringBootApplication(proxyBeanMethods = false)
class LibraryWebFluxApplication

/** Starts the library example on Spring Boot's reactive web server. */
fun main(args: Array<String>) {
    runApplication<LibraryWebFluxApplication>(*args)
}
