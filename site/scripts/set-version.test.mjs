import assert from 'node:assert/strict'
import { mkdtemp, mkdir, readFile, rm, writeFile } from 'node:fs/promises'
import os from 'node:os'
import path from 'node:path'
import test from 'node:test'

import { nextSnapshotVersion, setProjectVersion } from '../../scripts/set-version.mjs'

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
      path.join(repository, 'example-gradle', 'settings.gradle.kts'),
      'plugins { id("dev.akif.tapik.plugin.gradle") version "0.6.0" }\n'
    )
    await writeFile(
      path.join(repository, 'example-gradle', 'build.gradle.kts'),
      'dependencies { implementation(platform("dev.akif:tapik-bom:0.6.0")) }\nval unrelated = "10.6.0"\n'
    )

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
      await readFile(path.join(repository, 'example-gradle', 'settings.gradle.kts'), 'utf8'),
      'plugins { id("dev.akif.tapik.plugin.gradle") version "0.6.1-SNAPSHOT" }\n'
    )
    assert.equal(
      await readFile(path.join(repository, 'example-gradle', 'build.gradle.kts'), 'utf8'),
      'dependencies { implementation(platform("dev.akif:tapik-bom:0.6.1-SNAPSHOT")) }\nval unrelated = "10.6.0"\n'
    )
  } finally {
    await rm(repository, { recursive: true, force: true })
  }
})

test('calculate the next patch SNAPSHOT from a stable release', () => {
  assert.equal(nextSnapshotVersion('0.6.0'), '0.6.1-SNAPSHOT')
  assert.equal(nextSnapshotVersion('1.9.9'), '1.9.10-SNAPSHOT')
})
