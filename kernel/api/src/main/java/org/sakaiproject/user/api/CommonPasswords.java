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
package org.sakaiproject.user.api;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Set;
import java.util.stream.Collectors;

/** Whole-password blocklist for local Sakai credentials. */
public final class CommonPasswords {
    private static final Set<String> BLOCKLIST = load();

    private CommonPasswords() {
    }

    private static Set<String> load() {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                CommonPasswords.class.getResourceAsStream("common-passwords.sha256"), StandardCharsets.UTF_8))) {
            Set<String> entries = reader.lines().filter(line -> !line.startsWith("#")).collect(Collectors.toUnmodifiableSet());
            if (entries.size() != 1000) {
                throw new IllegalStateException("Incomplete common password blocklist");
            }
            return entries;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static boolean isBlocked(String password) {
        // Match the trimming done by User.checkPassword.
        if (password == null) {
            return false;
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(password.trim().getBytes(StandardCharsets.UTF_8));
            return BLOCKLIST.contains(HexFormat.of().formatHex(digest));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static void requireAllowed(String password) {
        if (isBlocked(password)) {
            throw new IllegalArgumentException("Choose a less common password.");
        }
    }
}
