/*
 * Copyright (c) 2003-2026 The Apereo Foundation
 *
 * Licensed under the Educational Community License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *             http://opensource.org/licenses/ecl2
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.sakaiproject.e2e.tests;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * The archive of Download All and Upload All: one folder per student, with comments.txt, the
 * submission text and the attachments, and a grades.csv file next to the folders.
 */
final class AssignmentsArchive {

    private final Map<String, byte[]> entries;

    private AssignmentsArchive(Map<String, byte[]> entries) {
        this.entries = entries;
    }

    static AssignmentsArchive read(Path zip) {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipInputStream input = new ZipInputStream(Files.newInputStream(zip))) {
            ZipEntry entry;
            while ((entry = input.getNextEntry()) != null) {
                entries.put(entry.getName(), input.readAllBytes());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return new AssignmentsArchive(entries);
    }

    void write(Path zip) {
        try (ZipOutputStream output = new ZipOutputStream(Files.newOutputStream(zip))) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                output.putNextEntry(new ZipEntry(entry.getKey()));
                output.write(entry.getValue());
                output.closeEntry();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    boolean has(String name) {
        return entries.containsKey(name);
    }

    /** The entry whose name ends with the given text, if there is one. */
    Optional<String> find(String suffix) {
        return entries.keySet().stream().filter(name -> name.endsWith(suffix)).findFirst();
    }

    String text(String name) {
        byte[] content = entries.get(name);
        if (content == null) {
            throw new IllegalArgumentException("No entry " + name + " in " + entries.keySet());
        }
        return new String(content, StandardCharsets.UTF_8);
    }

    /** The folder of a student, such as "HW1/Test, Ann(username)/". */
    String folder(String username) {
        return entries.keySet().stream()
            .filter(name -> name.contains("(" + username + ")/"))
            .map(name -> name.substring(0, name.indexOf("(" + username + ")/") + username.length() + 3))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("No folder for " + username));
    }

    void put(String name, String text) {
        entries.put(name, text.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Sets the grade of a student in grades.csv, whose rows start with the student's display ID.
     * The separator is the server's csv.separator, the first one on the first line.
     */
    void grade(String username, String grade) {
        String csv = find("grades.csv").orElseThrow();
        String[] lines = text(csv).split("\n", -1);
        String separator = String.valueOf(separator(lines[0].replace("\uFEFF", "")));
        boolean found = false;
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].startsWith("\"" + username + "\"" + separator)) {
                List<String> cells = cells(lines[i], separator.charAt(0));
                cells.set(4, "\"" + grade + "\"");
                lines[i] = String.join(separator, cells);
                found = true;
            }
        }
        if (!found) {
            throw new IllegalArgumentException("No row for " + username + " in grades.csv");
        }
        put(csv, String.join("\n", lines));
    }

    /** The first character outside quotes on the first line: the title may hold escaped quotes. */
    private static char separator(String header) {
        boolean quoted = false;
        for (char c : header.toCharArray()) {
            if (c == '"') {
                quoted = !quoted;
            } else if (!quoted) {
                return c;
            }
        }
        throw new IllegalArgumentException("No separator in the first line of grades.csv: " + header);
    }

    /**
     * The cells of a CSV row as they are written, quotes included, split on the separators
     * outside quotes, so that a name such as "Doe, Jr" stays in one cell.
     */
    private static List<String> cells(String row, char separator) {
        List<String> cells = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (char c : row.toCharArray()) {
            if (c == '"') {
                quoted = !quoted;
            }
            if (c == separator && !quoted) {
                cells.add(cell.toString());
                cell.setLength(0);
            } else {
                cell.append(c);
            }
        }
        cells.add(cell.toString());
        return cells;
    }

    /** Writes the comments.txt file of a student. */
    void comment(String username, String comment) {
        put(folder(username) + "comments.txt", comment);
    }
}
