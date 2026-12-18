package dev.akif.tapik.common.plugin

/**
 * Returns this generated Kotlin source with unambiguous qualified references shortened and imports ordered.
 *
 * Existing explicit imports are retained. References in [packageName] and Kotlin/JVM default-import packages do not
 * produce imports. Conflicting references remain qualified, and literals and comments are preserved verbatim.
 *
 * @param packageName package declared by the generated source.
 * @return source with unambiguous references shortened and imports ordered.
 * @throws IllegalArgumentException when [packageName] is blank or the source has no package declaration.
 */
fun String.optimizeKotlinImports(packageName: String): String {
    require(packageName.isNotBlank()) { "Generated Kotlin package name must not be blank" }
    val initialCode = kotlinCodeMask()
    val existingImportMatches =
        IMPORT_LINE
            .findAll(this)
            .filter { match -> initialCode.containsOnlyCode(match.range) }
            .toList()
    val existingImports = existingImportMatches.map(MatchResult::kotlinImport)
    val sourceWithoutImports =
        IMPORT_LINE.replace(this) { match ->
            if (initialCode.containsOnlyCode(match.range)) "" else match.value
        }
    val code = sourceWithoutImports.kotlinCodeMask()
    PACKAGE_DIRECTIVE
        .findAll(sourceWithoutImports)
        .filter { match -> code.containsOnlyCode(match.range) }
        .forEach { directive -> directive.range.forEach { index -> code[index] = false } }
    val declaredNames = sourceWithoutImports.declaredNames(code)
    val references = sourceWithoutImports.qualifiedReferences(code)
    val winners = importWinners(references, existingImports, declaredNames, packageName)
    val newImports =
        winners.values
            .filterNotNull()
            .filterNot { declaration -> declaration.isDefaultImported() || declaration.isInPackage(packageName) }
            .filterNot { declaration -> existingImports.any { imported -> imported.qualifiedName == declaration } }
            .map(::KotlinImport)
    val imports = (existingImports + newImports).distinct().sortedBy(KotlinImport::render)
    val optimized =
        QUALIFIED_REFERENCE.replace(sourceWithoutImports) { match ->
            if (!code.containsOnlyCode(match.range)) return@replace match.value
            val reference = match.qualifiedReference() ?: return@replace match.value
            if (winners[reference.simpleName] != reference.declaration) {
                match.value
            } else {
                existingImports
                    .singleOrNull { imported -> imported.qualifiedName == reference.declaration }
                    ?.alias
                    ?.plus(reference.suffix)
                    ?: reference.shortened
            }
        }
    return optimized.withImports(imports)
}

/**
 * Returns this generated Kotlin source with qualified calls to top-level [functions] of [declaringPackage] imported.
 *
 * Only calls in code are shortened: string literals, including their templates, and comments are preserved verbatim,
 * so data that happens to spell a qualified call is never rewritten. One import per shortened function is added after
 * the package declaration; combine with [optimizeKotlinImports] to order them. Leave a function out of [functions]
 * when a declaration in the source shares its name and would shadow the import.
 *
 * @param declaringPackage package declaring the top-level functions.
 * @param functions simple names of the functions whose calls may be shortened.
 * @return source with qualified calls to [functions] shortened and their imports added.
 * @throws IllegalArgumentException when the source has no package declaration and a call is shortened.
 */
fun String.importTopLevelFunctionCalls(
    declaringPackage: String,
    functions: Collection<String>
): String {
    if (functions.isEmpty()) return this
    val code = kotlinCodeMask()
    val call =
        Regex(
            "(?<![A-Za-z0-9_.])" + Regex.escape("$declaringPackage.") +
                "(" + functions.joinToString("|", transform = Regex::escape) + ")(?=\\()"
        )
    val imported = linkedSetOf<String>()
    val shortened =
        call.replace(this) { match ->
            if (match.range.all { index -> code[index] }) {
                imported += match.groupValues[1]
                match.groupValues[1]
            } else {
                match.value
            }
        }
    if (imported.isEmpty()) return this
    val shortenedCode = shortened.kotlinCodeMask()
    val directive =
        requireNotNull(
            PACKAGE_DIRECTIVE.findAll(shortened).firstOrNull { match ->
                match.range.all { index -> shortenedCode[index] }
            }
        ) { "Generated Kotlin source must declare a package" }
    val packageLineEnd =
        shortened.indexOf('\n', directive.range.last).takeIf { index -> index >= 0 } ?: shortened.length
    val imports = imported.joinToString(separator = "\n") { function -> "import $declaringPackage.$function" }
    return shortened.substring(0, packageLineEnd) + "\n\n" + imports + shortened.substring(packageLineEnd)
}

private data class KotlinImport(
    val qualifiedName: String,
    val alias: String? = null
) {
    val exposedName: String?
        get() = alias ?: qualifiedName.substringAfterLast('.').takeUnless { name -> name == "*" }

    fun render(): String = if (alias == null) qualifiedName else "$qualifiedName as $alias"
}

private data class QualifiedReference(
    val declaration: String,
    val simpleName: String,
    val suffix: String
) {
    val shortened: String
        get() = simpleName + suffix
}

private fun MatchResult.kotlinImport(): KotlinImport =
    KotlinImport(
        qualifiedName = groupValues[1],
        alias = groupValues[2].ifEmpty { null }
    )

