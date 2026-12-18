#!/usr/bin/env bash

set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
WORK_ROOT="$ROOT/target/gradle-verification"
MAVEN_REPOSITORY="$WORK_ROOT/repository"
MAVEN_HOME="$WORK_ROOT/maven-home"
GRADLE_HOME="${GRADLE_USER_HOME:-$WORK_ROOT/gradle-home}"
LOG="$WORK_ROOT/external-consumer.log"
GRADLE_COMMAND="${GRADLE:-$ROOT/plugin-gradle/gradlew}"
VERSION="$(grep -m 1 '<version>' "$ROOT/pom.xml" | sed -E 's/.*<version>([^<]+)<\/version>.*/\1/')"

case "$WORK_ROOT" in
    "$ROOT"/target/gradle-verification) ;;
    *) echo "Refusing to clear unexpected verification directory: $WORK_ROOT" >&2; exit 1 ;;
esac

rm -rf "$WORK_ROOT"
STAGING_ROOT="$(mktemp -d "${TMPDIR:-/tmp}/tapik-gradle-verification.XXXXXX")"
STAGING_REPOSITORY="$STAGING_ROOT/repository"
STAGING_MAVEN_HOME="$STAGING_ROOT/maven-home"
mkdir -p "$STAGING_REPOSITORY" "$STAGING_MAVEN_HOME"

echo "Installing tapik $VERSION into $MAVEN_REPOSITORY"
MAVEN_USER_HOME="$STAGING_MAVEN_HOME" "$ROOT/mvnw" \
    --batch-mode \
    --no-transfer-progress \
    -Dmaven.repo.local="$STAGING_REPOSITORY" \
    -DskipTests \
    --projects '!example-application,!example-ktor,!example-webflux' \
    clean \
    install

mkdir -p "$WORK_ROOT"
mv "$STAGING_REPOSITORY" "$MAVEN_REPOSITORY"
mv "$STAGING_MAVEN_HOME" "$MAVEN_HOME"
rmdir "$STAGING_ROOT"
mkdir -p "$GRADLE_HOME"

echo "Checking the Gradle plugin with $GRADLE_COMMAND"
GRADLE_USER_HOME="$GRADLE_HOME" "$GRADLE_COMMAND" \
    --no-daemon \
    --configuration-cache \
    --configuration-cache-problems=fail \
    -p "$ROOT/plugin-gradle" \
    clean \
    check \
    sourcesJar \
    dokkaJavadocJar \
    generatePomFileForPluginMavenPublication \
    generateMetadataFileForPluginMavenPublication \
    generatePomFileForTapikPluginMarkerMavenPublication \
    -PtapikRepository="$MAVEN_REPOSITORY" \
    -PtapikVersion="$VERSION"

IMPLEMENTATION="$MAVEN_REPOSITORY/dev/akif/tapik-plugin-gradle/$VERSION"
MARKER="$MAVEN_REPOSITORY/dev/akif/tapik/plugin/gradle/dev.akif.tapik.plugin.gradle.gradle.plugin/$VERSION"
PUBLICATIONS="$ROOT/plugin-gradle/build/publications"
mkdir -p "$IMPLEMENTATION" "$MARKER"
cp "$ROOT/plugin-gradle/build/libs/tapik-plugin-gradle-$VERSION.jar" "$IMPLEMENTATION/"
cp "$ROOT/plugin-gradle/build/libs/tapik-plugin-gradle-$VERSION-sources.jar" "$IMPLEMENTATION/"
cp "$ROOT/plugin-gradle/build/libs/tapik-plugin-gradle-$VERSION-javadoc.jar" "$IMPLEMENTATION/"
cp "$PUBLICATIONS/pluginMaven/pom-default.xml" "$IMPLEMENTATION/tapik-plugin-gradle-$VERSION.pom"
cp "$PUBLICATIONS/tapikPluginMarkerMaven/pom-default.xml" \
    "$MARKER/dev.akif.tapik.plugin.gradle.gradle.plugin-$VERSION.pom"
for artifact in \
    "$IMPLEMENTATION/tapik-plugin-gradle-$VERSION.jar" \
    "$IMPLEMENTATION/tapik-plugin-gradle-$VERSION-sources.jar" \
    "$IMPLEMENTATION/tapik-plugin-gradle-$VERSION-javadoc.jar" \
    "$IMPLEMENTATION/tapik-plugin-gradle-$VERSION.pom" \
    "$MARKER/dev.akif.tapik.plugin.gradle.gradle.plugin-$VERSION.pom"
do
    test -f "$artifact" || { echo "Missing Gradle publication artifact: $artifact" >&2; exit 1; }
