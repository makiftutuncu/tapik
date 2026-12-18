package dev.akif.tapik.target.spring.webflux

import org.springframework.context.annotation.Import

/**
 * Registers generated tapik WebFlux adapters in a Spring application context.
 *
 * This does not enable or configure Spring WebFlux itself.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
@MustBeDocumented
@Import(TapikWebFluxAdapterRegistrar::class)
public annotation class EnableTapikWebFlux
