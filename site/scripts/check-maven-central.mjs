import { access, readFile } from 'node:fs/promises'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

import { mavenReleaseArtifacts } from './stage-release-documentation.mjs'

const versionPattern = /^\d+\.\d+\.\d+$/
const multiplatformRoots = ['tapik-outcome', 'tapik-value-types']
const multiplatformArtifacts = multiplatformRoots.flatMap(root =>
  ['', '-jvm', '-js', '-iosarm64', '-iossimulatorarm64', '-macosarm64'].map(suffix => root + suffix)
)
const multiplatformMetadata = multiplatformArtifacts.flatMap(artifact =>
  ['.pom', '.module'].map(extension => ({ artifact, extension }))
)
const gradlePluginCoordinates = [
  { group: 'dev.akif', artifact: 'tapik-plugin-gradle' },
  { group: 'dev.akif.tapik.plugin.gradle', artifact: 'dev.akif.tapik.plugin.gradle.gradle.plugin' }
]

export function centralPomUrl(artifact, version, group = 'dev.akif') {
  return centralArtifactUrl(artifact, version, group, '.pom')
}

function centralArtifactUrl(artifact, version, group, extension) {
  const groupPath = group.replaceAll('.', '/')
  return `https://repo.maven.apache.org/maven2/${groupPath}/${artifact}/${version}/${artifact}-${version}${extension}`
}

export async function checkCentralArtifacts(repository, version, fetchImpl = fetch) {
  const artifacts = await mavenReleaseArtifacts(repository, version)
  return checkArtifacts(
    artifacts.filter(artifact => !multiplatformArtifacts.includes(artifact)).map(artifact => ({ artifact })),
    version,
    fetchImpl
  )
}

async function checkArtifacts(coordinates, version, fetchImpl) {
  if (!versionPattern.test(version)) throw new Error(`Expected a stable Maven version, received ${version || 'nothing'}.`)
  return Promise.all(coordinates.map(async ({ artifact, extension = '.pom' }) => {
    const response = await fetchImpl(centralArtifactUrl(artifact, version, 'dev.akif', extension), {
      method: 'HEAD',
      signal: AbortSignal.timeout(15_000)
    })
    if (response.status !== 200 && response.status !== 404) {
      throw new Error(`Maven Central returned HTTP ${response.status} for ${artifact}:${version}${extension}.`)
    }
    return { artifact, extension, status: response.status }
  }))
}

export async function assertCentralArtifactsAbsent(repository, version, fetchImpl = fetch) {
  return assertArtifactsAbsent(version, await checkCentralArtifacts(repository, version, fetchImpl))
}

export async function assertMultiplatformArtifactsAbsent(version, fetchImpl = fetch) {
  return assertArtifactsAbsent(version, await checkArtifacts(multiplatformMetadata, version, fetchImpl))
}

function assertArtifactsAbsent(version, results) {
  const existing = [...new Set(results.filter(result => result.status === 200).map(result => result.artifact))]
  if (existing.length > 0) {
    throw new Error(`Maven Central already contains ${existing.join(', ')} at version ${version}. Published versions are immutable.`)
  }
  return [...new Set(results.map(result => result.artifact))]
}

export async function waitForCentralArtifacts(repository, version, options = {}) {
  return waitForArtifacts(version, fetchImpl => checkCentralArtifacts(repository, version, fetchImpl), options)
}

export async function waitForMultiplatformArtifacts(version, options = {}) {
  return waitForArtifacts(version, fetchImpl => checkArtifacts(multiplatformMetadata, version, fetchImpl), options)
}

async function waitForArtifacts(version, check, options) {
  const {
    fetchImpl = fetch,
    attempts = 20,
    intervalMs = 30_000,
    pause = ms => new Promise(resolve => setTimeout(resolve, ms))
  } = options

  let missing = []
  for (let attempt = 1; attempt <= attempts; attempt += 1) {
    const results = await check(fetchImpl)
    missing = results.filter(result => result.status !== 200).map(({ artifact, extension }) => artifact + extension)
    if (missing.length === 0) return [...new Set(results.map(result => result.artifact))]
    if (attempt < attempts) await pause(intervalMs)
  }

  throw new Error(
    `Maven Central has not made these tapik ${version} files available after ${attempts} checks: ${missing.join(', ')}.`
  )
}

