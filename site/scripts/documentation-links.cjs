'use strict'

const path = require('node:path').posix

function isLegacy(version) {
  return [...(version.origins || [])].some(origin => origin.descriptor?.name === 'tapik')
}

function apiReferenceUrl(version) {
  const segment = isLegacy(version) ? '' : version.activeVersionSegment
  return `/docs/${segment ? segment + '/' : ''}api/`
}

function repairLegacyLinks(source) {
  return source
    .replaceAll('link:api/index.html[', 'link:{page-api-reference-url}[')
    .replaceAll('code-generation/index.adoc#extending-tapik[', 'code-generation/index.adoc#_extending_tapik[')
}

function register() {
  this.once('contentClassified', ({ contentCatalog }) => {
    for (const component of contentCatalog.getComponents()) {
      for (const version of component.versions) {
        version.asciidoc = {
          ...version.asciidoc,
          attributes: { ...version.asciidoc?.attributes, 'page-api-reference-url': apiReferenceUrl(version) }
        }
        if (!isLegacy(version)) continue
        for (const file of contentCatalog.findBy({ component: component.name, version: version.version })) {
          if (file.src.extname === '.adoc') file.contents = Buffer.from(repairLegacyLinks(file.contents.toString()))
        }
      }
    }
  })

  this.once('beforePublish', ({ contentCatalog }) => {
    for (const file of contentCatalog.getPages()) {
      if (!file.out?.path?.startsWith('docs/') || !file.out.path.endsWith('.html')) continue
      if (!Buffer.isBuffer(file.contents)) continue
      const html = file.contents.toString()
      const rewritten = makeDocumentationLinksRelative(html, file.out.path)
      if (rewritten !== html) file.contents = Buffer.from(rewritten)
    }
  })
}

function makeDocumentationLinksRelative(html, pagePath) {
  return html.replace(/(href=["'])\/docs\/([^"']*)(["'])/g, (match, prefix, target, suffix) => {
    const [targetPath, ...urlSuffix] = target.split(/(?=[?#])/)
    const destination = targetPath === '' || targetPath.endsWith('/')
      ? path.join('docs', targetPath, 'index.html')
      : path.join('docs', targetPath)
    const relative = path.relative(path.dirname(pagePath), destination) || path.basename(destination)
    return `${prefix}${relative}${urlSuffix.join('')}${suffix}`
  })
}

module.exports = { register, apiReferenceUrl, repairLegacyLinks, makeDocumentationLinksRelative }
