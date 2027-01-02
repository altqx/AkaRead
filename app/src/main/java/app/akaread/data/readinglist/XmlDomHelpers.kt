package app.akaread.data.readinglist

import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.InputStream
import javax.xml.parsers.DocumentBuilder
import javax.xml.parsers.DocumentBuilderFactory

private val namespaceAwareDocumentBuilderFactory: DocumentBuilderFactory by lazy {
    DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        isExpandEntityReferences = false
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
    }
}

private val threadLocalNamespaceAwareBuilder: ThreadLocal<DocumentBuilder> =
    ThreadLocal.withInitial { namespaceAwareDocumentBuilderFactory.newDocumentBuilder() }

internal fun parseSecureXmlDocument(input: InputStream): Document =
    try {
        threadLocalNamespaceAwareBuilder.get().parse(input)
    } catch (t: Throwable) {
        threadLocalNamespaceAwareBuilder.remove()
        throw t
    }

internal fun parseSecureXmlDocument(xml: String): Document =
    parseSecureXmlDocument(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))

private fun Node.asMatchingElement(localTag: String): Element? {
    if (nodeType != Node.ELEMENT_NODE) return null
    val elem = this as Element
    val name = elem.localName ?: elem.tagName.substringAfter(':')
    return if (name.equals(localTag, ignoreCase = true)) elem else null
}

internal fun Element.firstChildElement(localTag: String): Element? {
    val children = childNodes
    for (i in 0 until children.length) {
        children.item(i).asMatchingElement(localTag)?.let { return it }
    }
    return null
}

internal fun Element.childElements(localTag: String): List<Element> {
    val result = mutableListOf<Element>()
    val children = childNodes
    for (i in 0 until children.length) {
        children.item(i).asMatchingElement(localTag)?.let { result += it }
    }
    return result
}

internal fun Element.firstChildText(localTag: String): String? =
    firstChildElement(localTag)?.textContent?.trim()?.takeIf { it.isNotEmpty() }
