// SPDX-License-Identifier: MIT-0
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.lang.model.SourceVersion;

class RenameProject {
  private static final String BASE_PACKAGE = "dev.tifo.service";
  private static final String COORDINATES =
      "  <groupId>dev.tifo</groupId>\n  <artifactId>service</artifactId>";

  private record Change(Path original, Path destination, String before, String after) {}

  public static void main(String[] args) {
    try {
      rename(args);
    } catch (IOException | InterruptedException | IllegalArgumentException failure) {
      System.err.println(failure.getMessage());
      System.exit(1);
    }
  }

  private static void rename(String[] args) throws IOException, InterruptedException {
    if (args.length != 3
        || !qualifiedName(args[0])
        || !qualifiedName(args[2])
        || !args[1].matches("[a-z][a-z0-9]*(?:-[a-z0-9]+)*")) {
      throw new IllegalArgumentException(
          "Usage: java tools/RenameProject.java com.acme orders-api com.acme.orders");
    }
    Process git =
        new ProcessBuilder("git", "status", "--porcelain", "--untracked-files=all")
            .redirectError(ProcessBuilder.Redirect.INHERIT)
            .start();
    String status = new String(git.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    if (git.waitFor() != 0 || !status.isEmpty()) {
      throw new IllegalArgumentException("Start from a clean Git checkout at the project root.");
    }
    Path pom = Path.of("pom.xml");
    String original = Files.readString(pom);
    if (!original.contains(COORDINATES)) {
      throw new IllegalArgumentException("The starter Maven coordinates are missing.");
    }
    List<Change> changes = new ArrayList<>();
    changes.add(
        new Change(
            pom,
            pom,
            original,
            original.replace(
                COORDINATES,
                "  <groupId>"
                    + args[0]
                    + "</groupId>\n  <artifactId>"
                    + args[1]
                    + "</artifactId>")));
    for (String sourceSet : List.of("main", "test")) {
      Path root = Path.of("src", sourceSet, "java");
      Path from = root.resolve(BASE_PACKAGE.replace('.', '/'));
      Path to = root.resolve(args[2].replace('.', '/'));
      if (!Files.isDirectory(from) || (!from.equals(to) && Files.exists(to))) {
        throw new IllegalArgumentException(
            "Starter package is missing or the destination already exists: " + to);
      }
      try (var files = Files.list(from)) {
        for (Path file : files.sorted().toList()) {
          if (!Files.isRegularFile(file) || !file.toString().endsWith(".java")) {
            throw new IllegalArgumentException("Unexpected entry in starter package: " + file);
          }
          String before = Files.readString(file);
          changes.add(
              new Change(
                  file,
                  to.resolve(file.getFileName()),
                  before,
                  before.replace(BASE_PACKAGE, args[2])));
        }
      }
    }

    List<Change> started = new ArrayList<>();
    try {
      for (Change change : changes) {
        Files.createDirectories(
            change.destination().getParent() == null
                ? Path.of(".")
                : change.destination().getParent());
        if (change.original().equals(change.destination())) {
          started.add(change);
          Files.writeString(change.destination(), change.after());
        } else {
          Files.createFile(change.destination());
          started.add(change);
          Files.writeString(change.destination(), change.after());
          Files.delete(change.original());
        }
      }
    } catch (IOException failure) {
      for (Change change : started.reversed()) {
        try {
          Files.writeString(change.original(), change.before());
          if (!change.original().equals(change.destination())) {
            Files.deleteIfExists(change.destination());
          }
        } catch (IOException rollback) {
          throw new IOException(
              "Rename rollback failed. Review git status before continuing.", rollback);
        }
      }
      throw failure;
    }
    System.out.println("Project renamed. Review git diff and run ./mvnw clean verify.");
  }

  private static boolean qualifiedName(String value) {
    return value.matches("[a-z][a-z0-9]*(?:\\.[a-z][a-z0-9]*)+") && SourceVersion.isName(value);
  }
}
