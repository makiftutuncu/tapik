package dev.akif.tapik.target.spring.restclient

import dev.akif.tapik.MediaType
import dev.akif.tapik.common.spring.selectSpringClientResponseMediaType

/**
 * Validates response body framing and selects the compatible declared media type.
 *
 * Declared media types are considered in order. `null` is returned only when [allowsNoBody] is true and [response]
 * contains neither a media type nor bytes. More than one `Content-Type` field value is ambiguous and never conforms.
 *
 * @param response raw response to inspect.
 * @param offered declared body media types, in preference order.
 * @param allowsNoBody whether the endpoint accepts a response without a body.
 * @param endpointId endpoint identifier included in an error message.
 * @param declaresContentType whether a bodyless output declares `Content-Type` as a header, which is then accepted on
 * empty bytes and checked as an ordinary header.
 * @return the first compatible declared media type, or `null` for an allowed bodyless response.
 * @throws IllegalStateException when the response does not conform to the declared body alternatives.
 */
fun selectResponseBodyMediaType(
    response: RestClientResponse,
    offered: List<MediaType>,
    allowsNoBody: Boolean,
    endpointId: String,
    declaresContentType: Boolean = false
): MediaType? =
    selectSpringClientResponseMediaType(
        contentTypes =
            response.headers
                .filterKeys { name -> name.equals("Content-Type", ignoreCase = true) }
                .values
                .flatten(),
        actual = response.mediaType,
        bodyIsEmpty = response.hasEmptyBody(),
        offered = offered,
        allowsNoBody = allowsNoBody,
        endpointId = endpointId,
        declaresContentType = declaresContentType
    )
