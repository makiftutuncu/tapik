package dev.akif.tapik.common.spring

import org.springframework.beans.factory.BeanFactoryUtils
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory
import org.springframework.beans.factory.support.BeanDefinitionRegistry
import org.springframework.beans.factory.support.BeanDefinitionRegistryPostProcessor
import org.springframework.beans.factory.support.RootBeanDefinition
import org.springframework.core.Ordered
import org.springframework.core.PriorityOrdered
import org.springframework.core.io.support.PathMatchingResourcePatternResolver
import org.springframework.util.ClassUtils
import java.util.Properties

/**
 * A generated Spring server adapter and the pure handler interface it serves.
 *
 * @property handlerType fully qualified name of the generated handler interface.
 * @property adapterType fully qualified name of the generated adapter class.
 */
data class TapikAdapterDescriptor(
    val handlerType: String,
    val adapterType: String
)

/**
 * Loads the generated adapter registration resources of one Spring server integration.
 *
 * Resources are read from every `.properties` file in `META-INF/tapik/spring/<integration>` on the classpath. Each
 * names a `handler` and an `adapter`. Duplicates are removed and the result is ordered by adapter name, so
 * registration order does not depend on classpath order.
 *
 * @param integration resource directory of the integration, such as `webmvc`.
 * @param integrationName integration name used in diagnostics, such as `WebMVC`.
 * @return the distinct descriptors ordered by adapter type.
 * @throws IllegalArgumentException when a resource lacks a non-blank `handler` or `adapter`.
 */
fun tapikAdapterDescriptors(
    integration: String,
    integrationName: String
): List<TapikAdapterDescriptor> =
    PathMatchingResourcePatternResolver()
        .getResources("classpath*:META-INF/tapik/spring/$integration/*.properties")
        .map { resource ->
            val properties = Properties().apply { resource.inputStream.use(::load) }
            TapikAdapterDescriptor(
                handlerType = properties.required(HANDLER_TYPE, resource.description, integrationName),
                adapterType = properties.required(ADAPTER_TYPE, resource.description, integrationName)
            )
        }.distinct()
        .sortedBy(TapikAdapterDescriptor::adapterType)

/**
 * Registers one canonical bean definition for every generated adapter of a Spring server integration.
 *
 * Each adapter is constructor-injected with its handler interface, so Spring's ordinary dependency resolution selects,
 * disambiguates, or rejects handlers. A component-scanned definition of the same adapter is replaced by the canonical
 * one, so every mapping is registered once. Server integrations subclass this with a no-argument constructor so it can
 * be imported by their enabling annotation.
 *
 * @param integrationName integration name used in diagnostics, such as `WebMVC`.
 * @param descriptors supplies the adapters to register.
 */
open class TapikAdapterRegistrar(
    private val integrationName: String,
    private val descriptors: () -> List<TapikAdapterDescriptor>
) : BeanDefinitionRegistryPostProcessor,
    PriorityOrdered {
    /** Runs after other registry post-processors so component-scanned adapters can be replaced. */
    override fun getOrder(): Int = Ordered.LOWEST_PRECEDENCE

    /**
     * Registers the canonical adapter definitions.
     *
     * @param registry bean definition registry of the application context.
     * @throws IllegalStateException when [registry] is not a configurable bean factory.
     */
    override fun postProcessBeanDefinitionRegistry(registry: BeanDefinitionRegistry) {
        val beanFactory =
            registry as? ConfigurableListableBeanFactory
                ?: error("tapik $integrationName registration requires a configurable bean factory")
        descriptors().forEach { descriptor -> beanFactory.register(descriptor, registry) }
    }

    /** Does nothing; registration happens on the bean definition registry. */
    override fun postProcessBeanFactory(beanFactory: ConfigurableListableBeanFactory) = Unit
}

private fun ConfigurableListableBeanFactory.register(
    descriptor: TapikAdapterDescriptor,
    registry: BeanDefinitionRegistry
) {
    val adapterType = ClassUtils.forName(descriptor.adapterType, beanClassLoader)
    BeanFactoryUtils
        .beanNamesForTypeIncludingAncestors(
            this,
            adapterType,
            true,
            false
        ).filter(registry::containsBeanDefinition)
        .filterNot { beanName -> beanName == descriptor.adapterType }
        .forEach(registry::removeBeanDefinition)

    if (!registry.containsBeanDefinition(descriptor.adapterType)) {
        registry.registerBeanDefinition(
            descriptor.adapterType,
            RootBeanDefinition(adapterType).apply {
                autowireMode = RootBeanDefinition.AUTOWIRE_CONSTRUCTOR
            }
        )
    }
}

private fun Properties.required(
    name: String,
    resource: String,
    integrationName: String
): String =
    requireNotNull(getProperty(name)?.trim()?.takeIf(String::isNotEmpty)) {
        "tapik $integrationName adapter descriptor '$resource' requires '$name'"
    }

private const val HANDLER_TYPE: String = "handler"
private const val ADAPTER_TYPE: String = "adapter"
