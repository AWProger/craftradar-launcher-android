package ru.craftradar.mobile.profile;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;

/** Local build profiles. The directory must be private to this application. */
public final class ProfileStore {
    private final Path directory;

    public ProfileStore(File directory) {
        this.directory = directory.toPath();
    }

    public static final class Profile {
        public final String id;
        public final String name;
        public final String minecraftVersion;
        public final String loader;
        private final long createdAt;

        private Profile(String id, String name, String minecraftVersion, String loader, long createdAt) {
            this.id = id;
            this.name = name;
            this.minecraftVersion = minecraftVersion;
            this.loader = loader;
            this.createdAt = createdAt;
        }
    }

    public Profile create(String name) throws IOException {
        String title = name == null ? "" : name.trim();
        if (title.isEmpty() || title.codePointCount(0, title.length()) > 48
                || title.codePoints().allMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c))
                || title.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Введите название сборки длиной от 1 до 48 символов в одну строку.");
        }
        Profile profile = new Profile(UUID.randomUUID().toString(), title, "1.21.11", "Fabric",
                System.currentTimeMillis());
        Properties record = new Properties();
        record.setProperty("name", profile.name);
        record.setProperty("minecraft", profile.minecraftVersion);
        record.setProperty("loader", profile.loader);
        record.setProperty("createdAt", Long.toString(profile.createdAt));

        Files.createDirectories(directory);
        Path target = directory.resolve(profile.id + ".profile");
        Path pending = Files.createTempFile(directory, ".pending-", ".tmp");
        try {
            try (FileOutputStream stream = new FileOutputStream(pending.toFile())) {
                record.store(stream, null);
                stream.getFD().sync();
            }
            Files.move(pending, target, StandardCopyOption.ATOMIC_MOVE);
            return profile;
        } finally {
            Files.deleteIfExists(pending);
        }
    }

    public List<Profile> list() throws IOException {
        Files.createDirectories(directory);
        List<Profile> profiles = new ArrayList<>();
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(directory, "*.profile")) {
            for (Path entry : entries) {
                String filename = entry.getFileName().toString();
                String id = filename.substring(0, filename.length() - ".profile".length());
                Properties record = new Properties();
                try (InputStream stream = Files.newInputStream(entry)) {
                    record.load(stream);
                    profiles.add(new Profile(id, required(record, "name"), required(record, "minecraft"),
                            required(record, "loader"), Long.parseLong(required(record, "createdAt"))));
                } catch (IllegalArgumentException ex) {
                    throw new IOException("Повреждён профиль сборки " + id, ex);
                }
            }
        }
        profiles.sort((first, second) -> {
            int byDate = Long.compare(second.createdAt, first.createdAt);
            return byDate != 0 ? byDate : first.id.compareTo(second.id);
        });
        return profiles;
    }

    private static String required(Properties record, String key) throws IOException {
        String value = record.getProperty(key);
        if (value == null || value.isEmpty()) {
            throw new IOException("В профиле отсутствует поле " + key);
        }
        return value;
    }
}
