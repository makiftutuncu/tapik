package dev.akif.tapik.target.spring.restclient

import dev.akif.tapik.common.client.ClientBodyAlternative
import dev.akif.tapik.common.client.ClientRequestBody

internal fun StringBuilder.appendRequestBodyArgument(body: ClientRequestBody?) {
    when {
        body == null -> append("                body = null")
        body.choiceTypeName == null -> appendSingleRequestBody(body)
        else -> appendRequestBodyChoice(body)
    }
}

private fun StringBuilder.appendSingleRequestBody(body: ClientRequestBody) {
    val alternative = body.alternatives.single()
    if (body.optional) {
        append(
            "                body = ${body.name}?.let { value -> " +
                "dev.akif.tapik.target.spring.restclient.RestClientRequestBody(" +
                "${alternative.definitionAccess}.mediaType, ${alternative.definitionAccess}.format.encode(value)) }"
        )
    } else {
        append(
            "                body = dev.akif.tapik.target.spring.restclient.RestClientRequestBody(" +
                "${alternative.definitionAccess}.mediaType, " +
                "${alternative.definitionAccess}.format.encode(${body.name}))"
        )
    }
}

private fun StringBuilder.appendRequestBodyChoice(body: ClientRequestBody) {
    val choiceTypeName = requireNotNull(body.choiceTypeName)
    appendLine("                body =")
    if (body.optional) {
        appendLine("                    ${body.name}?.let { requestBody ->")
        appendLine("                        when (requestBody) {")
        body.alternatives.forEach { alternative ->
            appendChoiceBranch(choiceTypeName, alternative, "requestBody", "                            ")
        }
        appendLine("                        }")
        append("                    }")
    } else {
        appendLine("                    when (${body.name}) {")
        body.alternatives.forEach { alternative ->
            appendChoiceBranch(choiceTypeName, alternative, body.name, "                        ")
        }
        append("                    }")
    }
}

private fun StringBuilder.appendChoiceBranch(
    choiceTypeName: String,
    alternative: ClientBodyAlternative,
    valueName: String,
    indentation: String
) {
    appendLine(
        "$indentation is $choiceTypeName.${alternative.variantName} -> " +
            "dev.akif.tapik.target.spring.restclient.RestClientRequestBody(" +
            "${alternative.definitionAccess}.mediaType, " +
            "${alternative.definitionAccess}.format.encode($valueName.body))"
    )
}
