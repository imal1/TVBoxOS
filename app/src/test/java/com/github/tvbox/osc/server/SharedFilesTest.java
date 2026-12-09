package com.github.tvbox.osc.server;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;

public class SharedFilesTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();

    @Test public void listsRootAndResolvesNestedFilesWithinShare() throws Exception {
        File root = temp.newFolder("shared").getCanonicalFile();
        SharedFiles share = new SharedFiles(root);
        assertEquals(root, share.directory(""));
        assertEquals(new File(root, "海报/cover.jpg"), share.child("海报/cover.jpg"));
    }

    @Test public void rejectsWholeArchiveWhenALaterDestinationIsOutsideShare() throws Exception {
        File root = temp.newFolder("shared");
        File outside = temp.newFolder("private");
        Files.createSymbolicLink(new File(root, "posters").toPath(), outside.toPath());
        File config = new File(root, "config.json");
        Files.writeString(config.toPath(), "原配置");
        File archive = sampleArchive();

        assertThrows(IllegalArgumentException.class, () -> RemoteServer.unzip(archive, root));
        assertEquals("原配置", Files.readString(config.toPath()));
        assertFalse(new File(outside, "sample.txt").exists());
    }

    @Test public void extractsValidatedArchiveIncludingNestedFiles() throws Exception {
        File root = temp.newFolder("shared");
        RemoteServer.unzip(sampleArchive(), root);
        assertEquals("新内容", Files.readString(new File(root, "config.json").toPath()));
        assertEquals("新内容", Files.readString(new File(root, "posters/sample.txt").toPath()));
    }

    private File sampleArchive() throws IOException {
        File archive = temp.newFile("share.zip");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(archive.toPath()))) {
            for (String name : new String[]{"config.json", "posters/sample.txt"}) {
                out.putNextEntry(new ZipEntry(name));
                out.write("新内容".getBytes(StandardCharsets.UTF_8));
                out.closeEntry();
            }
        }
        return archive;
    }

    @Test public void mutationsRequireAChildAndCannotAddressBackupDirectory() throws Exception {
        File root = temp.newFolder("shared");
        File backups = temp.newFolder("backups");
        SharedFiles share = new SharedFiles(root);
        assertThrows(IllegalArgumentException.class, () -> share.child(""));
        assertThrows(IllegalArgumentException.class, () -> share.child("."));
        assertThrows(IllegalArgumentException.class, () -> share.child(backups.getAbsolutePath()));
        assertThrows(IllegalArgumentException.class, () -> share.child("../backups"));
    }
}
