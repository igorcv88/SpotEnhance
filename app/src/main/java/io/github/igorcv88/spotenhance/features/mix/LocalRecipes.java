package io.github.igorcv88.spotenhance.features.mix;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Properties;
import java.util.function.Supplier;

/** Transitions of pairs with a local track, by the playlist item they start from. Kept on the phone only. */
final class LocalRecipes {
    private final Supplier<File> location;
    private Properties recipes;
    private int version;

    /** @param location the file, or null while it is not known yet */
    LocalRecipes(Supplier<File> location) {
        this.location = location;
    }

    /** Returns the encoded transition, or null. */
    synchronized String get(String itemId) {
        if (itemId == null) return null;
        try {
            return load().getProperty(itemId);
        } catch (IOException unreadable) {
            return null;
        }
    }

    synchronized boolean isEmpty() {
        try {
            return load().isEmpty();
        } catch (IOException unreadable) {
            return true;
        }
    }

    /** Changes with every stored change. */
    synchronized int version() {
        return version;
    }

    synchronized void put(String itemId, String recipe) throws IOException {
        Properties changed = copy();
        changed.setProperty(itemId, recipe);
        store(changed);
    }

    synchronized void remove(String itemId) throws IOException {
        if (itemId == null || !load().containsKey(itemId)) return;
        Properties changed = copy();
        changed.remove(itemId);
        store(changed);
    }

    private Properties copy() throws IOException {
        Properties copy = new Properties();
        copy.putAll(load());
        return copy;
    }

    private Properties load() throws IOException {
        if (recipes != null) return recipes;
        File file = file();
        Properties loaded = new Properties();
        if (file.exists()) {
            try (InputStream in = Files.newInputStream(file.toPath())) {
                loaded.load(in);
            } catch (IllegalArgumentException damaged) {
                throw new IOException(damaged);
            }
        }
        recipes = loaded;
        return loaded;
    }

    /** Writes a new file and then swaps it in, so a crash never leaves half a file. */
    private void store(Properties changed) throws IOException {
        File file = file();
        File next = new File(file.getPath() + ".new");
        try (OutputStream out = Files.newOutputStream(next.toPath())) {
            changed.store(out, null);
        }
        Files.move(next.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        recipes = changed;
        version++;
    }

    private File file() throws IOException {
        File file = location.get();
        if (file == null) throw new IOException("no app context yet");
        return file;
    }
}
