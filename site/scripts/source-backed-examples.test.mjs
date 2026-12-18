import assert from 'node:assert/strict'
import { readFile, readdir } from 'node:fs/promises'
import path from 'node:path'
import test from 'node:test'

const pagesDirectory = path.resolve('docs', 'modules')
const sourceBlock = /^\[source,(kotlin|groovy|xml)\]\r?\n----\r?\n([\s\S]*?)\r?\n----$/gm

test('collects substantial executable documentation examples from tested source', async () => {
  const copiedBlocks = []
  for (const file of await findAsciiDocFiles(pagesDirectory)) {
    const contents = await readFile(file, 'utf8')
    for (const match of contents.matchAll(sourceBlock)) {
      const body = match[2]
      const sourceLines = body.split(/\r?\n/).filter(line => line.trim() !== '')
      if (sourceLines.length > 1 && !body.includes('include::example$')) {
        copiedBlocks.push(`${path.relative(process.cwd(), file)}:${lineNumber(contents, match.index)}`)
      }
    }
  }

  assert.deepEqual(
    copiedBlocks,
    [],
    `Multiline Kotlin, Groovy, and XML examples must use Antora Collector imports:\n${copiedBlocks.join('\n')}`
  )
})

const buildToolReferencePages = new Set(['ROOT/pages/reference/maven.adoc', 'ROOT/pages/reference/gradle.adoc'])
const buildFileInclude = /^include::example\$([^\[]+)\[/gm
const tabSet = /^\[tabs\]\r?\n(={4,})\r?\n([\s\S]*?)\r?\n\1$/gm

test('shows every build-tool-dependent snippet as synchronized Maven and Gradle tabs', async () => {
  const problems = []
  for (const file of await findAsciiDocFiles(pagesDirectory)) {
    const page = path.relative(pagesDirectory, file).split(path.sep).join('/')
    if (buildToolReferencePages.has(page)) continue
    const contents = await readFile(file, 'utf8')
    const tabSets = [...contents.matchAll(tabSet)].map(match => ({
      start: match.index,
      end: match.index + match[0].length,
      body: match[2]
    }))
    for (const tabs of tabSets) {
      const labels = [...tabs.body.matchAll(/^([A-Za-z]+)::$/gm)].map(label => label[1])
      if (labels.join(',') !== 'Maven,Gradle') {
        problems.push(`${page}:${lineNumber(contents, tabs.start)} has tabs ${labels.join(', ') || 'none'}`)
      }
    }
    for (const include of contents.matchAll(buildFileInclude)) {
      if (!isBuildFile(include[1])) continue
      if (!tabSets.some(tabs => tabs.start < include.index && include.index < tabs.end)) {
        problems.push(`${page}:${lineNumber(contents, include.index)} collects ${include[1]} outside Maven and Gradle tabs`)
      }
    }
  }

  assert.deepEqual(
    problems,
    [],
    `Build-tool-dependent snippets must be Maven and Gradle tabs, in that order:\n${problems.join('\n')}`
  )
})

function isBuildFile(target) {
  return /(^|\/)(pom\.xml|gradle\.properties|[^/]*\.gradle(\.kts)?)$/.test(target)
}

async function findAsciiDocFiles(directory) {
  const files = []
  for (const entry of await readdir(directory, { withFileTypes: true })) {
    const child = path.join(directory, entry.name)
    if (entry.isDirectory()) files.push(...(await findAsciiDocFiles(child)))
    else if (entry.isFile() && entry.name.endsWith('.adoc')) files.push(child)
  }
  return files.sort()
}

function lineNumber(contents, index) {
  return contents.slice(0, index).split(/\r?\n/).length
}
