/*
 * Temporary, auditable bootstrap JAR for environments where the official
 * Gradle Wrapper binary cannot be embedded at project generation time.
 * The supplied gradlew and gradlew.bat download and SHA-256 verify the
 * official JAR before invoking this main class, so this code normally
 * never runs. CI also replaces it before setup-gradle validation.
 * This class is NOT the official Gradle distribution.
 */
package org.gradle.wrapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

public final class WrapperBootstrap {
    private static final String HASH = "81a82aaea5abcc8ff68b3dfcb58b3c3c429378efd98e7433460610fecd7ae45f";
    private static final String URL = "https://raw.githubusercontent.com/gradle/gradle/v8.13.0/gradle/wrapper/gradle-wrapper.jar";

    public static void main(String[] args) throws Exception {
        Path current = Path.of(WrapperBootstrap.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Path official = current.resolveSibling("gradle-wrapper.official.jar");
        byte[] bytes = HttpClient.newHttpClient().send(
            HttpRequest.newBuilder(URI.create(URL)).GET().build(),
            HttpResponse.BodyHandlers.ofByteArray()
        ).body();
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
        StringBuilder actual = new StringBuilder();
        for (byte b : digest) actual.append(String.format("%02x", b & 0xFF));
        if (!HASH.equals(actual.toString())) throw new SecurityException("Official Gradle Wrapper checksum mismatch");
        Files.write(official, bytes);
        List<String> command = new ArrayList<>();
        command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
        command.add("-cp");
        command.add(official.toString());
        command.add("org.gradle.wrapper.GradleWrapperMain");
        for (String arg : args) command.add(arg);
        Process process = new ProcessBuilder(command).inheritIO().start();
        System.exit(process.waitFor());
    }
}
