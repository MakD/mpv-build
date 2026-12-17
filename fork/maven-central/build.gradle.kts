// io.github.makd:mpv-android on Maven Central: the mpv-android AAR artifacts.json
// pins, republished byte for byte (its sha256 is checked against artifacts.json
// first), with a sources jar and a POM that say where its full source is.
//
// The AAR holds the JNI glue and its Kotlin API (com.edde746.mpv), libmpv, FFmpeg,
// libass with fontconfig and libc++_shared.so for every ABI, and each component's
// licence text under assets/licenses/. The whole is GPL-3.0.
import java.security.MessageDigest

plugins {
    base
    id("com.vanniktech.maven.publish.base") version "0.37.0"
}

val repoRoot = rootDir.resolve("../..")
val repositoryUrl =
    providers.gradleProperty("repositoryUrl").getOrElse("https://github.com/MakD/mpv-build")
val sourceCommit = providers.gradleProperty("sourceCommit").getOrElse("HEAD")
val publishedVersion =
    providers.gradleProperty("mpvAndroidVersion").orNull
        ?: throw GradleException("Pass the version: -PmpvAndroidVersion=<version>")
val key = project.extra["mpv.aar.key"] as String
val aarSha256 = project.extra["mpv.aar.sha256"] as String
val aarAsset = project.extra["mpv.aar.asset"] as String
val aarRelease = project.extra["mpv.aar.release"] as String
// The tag the workflow puts on the source commit for this version.
val sourceTag = "maven/v$publishedVersion"

// Not the published group: Gradle would take io.github.makd:mpv-android for this project itself.
group = "build.local"
version = publishedVersion

// The Kotlin standard library the AAR's Kotlin API was compiled against: upstream's pin.
val kotlinVersion =
    Regex("""(?m)^kotlin\s*=\s*"([^"]+)"""")
        .find(repoRoot.resolve("kotlin/gradle/libs.versions.toml").readText())
        ?.groupValues
        ?.get(1) ?: throw GradleException("No kotlin version in kotlin/gradle/libs.versions.toml")

val pinned =
    configurations.create("pinnedAar") {
        isCanBeConsumed = false
        isTransitive = false
    }

dependencies { pinned("pinned:mpv-android:$key@aar") }

/** Copies the resolved [aar] to [output] when its sha256 is [sha256], else fails. */
abstract class VerifyAar : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val aar: ConfigurableFileCollection

    @get:Input abstract val sha256: Property<String>

    @get:Input abstract val asset: Property<String>

    @get:OutputFile abstract val output: RegularFileProperty

    @TaskAction
    fun verify() {
        val file = aar.singleFile
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        if (actual != sha256.get()) {
            throw GradleException("${asset.get()}: sha256 $actual, but artifacts.json pins ${sha256.get()}")
        }
        file.copyTo(output.get().asFile, overwrite = true)
    }
}

val verifyAar =
    tasks.register<VerifyAar>("verifyAar") {
        description = "Checks the pinned mpv-android AAR against artifacts.json's sha256."
        group = "verification"
        aar.from(pinned)
        sha256.set(aarSha256)
        asset.set(aarAsset)
        output.set(layout.buildDirectory.file("aar/mpv-android-$publishedVersion.aar"))
    }

tasks.named("assemble") { dependsOn(verifyAar) }

// Where the corresponding source is, for the GPL: written into the sources jar.
val sourceNotice =
    tasks.register("sourceNotice") {
        val out = layout.buildDirectory.file("source-notice/SOURCE.md")
        val text =
            """
            # Source of io.github.makd:mpv-android:$publishedVersion

            This AAR is free software under the GNU General Public License version 3
            (LICENSE beside this file). It is the build of MakD/mpv-build, a fork of
            https://github.com/edde746/mpv-build, with build key $key, published
            unchanged from the GitHub release $aarRelease of that repository
            (asset $aarAsset, sha256 $aarSha256).

            Its complete corresponding source is the repository
            $repositoryUrl
            at commit $sourceCommit (tag $sourceTag). That tree holds the build
            scripts, the patches applied to each component, and versions.json, which
            pins every component's upstream source (mpv, FFmpeg, libass, fontconfig,
            expat and the rest) by commit or by archive with its sha256.
            platforms/android/lib/src/main, the JNI glue and Kotlin API, is also
            included in this jar.

            To rebuild it, see platforms/android in that tree and docs/ there; the
            workflow .github/workflows/fork-android.yml shows the exact steps CI ran.
            Each bundled component's licence text is in the AAR under assets/licenses/.
            """.trimIndent() + "\n"
        inputs.property("text", text)
        outputs.file(out)
        doLast { out.get().asFile.apply { parentFile.mkdirs() }.writeText(text) }
    }

