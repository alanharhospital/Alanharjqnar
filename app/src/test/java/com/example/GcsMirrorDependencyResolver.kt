package com.example

import org.robolectric.internal.dependency.DependencyJar
import org.robolectric.internal.dependency.DependencyResolver
import org.robolectric.internal.dependency.MavenDependencyResolver
import java.net.URL
import javax.annotation.Priority

/**
 * Directs Robolectric's runtime SDK fetcher to Google's Maven Central GCS mirror
 * (`https://maven-central.storage-download.googleapis.com/maven2/`) to prevent
 * HTTP 429 rate-limiting from `repo1.maven.org` during local JVM and CI runs.
 */
@Priority(Int.MAX_VALUE)
class GcsMirrorDependencyResolver : DependencyResolver {
    private val delegate: DependencyResolver = run {
        val repoUrl = System.getProperty("robolectric.dependency.repo.url")
            ?.takeIf { it.isNotBlank() }
            ?: "https://maven-central.storage-download.googleapis.com/maven2/"
        val repoId = System.getProperty("robolectric.dependency.repo.id")
            ?.takeIf { it.isNotBlank() }
            ?: "google-maven-central"
        MavenDependencyResolver(repoUrl, repoId, null, null, null, 0)
    }

    override fun getLocalArtifactUrl(dependency: DependencyJar): URL {
        return delegate.getLocalArtifactUrl(dependency)
    }
}
