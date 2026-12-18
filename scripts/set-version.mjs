import { readFile, readdir, writeFile } from 'node:fs/promises'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const versionPattern = /^\d+\.\d+\.\d+(?:-SNAPSHOT)?$/

export async function readProjectVersion(repository) {
  const pom = await readFile(path.join(repository, 'pom.xml'), 'utf8')
  const version = pom.match(/<artifactId>tapik-parent<\/artifactId>\s*<version>([^<]+)<\/version>/)?.[1]
  if (!version) throw new Error('Could not read the tapik parent version from pom.xml.')
  return version
}

export function nextSnapshotVersion(releaseVersion) {
  const match = /^(\d+)\.(\d+)\.(\d+)$/.exec(releaseVersion ?? '')
  if (!match) throw new Error(`Expected a stable version such as 1.2.3, received ${releaseVersion || 'nothing'}.`)
  return `${match[1]}.${match[2]}.${BigInt(match[3]) + 1n}-SNAPSHOT`
}

export async function setProjectVersion(repository, requestedVersion) {
  if (!versionPattern.test(requestedVersion ?? '')) {
    throw new Error(`Expected a version such as 1.2.3 or 1.2.4-SNAPSHOT, received ${requestedVersion || 'nothing'}.`)
  }

  const currentVersion = await readProjectVersion(repository)
  if (!versionPattern.test(currentVersion)) {
    throw new Error(`The current tapik version '${currentVersion}' is not a stable or SNAPSHOT version.`)
  }
  if (requestedVersion === currentVersion) return { currentVersion, requestedVersion, changed: false }

  const pomPaths = await findPomFiles(repository)
  const changedFiles = []
  const updatedPomPaths = []
  for (const relativePath of pomPaths) {
    const filePath = path.join(repository, relativePath)
    const source = await readFile(filePath, 'utf8')
    const updated = updatePomVersions(source, currentVersion, requestedVersion)
    if (updated !== source) {
      await writeFile(filePath, updated)
      changedFiles.push(relativePath)
      updatedPomPaths.push(relativePath)
    }
  }
  if (!updatedPomPaths.includes('pom.xml')) {
    throw new Error('The root POM does not contain its own current version.')
  }

  for (const relativePath of await findFiles(repository, name => name.endsWith('.gradle.kts'))) {
    const filePath = path.join(repository, relativePath)
    const source = await readFile(filePath, 'utf8')
    const updated = updateGradleVersions(source, currentVersion, requestedVersion)
    if (updated !== source) {
      await writeFile(filePath, updated)
      changedFiles.push(relativePath)
    }
  }

  const antoraDescriptors = await findAntoraDescriptors(repository)
  let updatedDescriptors = 0
  for (const relativePath of antoraDescriptors) {
    const descriptorPath = path.join(repository, relativePath)
    const descriptor = await readFile(descriptorPath, 'utf8')
    if (!/^\s*tapik-version:/m.test(descriptor)) continue
    const updatedDescriptor = updateAntoraVersion(descriptor, currentVersion, requestedVersion, relativePath)
    if (updatedDescriptor !== descriptor) {
      await writeFile(descriptorPath, updatedDescriptor)
      changedFiles.push(relativePath)
    }
    updatedDescriptors += 1
  }
  if (updatedDescriptors === 0) throw new Error('No Antora component declares the tapik-version attribute.')

  await assertPomsSynchronized(repository, updatedPomPaths, currentVersion)
  await assertAntoraSynchronized(repository, antoraDescriptors, requestedVersion)
  return { currentVersion, requestedVersion, changed: true, changedFiles }
}

function updatePomVersions(source, currentVersion, requestedVersion) {
  const updated = source
    .replaceAll(`<version>${currentVersion}</version>`, `<version>${requestedVersion}</version>`)
    .replaceAll(`<tapik.version>${currentVersion}</tapik.version>`, `<tapik.version>${requestedVersion}</tapik.version>`)
  if (updated === source) return source
  return updated
}

// Gradle examples declare tapik's version literally, as a plugin version ("x") or a coordinate suffix (:x").
function updateGradleVersions(source, currentVersion, requestedVersion) {
  const literal = new RegExp(`([":])${escapeRegExp(currentVersion)}"`, 'g')
  return source.replace(literal, `$1${requestedVersion}"`)
}

