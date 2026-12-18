/*****************************************************************************
 * Copyright (c) 2026 Contributors to the Eclipse Foundation
 *
 * See the NOTICE file(s) distributed with this work for additional
 * information regarding copyright ownership.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v. 2.0 which is available at
 * https://www.eclipse.org/legal/epl-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0
 *****************************************************************************/
package ee.jakarta.tck.ai.agent;

import com.sun.tdk.signaturetest.SignatureTest;
import jakarta.ai.agent.Agent;
import jakarta.enterprise.context.NormalScope;
import jakarta.enterprise.util.AnnotationLiteral;
import org.jboss.arquillian.container.test.api.Deployment;
import org.jboss.arquillian.junit5.ArquillianExtension;
import org.jboss.shrinkwrap.api.Archive;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.asset.ByteArrayAsset;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.jboss.shrinkwrap.api.spec.WebArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.FileSystemNotFoundException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarInputStream;
import java.util.jar.JarOutputStream;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies that the {@code jakarta.ai.agent} API the implementation provides to
 * applications matches the signature file shipped in the TCK, using the Jakarta
 * TCK signature test engine.
 *
 * <p>Like every other test, this one deploys to the implementation and runs
 * inside it. The engine examines the jar or directory the application loads
 * {@link Agent} from, which is the API jar the runtime ships or the
 * implementation jar if it bundles the API. A jar the runtime reports under a
 * URL that is not a file system path, such as a virtual file system URL for a
 * jar inside the deployment, is read through that URL and copied into a
 * temporary jar for the engine. The deployment carries the signature file and
 * the engine itself, both taken from the test client's class path.
 *
 * <p>The check is strict in both directions. A removed, changed <em>or
 * added</em> public class or member fails it, and so does any class in a
 * subpackage of {@code jakarta.ai.agent}, since the API has none. JDK types are
 * resolved at the Java SE {@value #JAVA_SE_RELEASE} level, the baseline the
 * signature file was recorded against, so the result does not depend on which
 * newer JDK runs the implementation.
 */
@ExtendWith(ArquillianExtension.class)
public class SignatureTests {

    static final String PACKAGE = "jakarta.ai.agent";
    static final String SIGNATURE_RESOURCE = "ee/jakarta/tck/ai/agent/jakarta.ai.agent.sig_1.0";
    static final int JAVA_SE_RELEASE = 17;

    /**
     * The engine's own classes and the Java SE API data it resolves JDK types
     * from.
     */
    private static final String[] ENGINE_ENTRIES = {"com/sun/tdk/", "META-INF/sigtest"};

    @Deployment
    public static Archive<?> createDeployment() {
        return ShrinkWrap.create(WebArchive.class, "signature.war")
                .addAsLibrary(signatureEngine())
                .addAsResource(SIGNATURE_RESOURCE);
    }

    /**
     * The {@code jakarta.ai.agent} API the implementation provides matches the
     * recorded signature file.
     *
     * <p>Specification section {@code programming-model}.
     */
    @Test
    public void apiMatchesRecordedSignature() throws IOException, URISyntaxException {
        Path signatureFile = Files.createTempFile("jakarta.ai.agent", ".sig");
        // A list, because each location below that is not a file system path
        // gets its own temporary jar. Usually only the API's is copied, but the
        // CDI API can come from the deployment as well.
        List<Path> copies = new ArrayList<>();
        try {
            try (InputStream in = SignatureTests.class.getClassLoader().getResourceAsStream(SIGNATURE_RESOURCE)) {
                assertNotNull(in, "Signature file " + SIGNATURE_RESOURCE + " is missing from the deployment");
                Files.copy(in, signatureFile, StandardCopyOption.REPLACE_EXISTING);
            }
            URI apiLocation = locationOf(Agent.class);
            // The CDI types the API extends and is annotated with must be
            // resolvable too.
            String classpath = Stream.of(
                            apiLocation, locationOf(NormalScope.class), locationOf(AnnotationLiteral.class))
                    .distinct()
                    .map(location -> fileSystemPath(location, copies))
                    .map(Path::toString)
                    .collect(Collectors.joining(File.pathSeparator));

            String[] args = {
                "-Static",
                "-FileName",
                signatureFile.toString(),
                "-Package",
                PACKAGE,
                "-BootCP",
                Integer.toString(JAVA_SE_RELEASE),
                "-Classpath",
                classpath
            };
            StringWriter report = new StringWriter();
            SignatureTest test = new SignatureTest();
            test.run(args, new PrintWriter(report, true), null);

            assertTrue(
                    test.isPassed(),
                    () -> PACKAGE + " at " + apiLocation + " differs from the recorded signature file:"
                            + System.lineSeparator() + report);
        } finally {
            Files.deleteIfExists(signatureFile);
            for (Path copy : copies) {
                Files.deleteIfExists(copy);
            }
        }
    }

    /**
     * Repackages the signature test engine from the jar it was loaded from on
     * the test client: its own classes and the Java SE API data they read, not
     * the Maven plugin layer the same jar carries.
     */
    private static JavaArchive signatureEngine() {
        JavaArchive engine = ShrinkWrap.create(JavaArchive.class, "sigtest.jar");
        try (JarFile jar = new JarFile(Path.of(locationOf(SignatureTest.class)).toFile())) {
            Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                if (entry.isDirectory() || Stream.of(ENGINE_ENTRIES).noneMatch(entry.getName()::startsWith)) {
                    continue;
                }
                try (InputStream in = jar.getInputStream(entry)) {
                    engine.add(new ByteArrayAsset(in.readAllBytes()), entry.getName());
                }
            }
        } catch (IOException | URISyntaxException e) {
            throw new IllegalStateException("Cannot repackage the signature test engine for deployment", e);
        }
        return engine;
    }

    /**
     * The jar or directory a class was loaded from. A server may report the
     * code source as a {@code jar:} URL, and the engine reads the file behind
     * it.
     */
    private static URI locationOf(Class<?> type) throws URISyntaxException {
        URI location = type.getProtectionDomain().getCodeSource().getLocation().toURI();
        if ("jar".equals(location.getScheme())) {
            String inner = location.getSchemeSpecificPart();
            int separator = inner.indexOf("!/");
            location = URI.create(separator == -1 ? inner : inner.substring(0, separator));
        }
        return location;
    }

    /**
     * A file system path the engine can read for a code source location. A
     * location with no file system path, such as a virtual file system URL for
     * a jar inside the deployment, is copied into a temporary jar, which is
     * added to {@code copies} for the caller to delete.
     */
    private static Path fileSystemPath(URI location, List<Path> copies) {
        try {
            return Path.of(location);
        } catch (FileSystemNotFoundException | IllegalArgumentException e) {
            // Not a file system path: copy it through its URL below.
        }
        try {
            Path copy = Files.createTempFile("jakarta.ai.agent", ".jar");
            copies.add(copy);
            copyJar(location, copy);
            return copy;
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("Cannot read the classes at " + location + " through its URL", e);
        }
    }

    /**
     * Copies the jar a URL serves into {@code copy}, entry by entry, because a
     * virtual file system may stream the jar's entries rather than its bytes.
     */
    private static void copyJar(URI location, Path copy) throws IOException {
        int files = 0;
        try (InputStream in = location.toURL().openStream();
                JarInputStream source = in instanceof JarInputStream stream ? stream : new JarInputStream(in);
                JarOutputStream target = new JarOutputStream(Files.newOutputStream(copy))) {
            for (JarEntry entry = source.getNextJarEntry(); entry != null; entry = source.getNextJarEntry()) {
                if (!entry.isDirectory()) {
                    target.putNextEntry(new JarEntry(entry.getName()));
                    source.transferTo(target);
                    target.closeEntry();
                    files++;
                }
            }
        }
        if (files == 0) {
            throw new IOException(location + " is not a jar readable through its URL");
        }
    }
}
