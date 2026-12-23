import assert from 'node:assert/strict'
import { mkdtemp, mkdir, readFile, rm, writeFile } from 'node:fs/promises'
import os from 'node:os'
import path from 'node:path'
import test from 'node:test'

import { assertCoreJsLockVersion, nextSnapshotVersion, setProjectVersion } from '../../scripts/set-version.mjs'

test('update discovered POMs and Antora metadata while preserving marked and historical values', async () => {
  const repository = await mkdtemp(path.join(os.tmpdir(), 'tapik-set-version-'))
  try {
    await mkdir(path.join(repository, 'core'), { recursive: true })
    await mkdir(path.join(repository, 'scripts', 'fixtures'), { recursive: true })
    await mkdir(path.join(repository, 'docs', 'modules'), { recursive: true })
    await writeFile(
      path.join(repository, 'pom.xml'),
      '<project><artifactId>tapik-parent</artifactId><version>0.6.0</version></project>'
    )
    await writeFile(
      path.join(repository, 'core', 'pom.xml'),
      '<project><parent><artifactId>tapik-parent</artifactId><version>0.6.0</version></parent></project>'
    )
    await writeFile(
      path.join(repository, 'scripts', 'fixtures', 'pom.xml'),
      '<project><tapik.version>0.6.0</tapik.version></project>'
    )
    await writeFile(
      path.join(repository, 'docs', 'antora.yml'),
      'name: docs\nversion: v0.6.0\nasciidoc:\n  attributes:\n    tapik-version: 0.6.0\n'
    )
    await writeFile(
      path.join(repository, 'docs', 'modules', 'guide.adoc'),
      'Current: {tapik-version}; historical baseline: 0.6.0\n'
    )
    await writeFile(path.join(repository, 'expected.json'), '{"version":"@TAPIK_VERSION@"}\n')
    await mkdir(path.join(repository, 'example-gradle'), { recursive: true })
    await writeFile(
      path.join(repository, 'example-gradle', 'gradle.properties'),
      'org.gradle.caching=true\nlibraryVersion=0.6.0\ntapikVersion=0.6.0\n'
    )
    const gradleBuild =
      'val tapikVersion = providers.gradleProperty("tapikVersion").get()\n' +
      'dependencies {\n' +
      '    implementation(platform("dev.akif:tapik-bom:$tapikVersion"))\n' +
      '    implementation("com.example:library-api:0.6.0")\n' +
      '}\n'
    await writeFile(path.join(repository, 'example-gradle', 'build.gradle.kts'), gradleBuild)
    const lockPath = await writeCoreJsLock(repository)

    await setProjectVersion(repository, '0.6.1-SNAPSHOT')

    assert.match(await readFile(path.join(repository, 'pom.xml'), 'utf8'), /<version>0\.6\.1-SNAPSHOT<\/version>/)
    assert.match(
      await readFile(path.join(repository, 'core', 'pom.xml'), 'utf8'),
      /<version>0\.6\.1-SNAPSHOT<\/version>/
    )
    assert.match(
      await readFile(path.join(repository, 'scripts', 'fixtures', 'pom.xml'), 'utf8'),
      /<tapik\.version>0\.6\.1-SNAPSHOT<\/tapik\.version>/
    )
    assert.match(await readFile(path.join(repository, 'docs', 'antora.yml'), 'utf8'), /version: v0\.6\.1-SNAPSHOT/)
    assert.match(await readFile(path.join(repository, 'docs', 'antora.yml'), 'utf8'), /tapik-version: 0\.6\.1-SNAPSHOT/)
    assert.equal(
      await readFile(path.join(repository, 'docs', 'modules', 'guide.adoc'), 'utf8'),
      'Current: {tapik-version}; historical baseline: 0.6.0\n'
    )
    assert.equal(await readFile(path.join(repository, 'expected.json'), 'utf8'), '{"version":"@TAPIK_VERSION@"}\n')
    assert.equal(
      await readFile(path.join(repository, 'example-gradle', 'gradle.properties'), 'utf8'),
      'org.gradle.caching=true\nlibraryVersion=0.6.0\ntapikVersion=0.6.1-SNAPSHOT\n'
    )
    assert.equal(await readFile(path.join(repository, 'example-gradle', 'build.gradle.kts'), 'utf8'), gradleBuild)
    assert.deepEqual(JSON.parse(await readFile(lockPath, 'utf8')), coreJsLock('0.6.1-SNAPSHOT'))
    await setProjectVersion(repository, '0.6.1')
    assert.deepEqual(JSON.parse(await readFile(lockPath, 'utf8')), coreJsLock('0.6.1'))
  } finally {
    await rm(repository, { recursive: true, force: true })
  }
})

test('repairs a stale core lock at the current project version', async () => {
  const repository = await mkdtemp(path.join(os.tmpdir(), 'tapik-set-version-lock-'))
  try {
    const lockPath = await writeCoreJsLock(repository)
    await writeFile(
      path.join(repository, 'pom.xml'),
      '<project><artifactId>tapik-parent</artifactId><version>0.6.1</version></project>'
    )

    await assert.rejects(assertCoreJsLockVersion(repository, '0.6.1'), /package-lock\.json.*0\.6\.0.*0\.6\.1/)
    const result = await setProjectVersion(repository, '0.6.1')
    assert.deepEqual(result.changedFiles, ['core/kotlin-js-store/package-lock.json'])
    assert.deepEqual(JSON.parse(await readFile(lockPath, 'utf8')), coreJsLock('0.6.1'))
    await assertCoreJsLockVersion(repository, '0.6.1')
  } finally {
    await rm(repository, { recursive: true, force: true })
  }
})

async function writeCoreJsLock(repository) {
  const lockDirectory = path.join(repository, 'core', 'kotlin-js-store')
  await mkdir(lockDirectory, { recursive: true })
  const lockPath = path.join(lockDirectory, 'package-lock.json')
  await writeFile(lockPath, JSON.stringify(coreJsLock('0.6.0'), null, 2) + '\n')
  return lockPath
}

function coreJsLock(version) {
  return {
    name: 'tapik-core',
    version,
    lockfileVersion: 3,
    packages: {
      '': { name: 'tapik-core', version, workspaces: ['packages/tapik-core', 'packages/tapik-core-test'] },
      'node_modules/example': { version: '0.6.0' },
      'packages/tapik-core': { version },
      'packages/tapik-core-test': { version, devDependencies: { example: '0.6.0' } }
    }
  }
}

test('calculate the next patch SNAPSHOT from a stable release', () => {
  assert.equal(nextSnapshotVersion('0.6.0'), '0.6.1-SNAPSHOT')
  assert.equal(nextSnapshotVersion('1.9.9'), '1.9.10-SNAPSHOT')
})