done
for pom in \
    "$IMPLEMENTATION/tapik-plugin-gradle-$VERSION.pom" \
    "$MARKER/dev.akif.tapik.plugin.gradle.gradle.plugin-$VERSION.pom"
do
    for metadata in \
        '<name>tapik Gradle plugin</name>' \
        '<url>https://tapik.akif.dev</url>' \
        '<name>MIT License</name>' \
        '<id>makiftutuncu</id>' \
        '<url>https://github.com/makiftutuncu/tapik</url>' \
        '<url>https://github.com/makiftutuncu/tapik/issues</url>'
    do
        grep -Fq "$metadata" "$pom" || {
            echo "Missing publication metadata '$metadata' in $pom" >&2
            exit 1
        }
    done
done
jar tf "$IMPLEMENTATION/tapik-plugin-gradle-$VERSION-sources.jar" > "$WORK_ROOT/plugin-sources.txt"
grep -q '[.]kt$' "$WORK_ROOT/plugin-sources.txt" || {
    echo "Gradle sources archive contains no Kotlin source" >&2
    exit 1
}
jar tf "$IMPLEMENTATION/tapik-plugin-gradle-$VERSION-javadoc.jar" > "$WORK_ROOT/plugin-documentation.txt"
grep -q '^index[.]html$' "$WORK_ROOT/plugin-documentation.txt" || {
    echo "Gradle API documentation archive contains no Dokka HTML index" >&2
    exit 1
}

EXTERNAL_WORKSPACE="$(mktemp -d "${TMPDIR:-/tmp}/tapik-gradle-consumer.XXXXXX")"
CONSUMER="$EXTERNAL_WORKSPACE/consumer"
printf '%s\n' "$EXTERNAL_WORKSPACE" > "$WORK_ROOT/external-consumer.txt"
mkdir -p "$CONSUMER/example-gradle" "$CONSUMER/example-contract" "$CONSUMER/example-application" \
    "$CONSUMER/example-ktor" "$CONSUMER/example-webflux"
cp "$ROOT/example-gradle/settings.gradle.kts" "$ROOT/example-gradle/build.gradle.kts" \
    "$ROOT/example-gradle/gradle.properties" "$CONSUMER/example-gradle/"
cp "$ROOT/example-contract/build.gradle.kts" "$CONSUMER/example-contract/"
cp "$ROOT/example-application/build.gradle.kts" "$CONSUMER/example-application/"
cp "$ROOT/example-ktor/build.gradle.kts" "$CONSUMER/example-ktor/"
cp -R "$ROOT/example-ktor/src" "$CONSUMER/example-ktor/src"
cp "$ROOT/example-webflux/build.gradle.kts" "$CONSUMER/example-webflux/"
cp -R "$ROOT/example-webflux/src" "$CONSUMER/example-webflux/src"
cp -R "$ROOT/example-contract/src" "$CONSUMER/example-contract/src"
mkdir -p "$CONSUMER/example-application/src"
cp -R "$ROOT/example-application/src/main" "$CONSUMER/example-application/src/main"
mkdir -p "$CONSUMER/example-gradle/application/src/test/kotlin/com/example/library/application"
cp "$ROOT/example-gradle/application/src/test/kotlin/com/example/library/application/GradleLibraryExampleSpec.kt" \
    "$CONSUMER/example-gradle/application/src/test/kotlin/com/example/library/application/"
echo "Building an external Gradle consumer from the published marker"
GRADLE_USER_HOME="$GRADLE_HOME" "$GRADLE_COMMAND" \
    --no-daemon \
    --configuration-cache \
    --configuration-cache-problems=fail \
    -p "$CONSUMER/example-gradle" \
    clean \
    check \
    -PtapikRepository="$MAVEN_REPOSITORY" \
    2>&1 | tee "$LOG"

PARITY_FIXTURE="$ROOT/scripts/fixtures/host-parity"
PARITY_BUILD="$PARITY_FIXTURE/build"
PARITY_MAVEN="$PARITY_BUILD/maven/raw"
PARITY_GRADLE="$PARITY_BUILD/gradle/raw"
PARITY_GRADLE_EXTERNAL="$PARITY_BUILD/gradle/typescript"
PARITY_NORMALIZED="$WORK_ROOT/host-parity"
rm -rf "$PARITY_BUILD" "$PARITY_NORMALIZED"

echo "Generating the Maven side of the host-parity fixture"
MAVEN_USER_HOME="$MAVEN_HOME" "$ROOT/mvnw" \
    --batch-mode \
    --no-transfer-progress \
    -f "$PARITY_FIXTURE/pom.xml" \
    -Dmaven.repo.local="$MAVEN_REPOSITORY" \
    -Dtapik.version="$VERSION" \
    generate-sources