val sourcesJar =
    tasks.register<Jar>("sourcesJar") {
        archiveBaseName.set("mpv-android")
        archiveClassifier.set("sources")
        from(repoRoot.resolve("platforms/android/lib/src/main"))
        from(repoRoot.resolve("LICENSE"))
        from(repoRoot.resolve("platforms/android/lib/NOTICE"))
        from(sourceNotice)
    }

// Maven Central asks for a javadoc jar beside an AAR; this one only points to the source.
val javadocJar =
    tasks.register<Jar>("javadocJar") {
        archiveBaseName.set("mpv-android")
        archiveClassifier.set("javadoc")
        from(repoRoot.resolve("LICENSE"))
        from(sourceNotice)
    }

publishing {
    publications.register<MavenPublication>("maven") {
        groupId = providers.gradleProperty("mavenCentral.groupId").get()
        artifactId = providers.gradleProperty("mavenCentral.artifactId").get()
        version = publishedVersion
        artifact(verifyAar.flatMap { it.output }) { extension = "aar" }
        artifact(sourcesJar)
        artifact(javadocJar)
        pom {
            packaging = "aar"
            // Its Kotlin API needs the standard library; the AAR names nothing else.
            withXml {
                asNode().appendNode("dependencies").appendNode("dependency").apply {
                    appendNode("groupId", "org.jetbrains.kotlin")
                    appendNode("artifactId", "kotlin-stdlib")
                    appendNode("version", kotlinVersion)
                    appendNode("scope", "compile")
                }
            }
        }
    }
    repositories {
        // `publishAllPublicationsToStagingRepository`: the exact files a release
        // sends to Central, in build/staging-repo, to inspect first.
        maven {
            name = "staging"
            url = uri(layout.buildDirectory.dir("staging-repo"))
        }
    }
}

mavenPublishing {
    // Same as MakD/libmpv-android: the Central Portal, released without a manual step.
    publishToMavenCentral(automaticRelease = true)
    // A release signs every file; without a key (a local run) nothing is.
    if (providers.gradleProperty("signingInMemoryKey").isPresent) {
        signAllPublications()
    }
    pom {
        name.set("mpv-android")
        description.set(
            "libmpv for Android from MakD/mpv-build (edde746/mpv-build with fontconfig for " +
                "libass): libmpv, FFmpeg and their JNI glue (com.edde746.mpv) for every ABI. " +
                "Build key $key, source tag $sourceTag."
        )
        url.set(repositoryUrl)
        inceptionYear.set("2026")
        licenses {
            license {
                name.set("GPL-3.0-only")
                url.set("https://www.gnu.org/licenses/gpl-3.0.txt")
                distribution.set("repo")
            }
        }
        developers {
            developer {
                id.set("MakD")
                name.set("MORPHi")
                email.set("MakD@users.noreply.github.com")
            }
            developer {
                id.set("edde746")
                name.set("edde746")
                url.set("https://github.com/edde746")
            }
        }
        scm {
            url.set("$repositoryUrl/tree/$sourceTag")
            connection.set("scm:git:$repositoryUrl.git")
            developerConnection.set("scm:git:ssh://git@github.com/${repositoryUrl.removePrefix("https://github.com/")}.git")
            tag.set(sourceTag)
        }
        issueManagement {
            system.set("GitHub")
            url.set("$repositoryUrl/issues")
        }
    }
}
