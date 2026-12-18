package dev.akif.tapik.target.spring.webflux

import dev.akif.tapik.common.spring.TapikAdapterDescriptor
import dev.akif.tapik.common.spring.TapikAdapterRegistrar
import dev.akif.tapik.common.spring.tapikAdapterDescriptors

internal class TapikWebFluxAdapterRegistrar(
    descriptors: () -> List<TapikAdapterDescriptor> = ::tapikWebFluxAdapterDescriptors
) : TapikAdapterRegistrar(INTEGRATION_NAME, descriptors)

internal fun tapikWebFluxAdapterDescriptors(): List<TapikAdapterDescriptor> =
    tapikAdapterDescriptors("webflux", INTEGRATION_NAME)

private const val INTEGRATION_NAME: String = "WebFlux"