function updateAntoraVersion(source, currentVersion, requestedVersion, relativePath) {
  const componentVersion = new RegExp(`^(version:[ \\t]*)v${escapeRegExp(currentVersion)}([ \\t]*)$`, 'm')
  const attributeVersion = new RegExp(`^([ \\t]*tapik-version:[ \\t]*)${escapeRegExp(currentVersion)}([ \\t]*)$`, 'm')
  if (!componentVersion.test(source) || !attributeVersion.test(source)) {
    throw new Error(`${relativePath} must declare the root Maven version as both its component and tapik version.`)
  }
  return source
    .replace(componentVersion, `$1v${requestedVersion}$2`)
    .replace(attributeVersion, `$1${requestedVersion}$2`)
}

function escapeRegExp(value) {
  return value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
}

async function findPomFiles(repository) {
  return findFiles(repository, name => name === 'pom.xml')
}

async function findFiles(repository, matches) {
  const paths = []
  async function visit(directory) {
    for (const entry of await readdir(directory, { withFileTypes: true })) {
      if (entry.isDirectory() && ['.git', '.gradle', 'build', 'node_modules', 'target'].includes(entry.name)) continue
      const absolutePath = path.join(directory, entry.name)
      if (entry.isDirectory()) await visit(absolutePath)
      else if (entry.isFile() && matches(entry.name)) paths.push(path.relative(repository, absolutePath))
    }
  }
  await visit(repository)
  return paths.sort()
}

async function findAntoraDescriptors(repository) {
  const paths = []
  async function visit(directory) {
    for (const entry of await readdir(directory, { withFileTypes: true })) {
      if (entry.isDirectory() && ['.git', 'build', 'node_modules', 'target'].includes(entry.name)) continue
      const absolutePath = path.join(directory, entry.name)
      if (entry.isDirectory()) await visit(absolutePath)
      else if (entry.isFile() && entry.name === 'antora.yml') paths.push(path.relative(repository, absolutePath))
    }
  }
  await visit(repository)
  return paths.sort()
}

async function assertPomsSynchronized(repository, pomPaths, previousVersion) {
  for (const relativePath of pomPaths) {
    const source = await readFile(path.join(repository, relativePath), 'utf8')
    if (
      source.includes(`<version>${previousVersion}</version>`) ||
      source.includes(`<tapik.version>${previousVersion}</tapik.version>`)
    ) {
      throw new Error(`${relativePath} still contains the old project version '${previousVersion}'.`)
    }
  }
}

async function assertAntoraSynchronized(repository, descriptorPaths, requestedVersion) {
  const descriptors = []
  for (const relativePath of descriptorPaths) {
    const source = await readFile(path.join(repository, relativePath), 'utf8')
    if (/^\s*tapik-version:/m.test(source)) descriptors.push({ relativePath, source })
  }
  for (const { relativePath, source } of descriptors) {
    if (!new RegExp(`^version:[ \\t]*v${escapeRegExp(requestedVersion)}[ \\t]*$`, 'm').test(source)) {
      throw new Error(`${relativePath} does not match the root Maven version '${requestedVersion}'.`)
    }
    if (!new RegExp(`^[ \\t]*tapik-version:[ \\t]*${escapeRegExp(requestedVersion)}[ \\t]*$`, 'm').test(source)) {
      throw new Error(`${relativePath} tapik-version attribute does not match '${requestedVersion}'.`)
    }
  }
}

const scriptPath = fileURLToPath(import.meta.url)
if (process.argv[1] && path.resolve(process.argv[1]) === scriptPath) {
  const repository = path.resolve(path.dirname(scriptPath), '..')
  const [operation, version] = process.argv.slice(2)
  try {
    if (operation === '--current-version') {
      console.log(await readProjectVersion(repository))
    } else if (operation === '--next-snapshot') {
      console.log(nextSnapshotVersion(version))
    } else if (operation) {
      const result = await setProjectVersion(repository, operation)
      console.log(
        result.changed
          ? `Updated tapik from ${result.currentVersion} to ${result.requestedVersion} in ${result.changedFiles.length} files.`
          : `tapik is already at ${result.currentVersion}.`
      )
    } else {
      throw new Error('Usage: node scripts/set-version.mjs VERSION | --next-snapshot RELEASE_VERSION')
    }
  } catch (cause) {
    console.error(cause.message)
    process.exitCode = 1
  }
}