export async function verifyMultiplatformRepository(repository, version) {
  await Promise.all(multiplatformArtifacts.map(async artifact => {
    const directory = path.join(repository, 'dev', 'akif', artifact, version)
    const binary = multiplatformRoots.includes(artifact) || artifact.endsWith('-jvm') ? '.jar' : '.klib'
    const fileVersion = await repositoryFileVersion(directory, version)
    const basename = path.join(directory, `${artifact}-${fileVersion}`)
    await Promise.all(['.pom', '.module', binary, '-sources.jar', '-javadoc.jar'].map(extension => access(basename + extension)))
  }))
  return multiplatformArtifacts
}

async function repositoryFileVersion(directory, version) {
  if (!version.endsWith('-SNAPSHOT')) return version
  const metadata = await readFile(path.join(directory, 'maven-metadata.xml'), 'utf8')
  const timestamp = metadata.match(/<timestamp>(\d{8}\.\d{6})<\/timestamp>/)?.[1]
  const buildNumber = metadata.match(/<buildNumber>(\d+)<\/buildNumber>/)?.[1]
  if (!timestamp || !buildNumber) throw new Error(`Missing snapshot timestamp or build number in ${directory}.`)
  return `${version.slice(0, -'-SNAPSHOT'.length)}-${timestamp}-${buildNumber}`
}

export async function assertGradlePluginArtifactsAbsent(version, fetchImpl = fetch) {
  if (!versionPattern.test(version)) throw new Error(`Expected a stable Maven version, received ${version || 'nothing'}.`)
  const results = await Promise.all(gradlePluginCoordinates.map(async coordinate => {
    const response = await fetchImpl(centralPomUrl(coordinate.artifact, version, coordinate.group), {
      method: 'HEAD',
      signal: AbortSignal.timeout(15_000)
    })
    if (response.status !== 200 && response.status !== 404) {
      throw new Error(`Maven Central returned HTTP ${response.status} for ${coordinate.group}:${coordinate.artifact}:${version}.`)
    }
    return { ...coordinate, status: response.status }
  }))
  const existing = results.filter(result => result.status === 200)
  if (existing.length > 0) {
    throw new Error(
      `Maven Central already contains ${existing.map(({ group, artifact }) => `${group}:${artifact}`).join(', ')} ` +
        `at version ${version}. Published versions are immutable.`
    )
  }
  return results.map(({ group, artifact }) => `${group}:${artifact}`)
}

const script = fileURLToPath(import.meta.url)
if (process.argv[1] && path.resolve(process.argv[1]) === script) {
  const [mode, version, repositoryPath] = process.argv.slice(2)
  const repository = path.resolve(path.dirname(script), '..', '..')
  const check =
    mode === '--assert-absent'
      ? assertCentralArtifactsAbsent(repository, version)
      : mode === '--assert-gradle-plugin-absent'
        ? assertGradlePluginArtifactsAbsent(version)
        : mode === '--assert-multiplatform-absent'
          ? assertMultiplatformArtifactsAbsent(version)
          : mode === '--wait-multiplatform'
            ? waitForMultiplatformArtifacts(version)
            : mode === '--wait'
              ? waitForCentralArtifacts(repository, version)
              : mode === '--verify-multiplatform-repository' && repositoryPath
                ? verifyMultiplatformRepository(repositoryPath, version)
                : Promise.reject(new Error('Usage: node check-maven-central.mjs MODE VERSION [REPOSITORY]'))

  check
    .then(artifacts => console.log(`Checked ${artifacts.length} tapik artifacts at ${version} with ${mode}.`))
    .catch(cause => {
      console.error(cause.message)
      process.exitCode = 1
    })
}