private fun MatchResult.qualifiedReference(): QualifiedReference? {
    val parts = value.split('.')
    val declarationIndex =
        parts
            .indexOfFirst { part -> part.firstOrNull()?.isUpperCase() == true }
            .takeIf { index -> index >= 0 }
            ?: parts.lastIndex.takeIf { value.startsWith("kotlin.") }
            ?: return null
    if (declarationIndex == 0) return null
    val declaration = parts.take(declarationIndex + 1).joinToString(".")
    val suffix =
        parts
            .drop(declarationIndex + 1)
            .joinToString(separator = ".", prefix = ".")
            .takeUnless {
                it == "."
            }.orEmpty()
    return QualifiedReference(
        declaration = declaration,
        simpleName = parts[declarationIndex],
        suffix = suffix
    )
}

private fun String.declaredNames(code: BooleanArray): Set<String> =
    sequenceOf(TYPE_DECLARATION, FUNCTION_DECLARATION)
        .flatMap { pattern -> pattern.findAll(this) }
        .filter { match -> code.containsOnlyCode(match.range) }
        .map { match -> match.groupValues[1].removeSurrounding("`") }
        .toSet()

private fun String.qualifiedReferences(code: BooleanArray): List<QualifiedReference> =
    QUALIFIED_REFERENCE
        .findAll(this)
        .filter { match -> code.containsOnlyCode(match.range) }
        .mapNotNull(MatchResult::qualifiedReference)
        .toList()

private fun importWinners(
    references: List<QualifiedReference>,
    existingImports: List<KotlinImport>,
    declaredNames: Set<String>,
    packageName: String
): Map<String, String?> =
    references.groupBy(QualifiedReference::simpleName).mapValues { (simpleName, namedReferences) ->
        val declarations = namedReferences.map(QualifiedReference::declaration).distinct()
        val importsWithName = existingImports.filter { imported -> imported.exposedName == simpleName }
        val samePackage = declarations.filter { declaration -> declaration.isInPackage(packageName) }
        val explicitlyImported =
            declarations.filter { declaration ->
                importsWithName.any { imported -> imported.qualifiedName == declaration }
            }
        val defaultImported = declarations.filter(String::isDefaultImported)
        when {
            simpleName in declaredNames -> samePackage.singleOrNull()
            importsWithName.isNotEmpty() -> explicitlyImported.singleOrNull()
            samePackage.size == 1 -> samePackage.single()
            defaultImported.size == 1 -> defaultImported.single()
            declarations.size == 1 -> declarations.single()
            else -> null
        }
    }

private fun String.isInPackage(packageName: String): Boolean = substringBeforeLast('.', "") == packageName

private fun String.isDefaultImported(): Boolean = substringBeforeLast('.', "") in DEFAULT_IMPORT_PACKAGES

private fun String.withImports(imports: List<KotlinImport>): String {
    val code = kotlinCodeMask()
    val packageDirective =
        PACKAGE_DIRECTIVE
            .findAll(this)
            .firstOrNull { match -> code.containsOnlyCode(match.range) }
            ?: throw IllegalArgumentException("Generated Kotlin source must contain a package directive")
    val prefix = substring(0, packageDirective.range.last + 1).trimEnd()
    val body = substring(packageDirective.range.last + 1).trimStart('\r', '\n')
    return buildString {
        appendLine(prefix)
        appendLine()
        imports.forEach { imported -> appendLine("import ${imported.render()}") }
        if (imports.isNotEmpty()) appendLine()
        append(body)
    }
}

private val IMPORT_LINE: Regex =
    Regex("(?m)^[ \\t]*import[ \\t]+([^ \\t\\r\\n]+)(?:[ \\t]+as[ \\t]+([^ \\t\\r\\n]+))?[ \\t]*(?:\\r?\\n|$)")

private val PACKAGE_DIRECTIVE: Regex = Regex("(?m)^[ \\t]*package[ \\t]+[^\\r\\n]+")

private val TYPE_DECLARATION: Regex =
    Regex("\\b(?:class|interface|object|typealias)[ \\t]+(`?[A-Za-z_][A-Za-z0-9_]*`?)")

private val FUNCTION_DECLARATION: Regex =
    Regex("\\bfun[ \\t]+(?:<[^>\\r\\n]+>[ \\t]+)?(`?[A-Za-z_][A-Za-z0-9_]*`?)")

private val QUALIFIED_REFERENCE: Regex =
    Regex(
        "(?<![A-Za-z0-9_])(?:" +
            "(?:[a-z_][A-Za-z0-9_]*\\.)+[A-Z][A-Za-z0-9_]*(?:\\.[A-Za-z_][A-Za-z0-9_]*)*" +
            "|kotlin(?:\\.(?:annotation|collections|comparisons|io|ranges|sequences|text|jvm))?\\.[a-z_][A-Za-z0-9_]*" +
            ")"
    )

private val DEFAULT_IMPORT_PACKAGES: Set<String> =
    setOf(
        "java.lang",
        "kotlin",
        "kotlin.annotation",
        "kotlin.collections",
        "kotlin.comparisons",
        "kotlin.io",
        "kotlin.jvm",
        "kotlin.ranges",
        "kotlin.sequences",
        "kotlin.text"
    )
