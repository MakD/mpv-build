// Fork-only (not in edde746/mpv-build): republishes the mpv-android AAR that
// artifacts.json pins (built by .github/workflows/fork-android.yml into one of
// this repository's GitHub releases) to Maven Central as
// io.github.makd:mpv-android, so apps take it with one implementation line.
//
// Run with upstream's wrapper so the Gradle version follows upstream:
//   kotlin/gradlew -p fork/maven-central publishAllPublicationsToStagingRepository -PmpvAndroidVersion=<version>
// The .github/workflows/fork-maven-central.yml workflow does that and then
// publishToMavenCentral. See README.md beside this file.
pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

@Suppress("UNCHECKED_CAST")
val artifacts =
    groovy.json.JsonSlurper()
        .parseText(providers.fileContents(layout.rootDirectory.file("../../artifacts.json")).asText.get())
        as Map<String, Map<String, Map<String, Any>>>
val android = artifacts.getValue("platforms").getValue("android")
@Suppress("UNCHECKED_CAST")
val mpvAndroid = (android.getValue("libraries") as Map<String, Map<String, Any>>).getValue("mpv-android")

// The pinned AAR itself, from the GitHub release artifacts.json names, through an
// Ivy repository (no metadata). The group "pinned" is only this build's handle on it.
dependencyResolutionManagement {
    repositories {
        exclusiveContent {
            forRepository {
                ivy {
                    name = "mpv-build-release"
                    url = uri(mpvAndroid["assetBase"] ?: android.getValue("assetBase"))
                    patternLayout { artifact(mpvAndroid.getValue("asset") as String) }
                    metadataSources { artifact() }
                }
            }
            filter { includeModule("pinned", "mpv-android") }
        }
    }
}

gradle.beforeProject {
    extensions.extraProperties["mpv.aar.key"] = mpvAndroid.getValue("key")
    extensions.extraProperties["mpv.aar.asset"] = mpvAndroid.getValue("asset")
    extensions.extraProperties["mpv.aar.sha256"] = mpvAndroid.getValue("checksum")
    extensions.extraProperties["mpv.aar.release"] =
        ((mpvAndroid["assetBase"] ?: android.getValue("assetBase")) as String).substringAfterLast('/')
}

rootProject.name = "mpv-android"
