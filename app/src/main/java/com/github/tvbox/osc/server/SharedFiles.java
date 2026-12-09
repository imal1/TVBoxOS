package com.github.tvbox.osc.server;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;

/** Resolves relative paths sent by the file-sharing client inside its private directory. */
final class SharedFiles {
    private final File root;

    SharedFiles(File root) throws IOException {
        this.root = root.getCanonicalFile();
    }

    File directory(String relative) throws IOException {
        if (relative == null || new File(relative).isAbsolute()) {
            throw new IllegalArgumentException("需要相对路径");
        }
        File file = new File(root, relative).getCanonicalFile();
        if (!file.toPath().startsWith(root.toPath())) {
            throw new IllegalArgumentException("路径超出共享目录");
        }
        return file;
    }

    File child(String relative) throws IOException {
        File file = directory(relative);
        if (file.equals(root)) {
            throw new IllegalArgumentException("需要指定子文件或文件夹");
        }
        return file;
    }

    String relativePath(File file) {
        Path path = root.toPath().relativize(file.toPath());
        return path.toString();
    }
}
