package io.github.diovamny.quarkus.inertia.version;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.diovamny.quarkus.inertia.config.InertiaConfig;
import io.vertx.core.Vertx;

/** Covers every DefaultVersionProvider strategy through an isolated classloader. */
class DefaultVersionProviderCoverageUnitTest {

    @TempDir
    Path temp;

    private Vertx vertx;

    @AfterEach
    void tearDown() {
        if (vertx != null) {
            vertx.close();
        }
    }

    private DefaultVersionProvider provider(String strategy, ClassLoader loader) {
        var config = mock(InertiaConfig.class);
        when(config.versionStrategy()).thenReturn(strategy);
        when(config.versionCustom()).thenReturn(Optional.empty());
        return new DefaultVersionProvider(config, loader);
    }

    @Test
    void viteManifestIsHashed() throws Exception {
        var root = Files.createDirectories(temp.resolve("vite"));
        var manifest = root.resolve("META-INF/resources/.vite/manifest.json");
        Files.createDirectories(manifest.getParent());
        Files.writeString(manifest, "{\"app.js\":{\"file\":\"assets/app.js\"}}");

        try (var loader = new URLClassLoader(new URL[] {root.toUri().toURL()}, null)) {
            assertThat(provider("vite-manifest", loader).getVersion())
                .hasSize(64)
                .matches("[0-9a-f]+");
        }
    }

    @Test
    void viteManifestReadFailureFallsBack() throws Exception {
        var loader = new ClassLoader(null) {
            @Override
            public InputStream getResourceAsStream(String name) {
                if (name.endsWith("manifest.json")) {
                    return new InputStream() {
                        @Override
                        public int read() throws IOException {
                            throw new IOException("boom");
                        }
                    };
                }
                return null;
            }
        };

        assertThat(provider("vite-manifest", loader).getVersion()).hasSize(64);
    }

    @Test
    void fileProtocolAssetsAreHashed() throws Exception {
        var root = Files.createDirectories(temp.resolve("assets"));
        var resources = root.resolve("META-INF/resources");
        Files.createDirectories(resources.resolve("nested"));
        Files.writeString(resources.resolve("app.js"), "console.log(1);");
        Files.writeString(resources.resolve("nested/style.css"), "body{}");

        try (var loader = new URLClassLoader(new URL[] {root.toUri().toURL()}, null)) {
            assertThat(provider("sha256", loader).getVersion())
                .hasSize(64)
                .matches("[0-9a-f]+");
            assertThat(provider("auto", loader).getVersion()).hasSize(64);
        }
    }

    @Test
    void jarProtocolAssetsAreHashed() throws Exception {
        var jar = temp.resolve("assets.jar");
        try (OutputStream out = Files.newOutputStream(jar);
             var jarOut = new JarOutputStream(out)) {
            jarOut.putNextEntry(new JarEntry("META-INF/resources/"));
            jarOut.closeEntry();
            jarOut.putNextEntry(new JarEntry("META-INF/resources/jar.txt"));
            jarOut.write("jar-asset".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            jarOut.closeEntry();
        }

        try (var loader = new URLClassLoader(new URL[] {jar.toUri().toURL()}, null)) {
            assertThat(provider("sha256", loader).getVersion())
                .hasSize(64)
                .matches("[0-9a-f]+");
        }
    }

    @Test
    void missingJarFallsBack() throws Exception {
        var missing = temp.resolve("missing.jar").toUri().toURL();
        var jarUrl = new URL("jar:" + missing + "!/META-INF/resources/");
        var loader = new ClassLoader(null) {
            @Override
            public Enumeration<URL> getResources(String name) {
                return java.util.Collections.enumeration(java.util.List.of(jarUrl));
            }
        };

        assertThat(provider("sha256", loader).getVersion()).hasSize(64);
    }

    @Test
    void nonDirectoryResourceFallsBack() throws Exception {
        var file = Files.writeString(temp.resolve("resources-file"), "not-a-directory");
        var url = file.toUri().toURL();
        var loader = new ClassLoader(null) {
            @Override
            public Enumeration<URL> getResources(String name) {
                return java.util.Collections.enumeration(java.util.List.of(url));
            }
        };

        assertThat(provider("sha256", loader).getVersion()).hasSize(64);
    }

    @Test
    void ioFailureDuringResourceScanFallsBack() throws Exception {
        var loader = new ClassLoader(null) {
            @Override
            public Enumeration<URL> getResources(String name) throws IOException {
                throw new IOException("boom");
            }
        };
        assertThat(provider("sha256", loader).getVersion()).hasSize(64);

        var runtimeFailure = new ClassLoader(null) {
            @Override
            public Enumeration<URL> getResources(String name) {
                throw new IllegalStateException("boom");
            }
        };
        assertThat(provider("sha256", runtimeFailure).getVersion()).hasSize(64);
    }

    @Test
    void manifestBuildTimeIsHashed() throws Exception {
        var root = Files.createDirectories(temp.resolve("manifest"));
        var manifest = root.resolve("META-INF/MANIFEST.MF");
        Files.createDirectories(manifest.getParent());
        Files.writeString(manifest, "Manifest-Version: 1.0\nBuild-Time: 2026-01-02T03:04:05Z\n\n");

        try (var loader = new URLClassLoader(new URL[] {root.toUri().toURL()}, null)) {
            assertThat(provider("legacy", loader).getVersion())
                .hasSize(64)
                .matches("[0-9a-f]+");
        }
    }

    @Test
    void blankBuildTimeFallsBackToClassHash() throws Exception {
        var root = Files.createDirectories(temp.resolve("blank-manifest"));
        var manifest = root.resolve("META-INF/MANIFEST.MF");
        Files.createDirectories(manifest.getParent());
        Files.writeString(manifest, "Manifest-Version: 1.0\nBuild-Time:   \n\n");

        try (var loader = new URLClassLoader(new URL[] {root.toUri().toURL()}, null)) {
            assertThat(provider("legacy", loader).getVersion()).hasSize(64);
        }
    }

    @Test
    void unknownStrategyWithoutResourcesUsesClassHash() {
        var loader = new ClassLoader(null) {
        };
        assertThat(provider("unknown", loader).getVersion()).hasSize(64);
    }

    @Test
    void runtimeOverrideIsStoredInTheVertxContext() {
        vertx = Vertx.vertx();
        var provider = provider("custom", new ClassLoader(null) {
        });
        var future = new CompletableFuture<String>();
        vertx.getOrCreateContext().runOnContext(ignored -> {
            provider.setVersion("request-only");
            future.complete(provider.getVersion());
        });

        assertThat(future.orTimeout(10, TimeUnit.SECONDS).join()).isEqualTo("request-only");
        assertThat(provider.getVersion()).hasSize(64);
    }
}
