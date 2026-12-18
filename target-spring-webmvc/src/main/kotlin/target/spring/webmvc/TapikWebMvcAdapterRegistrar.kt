package dev.akif.tapik.target.spring.webmvc

import dev.akif.tapik.common.spring.TapikAdapterDescriptor
import dev.akif.tapik.common.spring.TapikAdapterRegistrar
import dev.akif.tapik.common.spring.tapikAdapterDescriptors

internal class TapikWebMvcAdapterRegistrar(
    descriptors: () -> List<TapikAdapterDescriptor> = ::tapikWebMvcAdapterDescriptors
) : TapikAdapterRegistrar(INTEGRATION_NAME, descriptors)

internal fun tapikWebMvcAdapterDescriptors(): List<TapikAdapterDescriptor> =
    tapikAdapterDescriptors("webmvc", INTEGRATION_NAME)

private const val INTEGRATION_NAME: String = "WebMVC"
