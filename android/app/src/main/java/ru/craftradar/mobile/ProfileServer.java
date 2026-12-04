package ru.craftradar.mobile;

import org.json.JSONObject;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.IDN;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

/** A chosen catalog server for future profile exports. Never opens the game's server list. */
final class ProfileServer {
    final String name;
    final String address;

    private ProfileServer(String name, String address) {
        this.name = name;
        this.address = address;
    }

    static String catalogStatus(JSONObject row) {
        if (!(row.opt("checked_at") instanceof String) || row.optString("checked_at").trim().isEmpty()
                || !(row.opt("online") instanceof Boolean)) return "";
        if (row.optBoolean("stale")) return "Данные устарели";
        if (!row.optBoolean("online")) return "Не в сети";
        JSONObject players = row.optJSONObject("players");
        int count = players == null ? -1 : players.optInt("online", -1);
        int max = players == null ? -1 : players.optInt("max", -1);
        if (count < 0) return "В сети";
        return "Онлайн " + count + (max > 0 ? " / " + max : "");
    }

    static ProfileServer fromCatalog(JSONObject row) {
        if (row == null || !("java".equals(row.optString("platform")) || "both".equals(row.optString("platform")))) return null;
        JSONObject address = row.optJSONObject("address");
        if (address == null || !(address.opt("host") instanceof String)) return null;
        String host = address.optString("host").trim();
        int port = address.optInt("port", 0);
        if (port < 1 || port > 65535 || host.isEmpty() || host.length() > 253) return null;
        try {
            if (host.indexOf(':') >= 0) {
                if (host.startsWith("[") && host.endsWith("]")) host = host.substring(1, host.length() - 1);
                if (!host.matches("[0-9a-fA-F:.]+")) return null;
                host = URI.create("http://[" + host + "]").getHost();
                if (host == null) return null;
                if (!host.startsWith("[")) host = "[" + host + "]";
            } else host = IDN.toASCII(host, IDN.USE_STD3_ASCII_RULES);
        } catch (IllegalArgumentException invalid) {
            return null;
        }
        String name = row.optString("name", "").replaceAll("\\p{Cntrl}", "").trim();
        if (name.isEmpty()) name = host;
        if (name.codePointCount(0, name.length()) > 128) name = name.substring(0, name.offsetByCodePoints(0, 128));
        return new ProfileServer(name, port == 25565 ? host : host + ":" + port);
    }

    private static Path selection(File files, String profileId) {
        return files.toPath().resolve("instances").resolve(UUID.fromString(profileId).toString()).resolve("catalog-server.bin");
    }

    void save(File files, String profileId) throws IOException {
        Path target = selection(files, profileId);
        Files.createDirectories(target.getParent());
        Path tmp = Files.createTempFile(target.getParent(), ".catalog-server-", ".tmp");
        try {
            try (DataOutputStream out = new DataOutputStream(Files.newOutputStream(tmp))) {
                out.writeUTF(name);
                out.writeUTF(address);
            }
            Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    static ProfileServer load(File files, String profileId) throws IOException {
        try (DataInputStream in = new DataInputStream(Files.newInputStream(selection(files, profileId)))) {
            return new ProfileServer(in.readUTF(), in.readUTF());
        } catch (NoSuchFileException missing) {
            return null;
        }
    }

    static void clear(File files, String profileId) throws IOException {
        Files.deleteIfExists(selection(files, profileId));
    }

    void writeNbt(OutputStream destination) throws IOException {
        // Named root compound, list of one compound, two string tags. Java Edition servers.dat
        // uses uncompressed big-endian NBT; the enclosing modpack ZIP handles packaging.
        DataOutputStream nbt = new DataOutputStream(destination);
        nbt.writeByte(10);
        nbt.writeUTF("");
        nbt.writeByte(9);
        nbt.writeUTF("servers");
        nbt.writeByte(10);
        nbt.writeInt(1);
        nbt.writeByte(8);
        nbt.writeUTF("name");
        nbt.writeUTF(name);
        nbt.writeByte(8);
        nbt.writeUTF("ip");
        nbt.writeUTF(address);
        nbt.writeByte(0);
        nbt.writeByte(0);
    }
}