echo "Generating the Gradle side of the host-parity fixture"
GRADLE_USER_HOME="$GRADLE_HOME" "$GRADLE_COMMAND" \
    --no-daemon \
    --configuration-cache \
    --configuration-cache-problems=fail \
    -p "$PARITY_FIXTURE" \
    tapikGenerate \
    -PtapikRepository="$MAVEN_REPOSITORY" \
    -PtapikVersion="$VERSION"

copy_external_parity() {
    local source_root="$1"
    local destination="$2/external"
    mkdir -p "$destination"
    while IFS= read -r -d '' source; do
        cp "$source" "$destination/${source#"$source_root/"}"
    done < <(find "$source_root" -type f ! -name '.tapik-ownership' -print0)
}

normalize_maven_parity() {
    local destination="$PARITY_NORMALIZED/maven"
    mkdir -p "$destination/documentation" "$destination/sources" "$destination/resources"
    copy_external_parity "$PARITY_MAVEN/typescript" "$destination"
    while IFS= read -r -d '' source; do
        local relative="${source#"$PARITY_MAVEN/documentation/"}"
        mkdir -p "$destination/documentation/$(dirname "$relative")"
        cp "$source" "$destination/documentation/$relative"
    done < <(find "$PARITY_MAVEN/documentation" -type f ! -name '.tapik-ownership' -print0)
    while IFS= read -r -d '' source; do
        local relative="${source#"$PARITY_MAVEN/spring/"}"
        local kind="sources"
        case "$relative" in
            META-INF/*) kind="resources" ;;
        esac
        mkdir -p "$destination/$kind/$(dirname "$relative")"
        cp "$source" "$destination/$kind/$relative"
    done < <(find "$PARITY_MAVEN/spring" -type f ! -name '.tapik-ownership' -print0)
}

normalize_gradle_parity() {
    local destination="$PARITY_NORMALIZED/gradle"
    mkdir -p "$destination"
    copy_external_parity "$PARITY_GRADLE_EXTERNAL" "$destination"
    for kind in documentation sources resources; do
        mkdir -p "$destination/$kind"
        while IFS= read -r -d '' source; do
            local relative="${source#"$PARITY_GRADLE/$kind/"}"
            mkdir -p "$destination/$kind/$(dirname "$relative")"
            cp "$source" "$destination/$kind/$relative"
        done < <(find "$PARITY_GRADLE/$kind" -type f ! -name '.tapik-ownership' -print0)
    done
}

normalize_maven_parity
normalize_gradle_parity

for expected in \
    'documentation/Authors.openapi.yml' \
    'documentation/explicit/Authors.json' \
    'sources/com/example/library/contract/authors/AuthorsClient.kt' \
    'sources/com/example/parity/authors/AuthorsHttpClient.kt' \
    'resources/META-INF/tapik/spring/webmvc/com.example.library.contract.authors.AuthorsGeneratedController.properties' \
    'resources/META-INF/tapik/spring/webmvc/com.example.parity.authors.AuthorsController.properties' \
    'sources/com/example/parity/webflux/authors/AuthorsServer.kt' \
    'sources/com/example/parity/authors/AuthorsReactiveServer.kt' \
    'resources/META-INF/tapik/spring/webflux/com.example.parity.webflux.authors.AuthorsGeneratedController.properties' \
    'resources/META-INF/tapik/spring/webflux/com.example.parity.authors.AuthorsReactiveController.properties' \
    'sources/com/example/parity/ktor/authors/AuthorsServer.kt' \
    'sources/com/example/parity/authors/AuthorsKtorHandler.kt' \
    'sources/com/example/parity/ktor/authors/AuthorsClient.kt' \
    'sources/com/example/parity/authors/AuthorsKtorClient.kt' \
    'sources/com/example/parity/webclient/authors/AuthorsClient.kt' \
    'sources/com/example/parity/authors/AuthorsReactiveClient.kt' \
    'sources/com/example/parity/jdk/authors/AuthorsClient.kt' \
    'sources/com/example/parity/authors/AuthorsJdkClient.kt' \
    'external/authors.ts' \
    'external/index.ts'
do
    test -f "$PARITY_NORMALIZED/maven/$expected" || {
        echo "Missing Maven host-parity artifact: $expected" >&2
        exit 1
    }
    test -f "$PARITY_NORMALIZED/gradle/$expected" || {
        echo "Missing Gradle host-parity artifact: $expected" >&2
        exit 1
    }
done

diff -ru "$PARITY_NORMALIZED/maven" "$PARITY_NORMALIZED/gradle"

echo "Gradle verification passed; external consumer log: $LOG"
