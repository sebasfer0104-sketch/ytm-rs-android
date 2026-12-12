package io.github.lukitazr.ytmrs;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * The downloaded songs, in the device's music library.
 *
 * Android 10 and later give an app no free access to the shared storage, so the songs
 * are written where the app may write (its own folder) and a copy is published here:
 * that copy is what the music player, the files app and anything else sees.
 */
final class Media {
    private Media() {}

    /** The file's name in the library: its own name, without the folder. */
    private static String nameOf(String path) {
        String n = new File(path).getName();
        return n.isEmpty() ? "ytm-rs" : n;
    }

    /** The kind of audio the file holds, from its extension. */
    private static String mimeOf(String path) {
        String n = nameOf(path).toLowerCase();
        if (n.endsWith(".m4a")) return "audio/mp4";
        if (n.endsWith(".opus")) return "audio/ogg";
        if (n.endsWith(".webm")) return "audio/webm";
        if (n.endsWith(".mp3")) return "audio/mpeg";
        return "audio/*";
    }

    /**
     * Copy the file into the music library. A file of that name already there is
     * replaced, not joined.
     *
     * @return the URI it was published at, or null when it couldn't be.
     */
    static Uri publish(Context c, String path) {
        File src = new File(path);
        if (!src.isFile()) return null;
        ContentResolver cr = c.getContentResolver();
        Uri collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        String name = nameOf(path);
        // The copy already there is dropped first: the library would otherwise keep
        // both the old file and the new one.
        try {
            cr.delete(collection, MediaStore.Audio.Media.DISPLAY_NAME + " = ?", new String[]{name});
        } catch (Exception e) {
            // The library says no; the copy is written anyway.
        }
        ContentValues v = new ContentValues();
        v.put(MediaStore.Audio.Media.DISPLAY_NAME, name);
        v.put(MediaStore.Audio.Media.MIME_TYPE, mimeOf(path));
        v.put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/Descargas");
        // Pending: the file isn't in the library until the bytes are all written.
        v.put(MediaStore.Audio.Media.IS_PENDING, 1);
        Uri item = cr.insert(collection, v);
        if (item == null) return null;
        try (InputStream in = new FileInputStream(src)) {
            OutputStream out = cr.openOutputStream(item);
            if (out == null) {
                cr.delete(item, null, null);
                return null;
            }
            try (OutputStream sink = out) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) sink.write(buf, 0, n);
                sink.flush();
            }
        } catch (Exception e) {
            cr.delete(item, null, null);
            return null;
        }
        v.clear();
        v.put(MediaStore.Audio.Media.IS_PENDING, 0);
        cr.update(item, v, null, null);
        return item;
    }

    /** Publish the song and hand it to whatever app opens that kind of audio. */
    static void open(Context c, String path) {
        Uri item = publish(c, path);
        if (item == null) return;
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(item, mimeOf(path));
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(i);
        } catch (Exception e) {
            // No app on the device takes it.
        }
    }
}
